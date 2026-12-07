package com.typiq;

import com.typiq.config.AppSettings;
import com.typiq.config.LifetimeStats;
import com.typiq.config.SettingsStore;
import com.typiq.config.StatsStore;
import com.typiq.diag.DiagnosticLogger;
import com.typiq.engine.IdleManager;
import com.typiq.engine.TypingTrackerService;
import com.typiq.hook.KeyboardMonitor;
import com.typiq.os.WindowsStartupManager;
import com.typiq.ui.ConsentDialog;
import com.typiq.ui.FloatingWidget;
import com.typiq.ui.SettingsDialog;
import com.typiq.ui.TrayController;
import com.typiq.update.UpdateCoordinator;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import java.awt.Point;
import java.awt.TrayIcon;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Application entry point wiring privacy consent, global keyboard hook,
 * WPM calculation, floating widget, tray menu, and local settings persistence.
 */
public final class Main {
    private static final int UI_REFRESH_INTERVAL_MS = 250;
    private static final long STATS_AUTOSAVE_INTERVAL_NANOS = 30_000_000_000L;

    private final SettingsStore settingsStore;
    private final StatsStore statsStore;
    private final TypingTrackerService trackerService;
    private final KeyboardMonitor keyboardMonitor;
    private final WindowsStartupManager startupManager;
    private final ExecutorService statsWriterExecutor;

    private AppSettings settings;
    private FloatingWidget widget;
    private TrayController trayController;
    private SettingsDialog settingsDialog;
    private UpdateCoordinator updateCoordinator;
    private Timer uiRefreshTimer;
    private InstanceLock instanceLock;
    private IdleManager.State lastTickState;
    private long lastSavedLifetimeKeys;
    private long lastStatsSaveNanos;
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);

    private Main(
            SettingsStore settingsStore,
            StatsStore statsStore,
            AppSettings initialSettings,
            LifetimeStats initialLifetimeStats
    ) {
        this.settingsStore = settingsStore;
        this.statsStore = statsStore;
        this.settings = initialSettings;
        this.trackerService = new TypingTrackerService(
                new com.typiq.engine.SpeedCalculator(),
                new IdleManager(),
                initialLifetimeStats
        );
        this.trackerService.setIdleTimeoutMs(initialSettings.idleTimeoutMs());
        this.keyboardMonitor = new KeyboardMonitor(trackerService::recordActivity);
        this.startupManager = new WindowsStartupManager();
        this.lastSavedLifetimeKeys = initialLifetimeStats.totalPrintableKeystrokes();
        this.lastStatsSaveNanos = System.nanoTime();
        this.statsWriterExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread t = new Thread(runnable, "typiq-stats-writer");
            t.setDaemon(true);
            return t;
        });
    }

    public static void main(String[] args) {
        for (String arg : args) {
            if ("--debug".equalsIgnoreCase(arg)) {
                DiagnosticLogger.setEnabled(true);
            }
        }
        System.setProperty("sun.java2d.uiScale.enabled", "true");
        installSystemLookAndFeel();

        InstanceLock instanceLock = acquireSingleInstanceLock();
        if (instanceLock == null) {
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                    null,
                    "Typiq is already running. Check the Windows system tray.",
                    "Typiq",
                    JOptionPane.INFORMATION_MESSAGE
            ));
            return;
        }

        SettingsStore store = new SettingsStore();
        StatsStore statsStore = new StatsStore();
        AppSettings loaded = store.load();
        LifetimeStats loadedStats = statsStore.load();
        Main app = new Main(store, statsStore, loaded, loadedStats);
        app.instanceLock = instanceLock;

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            app.stopHookSafely();
            app.saveStatsSync();
            instanceLock.close();
        }, "typiq-shutdown"));

        SwingUtilities.invokeLater(app::startUi);
    }

    public static String appVersion() {
        Package pkg = Main.class.getPackage();
        String version = pkg == null ? null : pkg.getImplementationVersion();
        return (version == null || version.isBlank()) ? "0.3.0" : version;
    }

    private void startUi() {
        boolean firstConsentPrompt = !settings.consentDecided();
        if (firstConsentPrompt) {
            boolean granted = ConsentDialog.promptForMonitoringConsent();
            settings = settings.withConsent(true, granted);
            saveSettingsSafely();
        }

        widget = new FloatingWidget(
                settings,
                this::togglePauseMonitoring,
                this::openSettings,
                this::handleWidgetMoved,
                this::refreshTrayNow
        );

        trayController = new TrayController(
                this::toggleWidgetVisibility,
                this::togglePauseMonitoring,
                trackerService::resetSession,
                this::openSettings,
                () -> {
                    if (updateCoordinator != null) {
                        updateCoordinator.checkForUpdatesManually();
                    }
                },
                this::quit
        );
        trayController.install();

        updateCoordinator = new UpdateCoordinator(
                appVersion(),
                () -> settingsDialog,
                this::quit
        );

        applyMonitoringPreference(settings.monitoringEnabled(), true);

        uiRefreshTimer = new Timer(UI_REFRESH_INTERVAL_MS, e -> refreshUiTick());
        uiRefreshTimer.start();
        refreshUiTick();

        if (!firstConsentPrompt) {
            updateCoordinator.scheduleStartupCheckIfEnabled(settings.consentDecided(), settings.autoCheckUpdates());
        }

        if (!settings.monitoringEnabled() && keyboardMonitor.getLastError() == null) {
            trayController.showInfoMessage(
                    "Typiq",
                    "Monitoring is disabled. Right-click the tray icon to enable it anytime.",
                    TrayIcon.MessageType.INFO
            );
        } else if (firstConsentPrompt && keyboardMonitor.isActive()) {
            trayController.showInfoMessage(
                    "Typiq is active",
                    "Start typing in any app to see your live WPM.",
                    TrayIcon.MessageType.INFO
            );
        }
    }

    private void refreshUiTick() {
        long nowNanos = System.nanoTime();
        TypingTrackerService.TrackerSnapshot snapshot = trackerService.sampleSnapshot(nowNanos);
        widget.updateSnapshot(snapshot);
        trayController.updateState(snapshot.state(), widget.isVisible(), snapshot.hookErrorMessage());

        boolean becameIdle = lastTickState == IdleManager.State.ACTIVE && snapshot.state() != IdleManager.State.ACTIVE;
        boolean dirtyKeys = snapshot.lifetimeKeystrokes() != lastSavedLifetimeKeys;
        boolean periodicFlushDue = dirtyKeys && (nowNanos - lastStatsSaveNanos) >= STATS_AUTOSAVE_INTERVAL_NANOS;
        if ((becameIdle && dirtyKeys) || periodicFlushDue) {
            scheduleStatsSave(trackerService.snapshotLifetimeStats(), nowNanos);
        }
        lastTickState = snapshot.state();
    }

    private void refreshTrayNow() {
        TypingTrackerService.TrackerSnapshot snapshot = trackerService.sampleSnapshot(System.nanoTime());
        trayController.updateState(snapshot.state(), widget.isVisible(), snapshot.hookErrorMessage());
    }

    private void toggleWidgetVisibility() {
        boolean nextVisible = !widget.isVisible();
        widget.setManualVisible(nextVisible);
        refreshUiTick();
    }

    private void togglePauseMonitoring() {
        boolean nextEnabled = !settings.monitoringEnabled();
        if (nextEnabled && !settings.consentDecided()) {
            boolean granted = ConsentDialog.promptForMonitoringConsent();
            settings = settings.withConsent(true, granted);
            if (!granted) {
                saveSettingsSafely();
                return;
            }
        } else {
            settings = settings.withMonitoringEnabled(nextEnabled);
        }
        saveSettingsSafely();
        applyMonitoringPreference(settings.monitoringEnabled(), true);
        if (!settings.monitoringEnabled()) {
            scheduleStatsSave(trackerService.snapshotLifetimeStats(), System.nanoTime());
        }
        if (settingsDialog != null) {
            settingsDialog.refreshFromSettings(settings, keyboardMonitor.getLastError(), trackerService.snapshotLifetimeStats());
        }
        refreshUiTick();
    }

    private void applyMonitoringPreference(boolean enabled, boolean notifyOnError) {
        if (!enabled) {
            keyboardMonitor.stop();
            if (!settings.consentDecided()) {
                trackerService.setStateDisabled(null);
            } else {
                trackerService.setStatePaused();
            }
            return;
        }

        if (keyboardMonitor.start()) {
            trackerService.setStateReady();
        } else {
            String error = keyboardMonitor.getLastError();
            settings = settings.withMonitoringEnabled(false);
            saveSettingsSafely();
            trackerService.setStateDisabled(error);
            if (notifyOnError) {
                JOptionPane.showMessageDialog(
                        null,
                        error + "\n\nMonitoring has been left disabled.",
                        "Typiq — Keyboard Hook Error",
                        JOptionPane.ERROR_MESSAGE
                );
            }
        }
    }

    private void openSettings() {
        LifetimeStats lifetime = trackerService.snapshotLifetimeStats();
        if (settingsDialog == null) {
            settingsDialog = new SettingsDialog(
                    settings,
                    keyboardMonitor.getLastError(),
                    lifetime,
                    this::applyUpdatedSettings,
                    () -> {
                        widget.snapToCorner(settings.corner());
                        widget.setManualVisible(true);
                        refreshUiTick();
                    },
                    () -> {
                        trackerService.resetSession();
                        refreshUiTick();
                    },
                    () -> {
                        trackerService.resetLifetimeStats();
                        LifetimeStats cleared = trackerService.snapshotLifetimeStats();
                        scheduleStatsSave(cleared, System.nanoTime());
                        if (settingsDialog != null) {
                            settingsDialog.refreshFromSettings(settings, keyboardMonitor.getLastError(), cleared);
                        }
                        refreshUiTick();
                    },
                    () -> {
                        if (updateCoordinator != null) {
                            updateCoordinator.checkForUpdatesManually();
                        }
                    },
                    this::quit
            );
        } else {
            settingsDialog.refreshFromSettings(settings, keyboardMonitor.getLastError(), lifetime);
        }
        settingsDialog.setVisible(true);
        settingsDialog.toFront();
    }

    private void applyUpdatedSettings(AppSettings updated) {
        boolean startupChanged = updated.launchAtStartup() != settings.launchAtStartup();
        boolean monitoringChanged = updated.monitoringEnabled() != settings.monitoringEnabled();
        boolean themeChanged = updated.theme() != settings.theme();
        boolean cornerChanged = updated.corner() != settings.corner();

        if (startupChanged) {
            WindowsStartupManager.StartupResult result = startupManager.setLaunchAtStartup(updated.launchAtStartup());
            if (!result.success()) {
                updated = updated.withLaunchAtStartup(settings.launchAtStartup());
                if (settingsDialog != null) {
                    settingsDialog.showStartupWarning(result.message());
                }
            }
        }

        this.settings = updated;
        trackerService.setIdleTimeoutMs(updated.idleTimeoutMs());
        if (themeChanged) {
            widget.updateTheme(updated.theme());
        }
        if (cornerChanged || !updated.rememberPosition()) {
            widget.applyPosition(updated);
        }
        if (monitoringChanged || (updated.monitoringEnabled() && !keyboardMonitor.isActive())) {
            applyMonitoringPreference(updated.monitoringEnabled(), true);
        }
        saveSettingsSafely();
        if (settingsDialog != null) {
            settingsDialog.refreshFromSettings(settings, keyboardMonitor.getLastError(), trackerService.snapshotLifetimeStats());
        }
        refreshUiTick();
    }

    private void handleWidgetMoved(Point newLocation) {
        if (!settings.rememberPosition()) {
            return;
        }
        settings = settings.withPosition(newLocation.x, newLocation.y);
        saveSettingsSafely();
    }

    private void quit() {
        if (!shuttingDown.compareAndSet(false, true)) {
            return;
        }
        if (uiRefreshTimer != null) {
            uiRefreshTimer.stop();
        }
        if (updateCoordinator != null) {
            updateCoordinator.dispose();
        }
        stopHookSafely();
        saveStatsSync();
        statsWriterExecutor.shutdown();
        try {
            statsWriterExecutor.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        if (settingsDialog != null) {
            settingsDialog.dispose();
        }
        if (widget != null) {
            widget.dispose();
        }
        if (trayController != null) {
            trayController.dispose();
        }
        if (instanceLock != null) {
            instanceLock.close();
        }
        System.exit(0);
    }

    private void stopHookSafely() {
        keyboardMonitor.stop();
    }

    private void scheduleStatsSave(LifetimeStats snapshot, long nowNanos) {
        lastSavedLifetimeKeys = snapshot.totalPrintableKeystrokes();
        lastStatsSaveNanos = nowNanos;
        if (!statsWriterExecutor.isShutdown()) {
            statsWriterExecutor.execute(() -> writeStatsSafely(snapshot));
        }
    }

    private void saveStatsSync() {
        writeStatsSafely(trackerService.snapshotLifetimeStats());
    }

    private void writeStatsSafely(LifetimeStats snapshot) {
        try {
            statsStore.save(snapshot);
        } catch (IOException ignored) {
            // Avoid interrupting typing flow if disk write fails transiently.
        }
    }

    private void saveSettingsSafely() {
        try {
            settingsStore.save(settings);
        } catch (IOException ignored) {
            // Avoid interrupting typing flow if disk write fails transiently.
        }
    }

    private static void installSystemLookAndFeel() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // Fall back to default Swing look and feel.
        }
    }

    private static InstanceLock acquireSingleInstanceLock() {
        try {
            Path dir = SettingsStore.defaultSettingsDirectory();
            Files.createDirectories(dir);
            Path lockPath = dir.resolve("typiq.lock");
            FileChannel channel = FileChannel.open(lockPath,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            FileLock lock = channel.tryLock();
            if (lock == null) {
                channel.close();
                return null;
            }
            return new InstanceLock(channel, lock);
        } catch (IOException ex) {
            return new InstanceLock(null, null);
        }
    }

    private record InstanceLock(FileChannel channel, FileLock lock) implements AutoCloseable {
        @Override
        public void close() {
            try {
                if (lock != null && lock.isValid()) {
                    lock.release();
                }
            } catch (IOException ignored) {
                // Ignore during exit.
            }
            try {
                if (channel != null && channel.isOpen()) {
                    channel.close();
                }
            } catch (IOException ignored) {
                // Ignore during exit.
            }
        }
    }
}
