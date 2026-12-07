package com.typiq.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Loads and persists aggregate {@link LifetimeStats} locally with atomic writes
 * and safe recovery from missing or corrupt files.
 */
public final class StatsStore {
    private static final String KEY_TOTAL_KEYSTROKES = "lifetime.keystrokes";
    private static final String KEY_TOTAL_ACTIVE_MS = "lifetime.activeMs";
    private static final String KEY_INSTALLED_EPOCH_MS = "lifetime.installedEpochMs";

    private final Path statsPath;

    public StatsStore() {
        this(SettingsStore.defaultSettingsDirectory().resolve("stats.properties"));
    }

    public StatsStore(Path statsPath) {
        this.statsPath = statsPath;
    }

    public Path getStatsPath() {
        return statsPath;
    }

    public LifetimeStats load() {
        long now = System.currentTimeMillis();
        if (!Files.exists(statsPath)) {
            return LifetimeStats.empty(now);
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(statsPath)) {
            props.load(in);
        } catch (IOException | IllegalArgumentException ex) {
            return LifetimeStats.empty(now);
        }

        long keystrokes = parseNonNegativeLong(props.getProperty(KEY_TOTAL_KEYSTROKES), 0L);
        long activeMs = parseNonNegativeLong(props.getProperty(KEY_TOTAL_ACTIVE_MS), 0L);
        long installedEpochMs = parseNonNegativeLong(props.getProperty(KEY_INSTALLED_EPOCH_MS), now);
        if (installedEpochMs == 0L) {
            installedEpochMs = now;
        }
        return new LifetimeStats(keystrokes, activeMs, installedEpochMs);
    }

    public void save(LifetimeStats stats) throws IOException {
        Path parent = statsPath.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Properties props = new Properties();
        props.setProperty(KEY_TOTAL_KEYSTROKES, Long.toString(stats.totalPrintableKeystrokes()));
        props.setProperty(KEY_TOTAL_ACTIVE_MS, Long.toString(stats.totalActiveTypingMs()));
        props.setProperty(KEY_INSTALLED_EPOCH_MS, Long.toString(stats.installedEpochMs()));

        Path tempFile = statsPath.resolveSibling(statsPath.getFileName() + ".tmp");
        try (OutputStream out = Files.newOutputStream(tempFile)) {
            props.store(out, "Typiq aggregate lifetime typing stats (never stores typed text)");
        }
        try {
            Files.move(tempFile, statsPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(tempFile, statsPath, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static long parseNonNegativeLong(String value, long fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            long parsed = Long.parseLong(value.trim());
            return parsed < 0L ? fallback : parsed;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
