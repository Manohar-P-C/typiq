package com.typiq.hook;

import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.NativeInputEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import com.typiq.engine.IdleManager;
import com.typiq.engine.TypingTrackerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyboardMonitorTest {
    private KeyboardMonitor monitor;

    @AfterEach
    void tearDown() {
        if (monitor != null) {
            monitor.stop();
        }
    }

    @Test
    void startAndRestartKeepGlobalScreenDispatcherAliveAndDeliverKeyEvents() throws Exception {
        TypingTrackerService service = new TypingTrackerService();
        service.setStateReady();
        monitor = new KeyboardMonitor(service::recordActivity);

        assertTrue(monitor.start(), "Initial hook registration failed: " + monitor.getLastError());
        assertTrue(monitor.isActive());
        assertDispatcherAlive();

        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_H, 0);
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_H, 0);
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_I, 0);
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_I, 0);
        waitForCondition(() -> service.sampleSnapshot(System.nanoTime()).sessionKeystrokes() == 2, 3000);

        TypingTrackerService.TrackerSnapshot snap1 = service.sampleSnapshot(System.nanoTime());
        assertEquals(IdleManager.State.ACTIVE, snap1.state());
        assertEquals(2, snap1.sessionKeystrokes());
        assertTrue(snap1.displayWpm() > 0);

        // Pause -> Resume cycle must also preserve a live GlobalScreen dispatcher.
        monitor.stop();
        assertFalse(monitor.isActive());

        assertTrue(monitor.start(), "Restart hook registration failed: " + monitor.getLastError());
        assertTrue(monitor.isActive());
        assertDispatcherAlive();

        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_SPACE, 0);
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_SPACE, 0);
        waitForCondition(() -> service.sampleSnapshot(System.nanoTime()).sessionKeystrokes() == 3, 3000);

        TypingTrackerService.TrackerSnapshot snap2 = service.sampleSnapshot(System.nanoTime());
        assertEquals(IdleManager.State.ACTIVE, snap2.state());
        assertEquals(3, snap2.sessionKeystrokes());
    }

    @Test
    void suppressesHeldKeyRepeatsAndIgnoresShortcutsWhileAcceptingNormalTyping() throws Exception {
        TypingTrackerService service = new TypingTrackerService();
        service.setStateReady();
        monitor = new KeyboardMonitor(service::recordActivity);
        assertTrue(monitor.start());

        // Held key 'A' repeated twice without release should only count once
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_A, 0);
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_A, 0);
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_A, 0);
        // Modifier-only and Ctrl+C shortcut must not count
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_SHIFT, NativeInputEvent.SHIFT_L_MASK);
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_SHIFT, 0);
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_C, NativeInputEvent.CTRL_L_MASK);
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_C, 0);
        // Second real printable key after release counts
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_A, 0);
        dispatchSyntheticNativeEvent(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_A, 0);

        waitForCondition(() -> service.sampleSnapshot(System.nanoTime()).sessionKeystrokes() == 2, 3000);
        TypingTrackerService.TrackerSnapshot snap = service.sampleSnapshot(System.nanoTime());
        assertEquals(2, snap.sessionKeystrokes());
        assertEquals(IdleManager.State.ACTIVE, snap.state());
    }

    private static void assertDispatcherAlive() throws Exception {
        Field execField = GlobalScreen.class.getDeclaredField("eventExecutor");
        execField.setAccessible(true);
        ExecutorService executor = (ExecutorService) execField.get(null);
        assertNotNull(executor, "GlobalScreen.eventExecutor must not be null");
        assertFalse(executor.isShutdown(), "GlobalScreen.eventExecutor must not be shutdown");
        assertFalse(executor.isTerminated(), "GlobalScreen.eventExecutor must not be terminated");
    }

    private static void dispatchSyntheticNativeEvent(int id, int keyCode, int modifiers) throws Exception {
        Class<?> hookThreadClass = Class.forName("com.github.kwhat.jnativehook.GlobalScreen$NativeHookThread");
        Method dispatchMethod = hookThreadClass.getDeclaredMethod("dispatchEvent", NativeInputEvent.class);
        dispatchMethod.setAccessible(true);
        NativeKeyEvent event = new NativeKeyEvent(id, modifiers, 0, keyCode, NativeKeyEvent.CHAR_UNDEFINED);
        dispatchMethod.invoke(null, event);
    }

    private static void waitForCondition(Check condition, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.ok()) {
                return;
            }
            Thread.sleep(20);
        }
        assertTrue(condition.ok(), "Timed out waiting for asynchronous hook dispatch");
    }

    @FunctionalInterface
    private interface Check {
        boolean ok();
    }
}
