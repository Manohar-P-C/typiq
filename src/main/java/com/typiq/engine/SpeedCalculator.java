package com.typiq.engine;

import com.typiq.model.KeyEventKind;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * Estimates live words-per-minute (WPM) from anonymous printable keystroke
 * timestamps over a rolling time window using the standard 5-keystrokes-per-word
 * approximation.
 */
public final class SpeedCalculator {
    public static final double KEYSTROKES_PER_WORD = 5.0;
    public static final long DEFAULT_WINDOW_NANOS = 10_000_000_000L;
    public static final long DEFAULT_MIN_ELAPSED_NANOS = 2_000_000_000L;
    public static final int DEFAULT_MIN_KEYSTROKES_FOR_WPM = 2;
    public static final double DEFAULT_SMOOTHING_ALPHA = 0.35;

    private final long windowNanos;
    private final long minElapsedNanos;
    private final int minKeystrokesForWpm;
    private final double smoothingAlpha;

    private final Deque<Long> rollingTimestamps = new ArrayDeque<>();
    private long sessionStartNanos;
    private long sessionPrintableCount;
    private double smoothedWpm;
    private int lastRawWpm;

    public SpeedCalculator() {
        this(DEFAULT_WINDOW_NANOS, DEFAULT_MIN_ELAPSED_NANOS, DEFAULT_MIN_KEYSTROKES_FOR_WPM, DEFAULT_SMOOTHING_ALPHA);
    }

    public SpeedCalculator(long windowNanos, long minElapsedNanos, int minKeystrokesForWpm, double smoothingAlpha) {
        if (windowNanos <= 0) {
            throw new IllegalArgumentException("windowNanos must be positive");
        }
        if (minElapsedNanos <= 0 || minElapsedNanos > windowNanos) {
            throw new IllegalArgumentException("minElapsedNanos must be in (0, windowNanos]");
        }
        if (minKeystrokesForWpm < 1) {
            throw new IllegalArgumentException("minKeystrokesForWpm must be >= 1");
        }
        if (smoothingAlpha <= 0.0 || smoothingAlpha > 1.0) {
            throw new IllegalArgumentException("smoothingAlpha must be in (0, 1]");
        }
        this.windowNanos = windowNanos;
        this.minElapsedNanos = minElapsedNanos;
        this.minKeystrokesForWpm = minKeystrokesForWpm;
        this.smoothingAlpha = smoothingAlpha;
    }

    /**
     * Records a classified key event at {@code nowNanos}. Only
     * {@link KeyEventKind#PRINTABLE_CHAR} events contribute to WPM and keystroke counts.
     */
    public synchronized void recordEvent(long nowNanos, KeyEventKind kind) {
        Objects.requireNonNull(kind, "kind");
        if (kind != KeyEventKind.PRINTABLE_CHAR) {
            return;
        }
        if (sessionStartNanos == 0L) {
            sessionStartNanos = nowNanos;
        }
        rollingTimestamps.addLast(nowNanos);
        sessionPrintableCount++;
        pruneExpired(nowNanos);
    }

    /**
     * Computes an updated smoothed WPM reading for the given timestamp.
     */
    public synchronized SpeedSnapshot sample(long nowNanos) {
        pruneExpired(nowNanos);
        int windowCount = rollingTimestamps.size();
        if (windowCount < minKeystrokesForWpm || sessionStartNanos == 0L) {
            lastRawWpm = 0;
            if (windowCount == 0) {
                smoothedWpm = 0.0;
            } else {
                smoothedWpm = (1.0 - smoothingAlpha) * smoothedWpm;
                if (smoothedWpm < 0.5) {
                    smoothedWpm = 0.0;
                }
            }
            long durationMs = sessionStartNanos == 0L ? 0L : Math.max(0L, (nowNanos - sessionStartNanos) / 1_000_000L);
            return new SpeedSnapshot((int) Math.round(smoothedWpm), lastRawWpm, sessionPrintableCount, durationMs);
        }

        long rawElapsedNanos = Math.max(0L, nowNanos - sessionStartNanos);
        long effectiveNanos = Math.min(windowNanos, Math.max(minElapsedNanos, rawElapsedNanos));
        double elapsedMinutes = effectiveNanos / 60_000_000_000.0;
        double rawWpmExact = (windowCount / KEYSTROKES_PER_WORD) / elapsedMinutes;
        lastRawWpm = (int) Math.round(rawWpmExact);

        if (smoothedWpm <= 0.0) {
            smoothedWpm = rawWpmExact;
        } else {
            smoothedWpm = smoothingAlpha * rawWpmExact + (1.0 - smoothingAlpha) * smoothedWpm;
        }

        long durationMs = Math.max(0L, rawElapsedNanos / 1_000_000L);
        return new SpeedSnapshot((int) Math.round(smoothedWpm), lastRawWpm, sessionPrintableCount, durationMs);
    }

    public synchronized long getSessionKeystrokes() {
        return sessionPrintableCount;
    }

    public synchronized void reset() {
        rollingTimestamps.clear();
        sessionStartNanos = 0L;
        sessionPrintableCount = 0L;
        smoothedWpm = 0.0;
        lastRawWpm = 0;
    }

    private void pruneExpired(long nowNanos) {
        long cutoff = nowNanos - windowNanos;
        while (!rollingTimestamps.isEmpty() && rollingTimestamps.peekFirst() < cutoff) {
            rollingTimestamps.removeFirst();
        }
    }

    public record SpeedSnapshot(int displayWpm, int rawWpm, long sessionKeystrokes, long sessionDurationMs) {
    }
}
