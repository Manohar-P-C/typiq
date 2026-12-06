package com.typiq.hook;

import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.NativeHookException;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener;
import com.typiq.diag.DiagnosticLogger;
import com.typiq.model.ActivityEvent;
import com.typiq.model.KeyEventKind;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Manages registration and unregistration of the JNativeHook global keyboard hook.
 * Translates key-press events into anonymous {@link ActivityEvent} ticks while
 * suppressing key-repeat flooding and never logging or exposing key characters.
 */
public final class KeyboardMonitor {
    private static final String JNATIVEHOOK_LOGGER_NAME = "com.github.kwhat.jnativehook";
    private static final long STALE_HELD_KEY_NANOS = 1_500_000_000L;

    private final Consumer<ActivityEvent> eventConsumer;
    private final Map<Integer, Long> heldKeyLastEventNanos = new HashMap<>();
    private final NativeKeyListener listener;

    private boolean active;
    private String lastError;

    public KeyboardMonitor(Consumer<ActivityEvent> eventConsumer) {
        this.eventConsumer = Objects.requireNonNull(eventConsumer, "eventConsumer");
        this.listener = new NativeKeyListener() {
            @Override
            public void nativeKeyPressed(NativeKeyEvent event) {
                handleKeyPressed(event);
            }

            @Override
            public void nativeKeyReleased(NativeKeyEvent event) {
                handleKeyReleased(event);
            }

            @Override
            public void nativeKeyTyped(NativeKeyEvent event) {
                // Intentionally unused: avoids reading character payloads and IME quirks.
            }
        };
        silenceHookLogger();
    }

    /**
     * Registers the global keyboard hook. Must only be called after explicit user consent.
     *
     * @return {@code true} if the hook is active, {@code false} if registration failed.
     */
    public synchronized boolean start() {
        if (active) {
            return true;
        }
        silenceHookLogger();
        synchronized (heldKeyLastEventNanos) {
            heldKeyLastEventNanos.clear();
        }
        lastError = null;

        try {
            if (GlobalScreen.isNativeHookRegistered()) {
                GlobalScreen.unregisterNativeHook();
            }
            // Clear any previously terminated executor so registerNativeHook() constructs a fresh DefaultDispatchService.
            // Setting a custom dispatcher *before* registerNativeHook() causes JNativeHook to shut it down and skip
            // creating a new executor, leaving GlobalScreen.eventExecutor terminated.
            GlobalScreen.setEventDispatcher(null);
            GlobalScreen.registerNativeHook();
            GlobalScreen.removeNativeKeyListener(listener);
            GlobalScreen.addNativeKeyListener(listener);
            active = GlobalScreen.isNativeHookRegistered();
            DiagnosticLogger.log("HOOK_START", "active=" + active);
            if (!active) {
                cleanupAfterFailure("Windows global keyboard hook did not become active.");
            }
            return active;
        } catch (NativeHookException | LinkageError | RuntimeException ex) {
            cleanupAfterFailure(formatHookFailure(ex));
            return false;
        }
    }

    public synchronized void stop() {
        synchronized (heldKeyLastEventNanos) {
            heldKeyLastEventNanos.clear();
        }
        if (!active && !GlobalScreen.isNativeHookRegistered()) {
            GlobalScreen.setEventDispatcher(null);
            return;
        }
        try {
            GlobalScreen.removeNativeKeyListener(listener);
            if (GlobalScreen.isNativeHookRegistered()) {
                GlobalScreen.unregisterNativeHook();
            }
        } catch (NativeHookException | LinkageError | RuntimeException ex) {
            lastError = formatHookFailure(ex);
        } finally {
            GlobalScreen.setEventDispatcher(null);
            active = false;
            DiagnosticLogger.log("HOOK_STOP", "active=false");
        }
    }

    public synchronized boolean isActive() {
        return active && GlobalScreen.isNativeHookRegistered();
    }

    public synchronized String getLastError() {
        return lastError;
    }

    private void handleKeyPressed(NativeKeyEvent event) {
        try {
            long nowNanos = System.nanoTime();
            int keyCode = event.getKeyCode();
            int rawCode = event.getRawCode();
            int modifiers = event.getModifiers();
            int location = event.getKeyLocation();
            DiagnosticLogger.log("KEY_EVENT_RECEIVED",
                    "phase=PRESSED ts=" + nowNanos + " code=" + keyCode + " raw=" + rawCode
                            + " mods=" + modifiers + " loc=" + location);

            if (keyCode == NativeKeyEvent.VC_ALT || keyCode == NativeKeyEvent.VC_META) {
                // Focus/task switches can swallow prior KEYUP events in other windows.
                synchronized (heldKeyLastEventNanos) {
                    heldKeyLastEventNanos.clear();
                }
            }
            if (keyCode != NativeKeyEvent.VC_UNDEFINED) {
                synchronized (heldKeyLastEventNanos) {
                    Long lastNanos = heldKeyLastEventNanos.get(keyCode);
                    if (lastNanos != null && (nowNanos - lastNanos) < STALE_HELD_KEY_NANOS) {
                        // Refresh timestamp so continuously held keys stay suppressed, while dropped KEYUP self-heals.
                        heldKeyLastEventNanos.put(keyCode, nowNanos);
                        DiagnosticLogger.log("KEY_EVENT_REPEAT_IGNORED", "code=" + keyCode);
                        return;
                    }
                    heldKeyLastEventNanos.put(keyCode, nowNanos);
                }
            }
            KeyEventKind kind = KeyFilter.classify(event);
            boolean printable = kind == KeyEventKind.PRINTABLE_CHAR;
            DiagnosticLogger.log("KEY_EVENT_FILTERED",
                    "code=" + keyCode + " mods=" + modifiers + " kind=" + kind + " printable=" + printable);
            if (kind == KeyEventKind.IGNORED) {
                return;
            }
            DiagnosticLogger.log("KEY_EVENT_ACCEPTED", "ts=" + nowNanos + " printable=" + printable + " kind=" + kind);
            eventConsumer.accept(new ActivityEvent(nowNanos, kind));
        } catch (RuntimeException ex) {
            DiagnosticLogger.log("HOOK_LISTENER_ERROR", "type=" + ex.getClass().getSimpleName());
        }
    }

    private void handleKeyReleased(NativeKeyEvent event) {
        try {
            int keyCode = event.getKeyCode();
            DiagnosticLogger.log("KEY_EVENT_RELEASED", "ts=" + System.nanoTime() + " code=" + keyCode);
            if (keyCode != NativeKeyEvent.VC_UNDEFINED) {
                synchronized (heldKeyLastEventNanos) {
                    heldKeyLastEventNanos.remove(keyCode);
                }
            }
        } catch (RuntimeException ex) {
            DiagnosticLogger.log("HOOK_LISTENER_ERROR", "type=" + ex.getClass().getSimpleName());
        }
    }

    private void cleanupAfterFailure(String message) {
        lastError = message;
        active = false;
        DiagnosticLogger.log("HOOK_ERROR", "reason=" + message);
        try {
            GlobalScreen.removeNativeKeyListener(listener);
        } catch (RuntimeException | LinkageError ignored) {
            // Best-effort listener cleanup.
        }
        GlobalScreen.setEventDispatcher(null);
    }

    private static void silenceHookLogger() {
        Logger logger = Logger.getLogger(JNATIVEHOOK_LOGGER_NAME);
        logger.setLevel(Level.OFF);
        logger.setUseParentHandlers(false);
    }

    private static String formatHookFailure(Throwable error) {
        String detail = error.getMessage();
        if (detail == null || detail.isBlank()) {
            detail = error.getClass().getSimpleName();
        }
        return "Could not register the Windows global keyboard hook (" + detail
                + "). Monitoring remains safely disabled.";
    }
}
