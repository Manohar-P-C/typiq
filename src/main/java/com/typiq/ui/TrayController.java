package com.typiq.ui;

import com.typiq.engine.IdleManager;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.AWTException;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Objects;

/**
 * Manages the Windows system-tray icon and menu, with a compact fallback
 * control bar if the platform tray is unavailable.
 */
public final class TrayController {
    private final Runnable onToggleVisibility;
    private final Runnable onToggleMonitoring;
    private final Runnable onResetSession;
    private final Runnable onOpenSettings;
    private final Runnable onCheckForUpdates;
    private final Runnable onQuit;

    private TrayIcon trayIcon;
    private MenuItem statusItem;
    private MenuItem visibilityItem;
    private MenuItem monitoringItem;

    private JFrame fallbackFrame;
    private JLabel fallbackStatusLabel;
    private JButton fallbackVisibilityButton;
    private JButton fallbackMonitoringButton;

    private TrayIconFactory.IconState lastIconState;
    private IdleManager.State lastState;
    private boolean lastWidgetVisible;
    private String lastError;

    public TrayController(
            Runnable onToggleVisibility,
            Runnable onToggleMonitoring,
            Runnable onResetSession,
            Runnable onOpenSettings,
            Runnable onQuit
    ) {
        this(onToggleVisibility, onToggleMonitoring, onResetSession, onOpenSettings, () -> {}, onQuit);
    }

    public TrayController(
            Runnable onToggleVisibility,
            Runnable onToggleMonitoring,
            Runnable onResetSession,
            Runnable onOpenSettings,
            Runnable onCheckForUpdates,
            Runnable onQuit
    ) {
        this.onToggleVisibility = Objects.requireNonNull(onToggleVisibility, "onToggleVisibility");
        this.onToggleMonitoring = Objects.requireNonNull(onToggleMonitoring, "onToggleMonitoring");
        this.onResetSession = Objects.requireNonNull(onResetSession, "onResetSession");
        this.onOpenSettings = Objects.requireNonNull(onOpenSettings, "onOpenSettings");
        this.onCheckForUpdates = Objects.requireNonNull(onCheckForUpdates, "onCheckForUpdates");
        this.onQuit = Objects.requireNonNull(onQuit, "onQuit");
    }

    public void install() {
        if (SystemTray.isSupported() && installSystemTray()) {
            return;
        }
        installFallbackWindow();
    }

    public void updateState(IdleManager.State state, boolean widgetVisible, String hookErrorMessage) {
        if (state == lastState
                && widgetVisible == lastWidgetVisible
                && Objects.equals(hookErrorMessage, lastError)) {
            return;
        }
        lastState = state;
        lastWidgetVisible = widgetVisible;
        lastError = hookErrorMessage;

        String statusText;
        TrayIconFactory.IconState iconState;
        boolean monitoringActive = state == IdleManager.State.IDLE || state == IdleManager.State.ACTIVE;

        if (hookErrorMessage != null && !hookErrorMessage.isBlank()) {
            statusText = "Typiq \u2014 Hook Error (Disabled)";
            iconState = TrayIconFactory.IconState.ERROR;
        } else if (monitoringActive) {
            statusText = state == IdleManager.State.ACTIVE
                    ? "Typiq \u2014 Typing Active"
                    : "Typiq \u2014 Monitoring Ready";
            iconState = TrayIconFactory.IconState.ACTIVE;
        } else if (state == IdleManager.State.PAUSED) {
            statusText = "Typiq \u2014 Paused";
            iconState = TrayIconFactory.IconState.PAUSED;
        } else {
            statusText = "Typiq \u2014 Disabled";
            iconState = TrayIconFactory.IconState.PAUSED;
        }

        String visibilityLabel = widgetVisible ? "Hide Widget" : "Show Widget";
        String monitoringLabel = monitoringActive ? "Pause Monitoring" : "Resume Monitoring";

        if (trayIcon != null) {
            statusItem.setLabel(statusText);
            visibilityItem.setLabel(visibilityLabel);
            monitoringItem.setLabel(monitoringLabel);
            trayIcon.setToolTip(statusText);
            if (iconState != lastIconState) {
                trayIcon.setImage(TrayIconFactory.createTrayImage(iconState));
                lastIconState = iconState;
            }
        }

        if (fallbackFrame != null) {
            fallbackStatusLabel.setText(statusText);
            fallbackVisibilityButton.setText(visibilityLabel);
            fallbackMonitoringButton.setText(monitoringLabel);
        }
    }

    public void showInfoMessage(String title, String message, TrayIcon.MessageType type) {
        if (trayIcon != null) {
            trayIcon.displayMessage(title, message, type);
        }
    }

    public void dispose() {
        if (trayIcon != null && SystemTray.isSupported()) {
            SystemTray.getSystemTray().remove(trayIcon);
            trayIcon = null;
        }
        if (fallbackFrame != null) {
            fallbackFrame.dispose();
            fallbackFrame = null;
        }
    }

    private boolean installSystemTray() {
        PopupMenu popup = new PopupMenu();

        statusItem = new MenuItem("Typiq");
        statusItem.setEnabled(false);

        visibilityItem = new MenuItem("Show Widget");
        visibilityItem.addActionListener(e -> onToggleVisibility.run());

        monitoringItem = new MenuItem("Pause Monitoring");
        monitoringItem.addActionListener(e -> onToggleMonitoring.run());

        MenuItem resetItem = new MenuItem("Reset Session");
        resetItem.addActionListener(e -> onResetSession.run());

        MenuItem updatesItem = new MenuItem("Check for Updates...");
        updatesItem.addActionListener(e -> onCheckForUpdates.run());

        MenuItem settingsItem = new MenuItem("Settings...");
        settingsItem.addActionListener(e -> onOpenSettings.run());

        MenuItem quitItem = new MenuItem("Quit Typiq");
        quitItem.addActionListener(e -> onQuit.run());

        popup.add(statusItem);
        popup.addSeparator();
        popup.add(visibilityItem);
        popup.add(monitoringItem);
        popup.add(resetItem);
        popup.add(updatesItem);
        popup.add(settingsItem);
        popup.addSeparator();
        popup.add(quitItem);

        lastIconState = TrayIconFactory.IconState.PAUSED;
        trayIcon = new TrayIcon(TrayIconFactory.createTrayImage(lastIconState), "Typiq", popup);
        trayIcon.setImageAutoSize(true);
        trayIcon.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1 && e.getClickCount() == 1) {
                    onToggleVisibility.run();
                } else if (e.getButton() == MouseEvent.BUTTON1 && e.getClickCount() >= 2) {
                    onOpenSettings.run();
                }
            }
        });

        try {
            SystemTray.getSystemTray().add(trayIcon);
            return true;
        } catch (AWTException | SecurityException ex) {
            trayIcon = null;
            return false;
        }
    }

    private void installFallbackWindow() {
        fallbackFrame = new JFrame("Typiq Controls");
        fallbackFrame.setIconImage(TrayIconFactory.createWindowIcon());
        fallbackFrame.setResizable(false);
        fallbackFrame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        fallbackFrame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                onQuit.run();
            }
        });

        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        fallbackStatusLabel = new JLabel("Typiq");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        fallbackVisibilityButton = new JButton("Show Widget");
        fallbackVisibilityButton.addActionListener(e -> onToggleVisibility.run());
        fallbackMonitoringButton = new JButton("Pause Monitoring");
        fallbackMonitoringButton.addActionListener(e -> onToggleMonitoring.run());
        JButton updatesBtn = new JButton("Updates");
        updatesBtn.addActionListener(e -> onCheckForUpdates.run());
        JButton settingsBtn = new JButton("Settings");
        settingsBtn.addActionListener(e -> onOpenSettings.run());
        JButton quitBtn = new JButton("Quit");
        quitBtn.addActionListener(e -> onQuit.run());

        buttons.add(fallbackVisibilityButton);
        buttons.add(fallbackMonitoringButton);
        buttons.add(updatesBtn);
        buttons.add(settingsBtn);
        buttons.add(quitBtn);

        root.add(fallbackStatusLabel, BorderLayout.NORTH);
        root.add(buttons, BorderLayout.CENTER);
        fallbackFrame.setContentPane(root);
        fallbackFrame.pack();
        fallbackFrame.setLocationByPlatform(true);
        fallbackFrame.setVisible(true);
    }
}
