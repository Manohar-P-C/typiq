package com.typiq.config;

/**
 * Immutable validated user preferences persisted locally.
 */
public record AppSettings(
        boolean consentDecided,
        boolean monitoringEnabled,
        int idleTimeoutMs,
        ThemeMode theme,
        WidgetCorner corner,
        boolean rememberPosition,
        int widgetX,
        int widgetY,
        boolean launchAtStartup,
        boolean autoCheckUpdates
) {
    public static final int MIN_IDLE_TIMEOUT_MS = 1000;
    public static final int MAX_IDLE_TIMEOUT_MS = 15000;
    public static final int DEFAULT_IDLE_TIMEOUT_MS = 2000;
    public static final int UNSET_COORD = Integer.MIN_VALUE;

    public enum ThemeMode {
        SYSTEM("System"),
        DARK("Dark"),
        LIGHT("Light"),
        LIQUID_GLASS("Liquid Glass"),
        CASE_FILE("Case File");

        private final String displayName;

        ThemeMode(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        @Override
        public String toString() {
            return displayName;
        }
    }

    public enum WidgetCorner {
        BOTTOM_RIGHT("Bottom Right"),
        BOTTOM_LEFT("Bottom Left"),
        TOP_RIGHT("Top Right"),
        TOP_LEFT("Top Left");

        private final String displayName;

        WidgetCorner(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        @Override
        public String toString() {
            return displayName;
        }
    }

    public AppSettings(
            boolean consentDecided,
            boolean monitoringEnabled,
            int idleTimeoutMs,
            ThemeMode theme,
            WidgetCorner corner,
            boolean rememberPosition,
            int widgetX,
            int widgetY,
            boolean launchAtStartup
    ) {
        this(consentDecided, monitoringEnabled, idleTimeoutMs, theme, corner, rememberPosition,
                widgetX, widgetY, launchAtStartup, true);
    }

    public AppSettings {
        idleTimeoutMs = clampIdleTimeout(idleTimeoutMs);
        theme = theme == null ? ThemeMode.SYSTEM : theme;
        corner = corner == null ? WidgetCorner.BOTTOM_RIGHT : corner;
    }

    public static AppSettings defaults() {
        return new AppSettings(
                false,
                false,
                DEFAULT_IDLE_TIMEOUT_MS,
                ThemeMode.SYSTEM,
                WidgetCorner.BOTTOM_RIGHT,
                true,
                UNSET_COORD,
                UNSET_COORD,
                false,
                true
        );
    }

    public static int clampIdleTimeout(int idleTimeoutMs) {
        return Math.max(MIN_IDLE_TIMEOUT_MS, Math.min(MAX_IDLE_TIMEOUT_MS, idleTimeoutMs));
    }

    public boolean hasSavedPosition() {
        return rememberPosition && widgetX != UNSET_COORD && widgetY != UNSET_COORD;
    }

    public AppSettings withConsent(boolean decided, boolean enabled) {
        return new AppSettings(decided, enabled, idleTimeoutMs, theme, corner, rememberPosition, widgetX, widgetY, launchAtStartup, autoCheckUpdates);
    }

    public AppSettings withMonitoringEnabled(boolean enabled) {
        return new AppSettings(consentDecided, enabled, idleTimeoutMs, theme, corner, rememberPosition, widgetX, widgetY, launchAtStartup, autoCheckUpdates);
    }

    public AppSettings withIdleTimeoutMs(int newIdleTimeoutMs) {
        return new AppSettings(consentDecided, monitoringEnabled, newIdleTimeoutMs, theme, corner, rememberPosition, widgetX, widgetY, launchAtStartup, autoCheckUpdates);
    }

    public AppSettings withTheme(ThemeMode newTheme) {
        return new AppSettings(consentDecided, monitoringEnabled, idleTimeoutMs, newTheme, corner, rememberPosition, widgetX, widgetY, launchAtStartup, autoCheckUpdates);
    }

    public AppSettings withCorner(WidgetCorner newCorner) {
        return new AppSettings(consentDecided, monitoringEnabled, idleTimeoutMs, theme, newCorner, rememberPosition, UNSET_COORD, UNSET_COORD, launchAtStartup, autoCheckUpdates);
    }

    public AppSettings withPosition(int x, int y) {
        return new AppSettings(consentDecided, monitoringEnabled, idleTimeoutMs, theme, corner, rememberPosition, x, y, launchAtStartup, autoCheckUpdates);
    }

    public AppSettings withRememberPosition(boolean remember) {
        int x = remember ? widgetX : UNSET_COORD;
        int y = remember ? widgetY : UNSET_COORD;
        return new AppSettings(consentDecided, monitoringEnabled, idleTimeoutMs, theme, corner, remember, x, y, launchAtStartup, autoCheckUpdates);
    }

    public AppSettings withLaunchAtStartup(boolean startup) {
        return new AppSettings(consentDecided, monitoringEnabled, idleTimeoutMs, theme, corner, rememberPosition, widgetX, widgetY, startup, autoCheckUpdates);
    }

    public AppSettings withAutoCheckUpdates(boolean autoCheck) {
        return new AppSettings(consentDecided, monitoringEnabled, idleTimeoutMs, theme, corner, rememberPosition, widgetX, widgetY, launchAtStartup, autoCheck);
    }
}
