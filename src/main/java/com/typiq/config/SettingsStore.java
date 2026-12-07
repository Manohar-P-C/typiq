package com.typiq.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Loads and persists {@link AppSettings} to a local properties file with
 * validation and safe recovery from missing or corrupt data.
 */
public final class SettingsStore {
    private static final String KEY_CONSENT_DECIDED = "consent.decided";
    private static final String KEY_MONITORING_ENABLED = "monitoring.enabled";
    private static final String KEY_IDLE_TIMEOUT_MS = "idle.timeout.ms";
    private static final String KEY_THEME = "ui.theme";
    private static final String KEY_CORNER = "widget.corner";
    private static final String KEY_REMEMBER_POS = "widget.rememberPosition";
    private static final String KEY_WIDGET_X = "widget.x";
    private static final String KEY_WIDGET_Y = "widget.y";
    private static final String KEY_LAUNCH_AT_STARTUP = "os.launchAtStartup";
    private static final String KEY_AUTO_CHECK_UPDATES = "updates.autoCheck";

    private final Path settingsPath;

    public SettingsStore() {
        this(defaultSettingsDirectory().resolve("settings.properties"));
    }

    public SettingsStore(Path settingsPath) {
        this.settingsPath = settingsPath;
    }

    public static Path defaultSettingsDirectory() {
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) {
            return Paths.get(appData, "Typiq");
        }
        return Paths.get(System.getProperty("user.home", "."), ".typiq");
    }

    public Path getSettingsPath() {
        return settingsPath;
    }

    public AppSettings load() {
        if (!Files.exists(settingsPath)) {
            return AppSettings.defaults();
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(settingsPath)) {
            props.load(in);
        } catch (IOException | IllegalArgumentException ex) {
            return AppSettings.defaults();
        }

        AppSettings defaults = AppSettings.defaults();
        boolean consentDecided = parseBoolean(props.getProperty(KEY_CONSENT_DECIDED), defaults.consentDecided());
        boolean monitoringEnabled = consentDecided
                && parseBoolean(props.getProperty(KEY_MONITORING_ENABLED), defaults.monitoringEnabled());
        int idleTimeoutMs = AppSettings.clampIdleTimeout(
                parseInt(props.getProperty(KEY_IDLE_TIMEOUT_MS), defaults.idleTimeoutMs()));
        AppSettings.ThemeMode theme = parseEnum(
                AppSettings.ThemeMode.class, props.getProperty(KEY_THEME), defaults.theme());
        AppSettings.WidgetCorner corner = parseEnum(
                AppSettings.WidgetCorner.class, props.getProperty(KEY_CORNER), defaults.corner());
        boolean rememberPosition = parseBoolean(props.getProperty(KEY_REMEMBER_POS), defaults.rememberPosition());
        int widgetX = parseInt(props.getProperty(KEY_WIDGET_X), AppSettings.UNSET_COORD);
        int widgetY = parseInt(props.getProperty(KEY_WIDGET_Y), AppSettings.UNSET_COORD);
        boolean launchAtStartup = parseBoolean(props.getProperty(KEY_LAUNCH_AT_STARTUP), defaults.launchAtStartup());
        boolean autoCheckUpdates = parseBoolean(props.getProperty(KEY_AUTO_CHECK_UPDATES), defaults.autoCheckUpdates());

        return new AppSettings(
                consentDecided,
                monitoringEnabled,
                idleTimeoutMs,
                theme,
                corner,
                rememberPosition,
                widgetX,
                widgetY,
                launchAtStartup,
                autoCheckUpdates
        );
    }

    public void save(AppSettings settings) throws IOException {
        Path parent = settingsPath.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Properties props = new Properties();
        props.setProperty(KEY_CONSENT_DECIDED, Boolean.toString(settings.consentDecided()));
        props.setProperty(KEY_MONITORING_ENABLED, Boolean.toString(settings.monitoringEnabled()));
        props.setProperty(KEY_IDLE_TIMEOUT_MS, Integer.toString(settings.idleTimeoutMs()));
        props.setProperty(KEY_THEME, settings.theme().name());
        props.setProperty(KEY_CORNER, settings.corner().name());
        props.setProperty(KEY_REMEMBER_POS, Boolean.toString(settings.rememberPosition()));
        if (settings.widgetX() != AppSettings.UNSET_COORD && settings.widgetY() != AppSettings.UNSET_COORD) {
            props.setProperty(KEY_WIDGET_X, Integer.toString(settings.widgetX()));
            props.setProperty(KEY_WIDGET_Y, Integer.toString(settings.widgetY()));
        }
        props.setProperty(KEY_LAUNCH_AT_STARTUP, Boolean.toString(settings.launchAtStartup()));
        props.setProperty(KEY_AUTO_CHECK_UPDATES, Boolean.toString(settings.autoCheckUpdates()));

        Path tempFile = settingsPath.resolveSibling(settingsPath.getFileName() + ".tmp");
        try (OutputStream out = Files.newOutputStream(tempFile)) {
            props.store(out, "Typiq user settings (never stores typed text)");
        }
        try {
            Files.move(tempFile, settingsPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(tempFile, settingsPath, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static boolean parseBoolean(String value, boolean fallback) {
        if (value == null) {
            return fallback;
        }
        String trimmed = value.trim();
        if ("true".equalsIgnoreCase(trimmed)) {
            return true;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return false;
        }
        return fallback;
    }

    private static int parseInt(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> enumType, String value, E fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Enum.valueOf(enumType, value.trim());
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }
}
