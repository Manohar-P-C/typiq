package com.typiq.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsStoreTest {

    @Test
    void returnsDefaultsWhenMissingAndRoundTripsValidSettings(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("settings.properties");
        SettingsStore store = new SettingsStore(file);

        AppSettings initial = store.load();
        assertFalse(initial.consentDecided());
        assertFalse(initial.monitoringEnabled());
        assertFalse(initial.launchAtStartup());
        assertTrue(initial.autoCheckUpdates());
        assertEquals(2000, initial.idleTimeoutMs());

        AppSettings custom = new AppSettings(
                true,
                true,
                3500,
                AppSettings.ThemeMode.LIQUID_GLASS,
                AppSettings.WidgetCorner.TOP_LEFT,
                true,
                140,
                80,
                true,
                false
        );
        store.save(custom);

        AppSettings reloaded = store.load();
        assertEquals(custom, reloaded);
        String raw = Files.readString(file);
        assertFalse(raw.contains("keystrokes"));

        AppSettings caseFile = custom.withTheme(AppSettings.ThemeMode.CASE_FILE);
        store.save(caseFile);
        assertEquals(AppSettings.ThemeMode.CASE_FILE, store.load().theme());
        assertEquals("Case File", AppSettings.ThemeMode.CASE_FILE.toString());
    }

    @Test
    void recoversFromCorruptValuesClampsBoundsAndRequiresConsent(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("settings.properties");
        Files.writeString(file, """
                consent.decided=false
                monitoring.enabled=true
                idle.timeout.ms=999999
                ui.theme=NEON_PINK
                widget.corner=CENTER
                widget.x=notanumber
                os.launchAtStartup=maybe
                updates.autoCheck=definitely_not
                """);

        SettingsStore store = new SettingsStore(file);
        AppSettings loaded = store.load();

        assertFalse(loaded.consentDecided());
        assertFalse(loaded.monitoringEnabled());
        assertEquals(AppSettings.MAX_IDLE_TIMEOUT_MS, loaded.idleTimeoutMs());
        assertEquals(AppSettings.ThemeMode.SYSTEM, loaded.theme());
        assertEquals(AppSettings.WidgetCorner.BOTTOM_RIGHT, loaded.corner());
        assertEquals(AppSettings.UNSET_COORD, loaded.widgetX());
        assertTrue(loaded.rememberPosition());
        assertFalse(loaded.launchAtStartup());
        assertTrue(loaded.autoCheckUpdates());
    }
}
