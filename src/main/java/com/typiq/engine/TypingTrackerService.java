package com.typiq.engine;

import com.typiq.config.LifetimeStats;
import com.typiq.diag.DiagnosticLogger;
import com.typiq.model.ActivityEvent;
import com.typiq.model.KeyEventKind;

import java.util.Objects;

/**
 * Coordinates {@link SpeedCalculator}, {@link IdleManager}, and persistent
 * aggregate {@link LifetimeStats} to expose a consistent, thread-safe
 * {@link TrackerSnapshot} to the Swing UI.
 */
public final class TypingTrackerService {
    private static final long MAX_ACTIVE_KEY_GAP_NANOS = 2_500_000_000L;
    private static final long BURST_START_KEY_NANOS = 180_000_000L;

    private final SpeedCalculator speedCalculator;
    private final IdleManager idleManager;
    private String hookErrorMessage;
    private IdleManager.State lastLoggedState;
    private int lastLoggedWpm = -1;
    private long lastLoggedKeys = -1;

    private long lifetimeKeystrokes;
    private long lifetimeActiveNanos;
    private long installedEpochMs;
    private long lastPrintableKeyNanos;

    public TypingTrackerService() {
        this(new SpeedCalculator(), new IdleManager(), LifetimeStats.empty(System.currentTimeMillis()));
    }

    public TypingTrackerService(SpeedCalculator speedCalculator, IdleManager idleManager) {
        this(speedCalculator, idleManager, LifetimeStats.empty(System.currentTimeMillis()));
    }

    public TypingTrackerService(
            SpeedCalculator speedCalculator,
            IdleManager idleManager,
            LifetimeStats initialLifetimeStats
    ) {
        this.speedCalculator = Objects.requireNonNull(speedCalculator, "speedCalculator");
        this.idleManager = Objects.requireNonNull(idleManager, "idleManager");
        LifetimeStats stats = initialLifetimeStats == null
                ? LifetimeStats.empty(System.currentTimeMillis())
                : initialLifetimeStats;
        this.lifetimeKeystrokes = stats.totalPrintableKeystrokes();
        this.lifetimeActiveNanos = stats.totalActiveTypingMs() * 1_000_000L;
        this.installedEpochMs = stats.installedEpochMs() > 0L
                ? stats.installedEpochMs()
                : System.currentTimeMillis();
    }

    public synchronized void setIdleTimeoutMs(int idleTimeoutMs) {
        idleManager.setIdleTimeoutMs(idleTimeoutMs);
    }

    public synchronized void setStateDisabled(String errorMessage) {
        hookErrorMessage = errorMessage;
        idleManager.setDisabled();
        speedCalculator.reset();
        lastPrintableKeyNanos = 0L;
    }

    public synchronized void setStatePaused() {
        hookErrorMessage = null;
        idleManager.setPaused();
        lastPrintableKeyNanos = 0L;
    }

    public synchronized void setStateReady() {
        hookErrorMessage = null;
        idleManager.setReady();
    }

    public synchronized void recordActivity(ActivityEvent event) {
        if (event == null || event.kind() == KeyEventKind.IGNORED) {
            return;
        }
        IdleManager.State state = idleManager.getState();
        if (state == IdleManager.State.DISABLED || state == IdleManager.State.PAUSED) {
            return;
        }
        boolean expiredSession = idleManager.recordActivity(event.timestampNanos());
        if (expiredSession) {
            speedCalculator.reset();
        }
        speedCalculator.recordEvent(event.timestampNanos(), event.kind());

        if (event.kind() == KeyEventKind.PRINTABLE_CHAR) {
            recordLifetimePrintableKey(event.timestampNanos());
        }

        DiagnosticLogger.log("TRACKER_UPDATED",
                "state=" + idleManager.getState()
                        + " totalKeys=" + speedCalculator.getSessionKeystrokes()
                        + " lifetimeKeys=" + lifetimeKeystrokes
                        + " kind=" + event.kind()
                        + " expiredSession=" + expiredSession);
    }

    public synchronized TrackerSnapshot sampleSnapshot(long nowNanos) {
        IdleManager.State prev = idleManager.getState();
        boolean shouldReset = idleManager.tick(nowNanos);
        if (shouldReset) {
            speedCalculator.reset();
        }
        SpeedCalculator.SpeedSnapshot speed = speedCalculator.sample(nowNanos);
        IdleManager.State current = idleManager.getState();
        if (prev == IdleManager.State.ACTIVE && current != IdleManager.State.ACTIVE) {
            lastPrintableKeyNanos = 0L;
        }
        if (current != prev || current != lastLoggedState) {
            DiagnosticLogger.log("IDLE_STATE_TRANSITION", "from=" + lastLoggedState + " to=" + current);
            lastLoggedState = current;
        }
        LifetimeStats lifetime = buildLifetimeStats();
        if (speed.displayWpm() != lastLoggedWpm || speed.sessionKeystrokes() != lastLoggedKeys) {
            DiagnosticLogger.log("WPM_UPDATED",
                    "value=" + speed.displayWpm() + " raw=" + speed.rawWpm()
                            + " avg=" + lifetime.averageWpm()
                            + " totalKeys=" + speed.sessionKeystrokes()
                            + " lifetimeKeys=" + lifetime.totalPrintableKeystrokes()
                            + " durationMs=" + speed.sessionDurationMs());
            lastLoggedWpm = speed.displayWpm();
            lastLoggedKeys = speed.sessionKeystrokes();
        }
        return new TrackerSnapshot(
                current,
                speed.displayWpm(),
                speed.rawWpm(),
                speed.sessionKeystrokes(),
                speed.sessionDurationMs(),
                lifetime.averageWpm(),
                lifetime.hasAverageWpm(),
                lifetime.totalPrintableKeystrokes(),
                lifetime.totalActiveTypingMs(),
                hookErrorMessage
        );
    }

    public synchronized LifetimeStats snapshotLifetimeStats() {
        return buildLifetimeStats();
    }

    public synchronized void resetSession() {
        idleManager.resetSession();
        speedCalculator.reset();
        lastPrintableKeyNanos = 0L;
    }

    public synchronized void resetLifetimeStats() {
        lifetimeKeystrokes = 0L;
        lifetimeActiveNanos = 0L;
        lastPrintableKeyNanos = 0L;
        installedEpochMs = System.currentTimeMillis();
    }

    private void recordLifetimePrintableKey(long nowNanos) {
        lifetimeKeystrokes++;
        if (lastPrintableKeyNanos == 0L) {
            lifetimeActiveNanos += BURST_START_KEY_NANOS;
        } else {
            long delta = nowNanos - lastPrintableKeyNanos;
            if (delta > 0L && delta <= MAX_ACTIVE_KEY_GAP_NANOS) {
                lifetimeActiveNanos += delta;
            } else if (delta > MAX_ACTIVE_KEY_GAP_NANOS) {
                lifetimeActiveNanos += BURST_START_KEY_NANOS;
            }
        }
        lastPrintableKeyNanos = nowNanos;
    }

    private LifetimeStats buildLifetimeStats() {
        return new LifetimeStats(lifetimeKeystrokes, lifetimeActiveNanos / 1_000_000L, installedEpochMs);
    }

    public record TrackerSnapshot(
            IdleManager.State state,
            int displayWpm,
            int rawWpm,
            long sessionKeystrokes,
            long sessionDurationMs,
            int lifetimeAvgWpm,
            boolean hasLifetimeAvgWpm,
            long lifetimeKeystrokes,
            long lifetimeActiveMs,
            String hookErrorMessage
    ) {
        public boolean isTypingActive() {
            return state == IdleManager.State.ACTIVE;
        }
    }
}
