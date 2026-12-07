package com.typiq.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatsStoreTest {

    @Test
    void returnsEmptyDefaultsWhenMissingAndRoundTripsValidStats(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("stats.properties");
        StatsStore store = new StatsStore(file);

        LifetimeStats missing = store.load();
        assertEquals(0L, missing.totalPrintableKeystrokes());
        assertEquals(0L, missing.totalActiveTypingMs());
        assertFalse(missing.hasAverageWpm());
        assertEquals(0, missing.averageWpm());
        assertTrue(missing.installedEpochMs() > 0L);

        LifetimeStats saved = new LifetimeStats(300L, 60_000L, 1_700_000_000_000L);
        assertTrue(saved.hasAverageWpm());
        assertEquals(60, saved.averageWpm());

        store.save(saved);
        LifetimeStats reloaded = store.load();
        assertEquals(saved, reloaded);
        String raw = Files.readString(file);
        assertTrue(raw.contains("lifetime.keystrokes=300"));
        assertTrue(raw.contains("lifetime.activeMs=60000"));
        assertFalse(raw.contains("keyChar"));
        assertFalse(raw.contains("history"));
    }

    @Test
    void recoversSafelyFromCorruptOrNegativeStats(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("stats.properties");
        Files.writeString(file, """
                lifetime.keystrokes=-50
                lifetime.activeMs=notanumber
                lifetime.installedEpochMs=0
                """);

        StatsStore store = new StatsStore(file);
        LifetimeStats loaded = store.load();
        assertEquals(0L, loaded.totalPrintableKeystrokes());
        assertEquals(0L, loaded.totalActiveTypingMs());
        assertTrue(loaded.installedEpochMs() > 0L);
    }
}
