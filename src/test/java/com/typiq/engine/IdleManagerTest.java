package com.typiq.engine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdleManagerTest {
    private static final long MS = 1_000_000L;
    private static final long SEC = 1_000_000_000L;

    @Test
    void transitionsActiveToIdleAtTimeoutAndResetsAfterSessionGap() {
        IdleManager manager = new IdleManager();
        assertEquals(IdleManager.State.DISABLED, manager.getState());

        manager.setReady();
        assertEquals(IdleManager.State.IDLE, manager.getState());

        long t0 = 100 * SEC;
        assertFalse(manager.recordActivity(t0));
        assertEquals(IdleManager.State.ACTIVE, manager.getState());

        // Still active at 1999 ms
        assertFalse(manager.tick(t0 + 1999 * MS));
        assertEquals(IdleManager.State.ACTIVE, manager.getState());

        // Hides at 2000 ms
        assertFalse(manager.tick(t0 + 2000 * MS));
        assertEquals(IdleManager.State.IDLE, manager.getState());

        // Resuming after 4s stays in same session
        assertFalse(manager.recordActivity(t0 + 4 * SEC));
        assertEquals(IdleManager.State.ACTIVE, manager.getState());

        // Idle past 15s resets session
        assertTrue(manager.tick(t0 + 19 * SEC));
        assertEquals(IdleManager.State.IDLE, manager.getState());
    }

    @Test
    void pausedAndDisabledIgnoreActivity() {
        IdleManager manager = new IdleManager();
        assertFalse(manager.recordActivity(10 * SEC));
        assertEquals(IdleManager.State.DISABLED, manager.getState());

        manager.setReady();
        manager.setPaused();
        assertEquals(IdleManager.State.PAUSED, manager.getState());
        assertFalse(manager.recordActivity(11 * SEC));
        assertEquals(IdleManager.State.PAUSED, manager.getState());

        manager.setReady();
        assertEquals(IdleManager.State.IDLE, manager.getState());
    }
}
