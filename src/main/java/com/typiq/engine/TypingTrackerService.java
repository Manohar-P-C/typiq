package com.typiq.engine;

import com.typiq.diag.DiagnosticLogger;
import com.typiq.model.ActivityEvent;
import com.typiq.model.KeyEventKind;

import java.util.Objects;

/**
 * Coordinates {@link SpeedCalculator} and {@link IdleManager} to expose a consistent,
 * thread-safe {@link TrackerSnapshot} to the Swing UI.
 */
public final class TypingTrackerService {
    private final SpeedCalculator speedCalculator;
    private final IdleManager idleManager;
    private String hookErrorMessage;
    private IdleManager.State lastLoggedState;
    private int lastLoggedWpm = -1;
    private long lastLoggedKeys = -1;

    public TypingTrackerService() {
        this(new SpeedCalculator(), new IdleManager());
    }

    public TypingTrackerService(SpeedCalculator speedCalculator, IdleManager idleManager) {
        this.speedCalculator = Objects.requireNonNull(speedCalculator, "speedCalculator");
        this.idleManager = Objects.requireNonNull(idleManager, "idleManager");
    }

    public synchronized void setIdleTimeoutMs(int idleTimeoutMs) {
        idleManager.setIdleTimeoutMs(idleTimeoutMs);
    }

    public synchronized void setStateDisabled(String errorMessage) {
        hookErrorMessage = errorMessage;
        idleManager.setDisabled();
        speedCalculator.reset();
    }

    public synchronized void setStatePaused() {
        hookErrorMessage = null;
        idleManager.setPaused();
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
        DiagnosticLogger.log("TRACKER_UPDATED",
                "state=" + idleManager.getState()
                        + " totalKeys=" + speedCalculator.getSessionKeystrokes()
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
        if (current != prev || current != lastLoggedState) {
            DiagnosticLogger.log("IDLE_STATE_TRANSITION", "from=" + lastLoggedState + " to=" + current);
            lastLoggedState = current;
        }
        if (speed.displayWpm() != lastLoggedWpm || speed.sessionKeystrokes() != lastLoggedKeys) {
            DiagnosticLogger.log("WPM_UPDATED",
                    "value=" + speed.displayWpm() + " raw=" + speed.rawWpm()
                            + " totalKeys=" + speed.sessionKeystrokes()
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
                hookErrorMessage
        );
    }

    public synchronized void resetSession() {
        idleManager.resetSession();
        speedCalculator.reset();
    }

    public record TrackerSnapshot(
            IdleManager.State state,
            int displayWpm,
            int rawWpm,
            long sessionKeystrokes,
            long sessionDurationMs,
            String hookErrorMessage
    ) {
        public boolean isTypingActive() {
            return state == IdleManager.State.ACTIVE;
        }
    }
}
