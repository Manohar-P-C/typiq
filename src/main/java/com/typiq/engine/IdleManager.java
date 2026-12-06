package com.typiq.engine;

/**
 * Tracks monitoring lifecycle and typing activity/idle transitions.
 */
public final class IdleManager {
    public enum State {
        /** Global monitoring consent not granted or unavailable due to hook error. */
        DISABLED,
        /** Consent granted, but user temporarily paused monitoring. */
        PAUSED,
        /** Monitoring is active and waiting for typing activity. */
        IDLE,
        /** User typed recently within the configured idle timeout. */
        ACTIVE
    }

    public static final long DEFAULT_IDLE_TIMEOUT_NANOS = 2_000_000_000L;
    public static final long DEFAULT_SESSION_RESET_NANOS = 15_000_000_000L;

    private long idleTimeoutNanos;
    private final long sessionResetNanos;
    private State state = State.DISABLED;
    private long lastActivityNanos;

    public IdleManager() {
        this(DEFAULT_IDLE_TIMEOUT_NANOS, DEFAULT_SESSION_RESET_NANOS);
    }

    public IdleManager(long idleTimeoutNanos, long sessionResetNanos) {
        if (idleTimeoutNanos <= 0) {
            throw new IllegalArgumentException("idleTimeoutNanos must be positive");
        }
        if (sessionResetNanos < idleTimeoutNanos) {
            throw new IllegalArgumentException("sessionResetNanos must be >= idleTimeoutNanos");
        }
        this.idleTimeoutNanos = idleTimeoutNanos;
        this.sessionResetNanos = sessionResetNanos;
    }

    public synchronized void setIdleTimeoutMs(int idleTimeoutMs) {
        if (idleTimeoutMs < 500) {
            throw new IllegalArgumentException("idleTimeoutMs must be >= 500");
        }
        this.idleTimeoutNanos = idleTimeoutMs * 1_000_000L;
    }

    public synchronized long getIdleTimeoutMs() {
        return idleTimeoutNanos / 1_000_000L;
    }

    public synchronized State getState() {
        return state;
    }

    public synchronized void setDisabled() {
        state = State.DISABLED;
        lastActivityNanos = 0L;
    }

    public synchronized void setPaused() {
        if (state != State.DISABLED) {
            state = State.PAUSED;
        }
    }

    public synchronized void setReady() {
        if (state != State.IDLE && state != State.ACTIVE) {
            state = State.IDLE;
        }
    }

    /**
     * Marks typing activity at {@code nowNanos}.
     *
     * @return {@code true} if the previous session expired past the reset boundary
     *         and the caller should reset session statistics first.
     */
    public synchronized boolean recordActivity(long nowNanos) {
        if (state == State.DISABLED || state == State.PAUSED) {
            return false;
        }
        boolean expiredSession = lastActivityNanos > 0L && (nowNanos - lastActivityNanos) >= sessionResetNanos;
        lastActivityNanos = nowNanos;
        state = State.ACTIVE;
        return expiredSession;
    }

    /**
     * Advances timers for {@code nowNanos}.
     *
     * @return {@code true} if the idle gap exceeded the session reset boundary
     *         and session statistics should be cleared.
     */
    public synchronized boolean tick(long nowNanos) {
        if (state == State.DISABLED || state == State.PAUSED) {
            return false;
        }
        if (lastActivityNanos == 0L) {
            state = State.IDLE;
            return false;
        }
        long elapsedSinceLast = nowNanos - lastActivityNanos;
        if (elapsedSinceLast >= sessionResetNanos) {
            state = State.IDLE;
            lastActivityNanos = 0L;
            return true;
        }
        if (state == State.ACTIVE && elapsedSinceLast >= idleTimeoutNanos) {
            state = State.IDLE;
        }
        return false;
    }

    public synchronized void resetSession() {
        lastActivityNanos = 0L;
        if (state == State.ACTIVE) {
            state = State.IDLE;
        }
    }
}
