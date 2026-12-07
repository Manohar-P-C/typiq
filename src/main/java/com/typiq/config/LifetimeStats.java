package com.typiq.config;

/**
 * Aggregate all-time typing statistics persisted locally since installation
 * (or last explicit reset). Contains only aggregate counters and active duration;
 * never stores characters, words, or per-keystroke history.
 */
public record LifetimeStats(
        long totalPrintableKeystrokes,
        long totalActiveTypingMs,
        long installedEpochMs
) {
    public static final double KEYSTROKES_PER_WORD = 5.0;
    public static final long MIN_KEYSTROKES_FOR_AVG = 5L;
    public static final long MIN_ACTIVE_MS_FOR_AVG = 1_000L;

    public LifetimeStats {
        totalPrintableKeystrokes = Math.max(0L, totalPrintableKeystrokes);
        totalActiveTypingMs = Math.max(0L, totalActiveTypingMs);
        installedEpochMs = Math.max(0L, installedEpochMs);
    }

    public static LifetimeStats empty(long nowEpochMs) {
        return new LifetimeStats(0L, 0L, nowEpochMs);
    }

    public int averageWpm() {
        if (totalPrintableKeystrokes < MIN_KEYSTROKES_FOR_AVG || totalActiveTypingMs < MIN_ACTIVE_MS_FOR_AVG) {
            return 0;
        }
        double words = totalPrintableKeystrokes / KEYSTROKES_PER_WORD;
        double minutes = totalActiveTypingMs / 60_000.0;
        return (int) Math.round(words / minutes);
    }

    public boolean hasAverageWpm() {
        return totalPrintableKeystrokes >= MIN_KEYSTROKES_FOR_AVG && totalActiveTypingMs >= MIN_ACTIVE_MS_FOR_AVG;
    }
}
