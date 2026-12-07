package com.typiq.engine;

import com.typiq.config.LifetimeStats;
import com.typiq.model.ActivityEvent;
import com.typiq.model.KeyEventKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TypingTrackerServiceTest {
    private static final long MS = 1_000_000L;
    private static final long SEC = 1_000_000_000L;

    @Test
    void coordinatesMonitoringIdleAndSessionReset() {
        TypingTrackerService service = new TypingTrackerService();
        long t0 = 500 * SEC;

        // Disabled state ignores activity
        service.recordActivity(new ActivityEvent(t0, KeyEventKind.PRINTABLE_CHAR));
        assertEquals(IdleManager.State.DISABLED, service.sampleSnapshot(t0).state());
        assertEquals(0, service.sampleSnapshot(t0).sessionKeystrokes());

        service.setStateReady();
        for (int i = 0; i < 10; i++) {
            service.recordActivity(new ActivityEvent(t0 + i * 200L * MS, KeyEventKind.PRINTABLE_CHAR));
        }

        TypingTrackerService.TrackerSnapshot active = service.sampleSnapshot(t0 + 2 * SEC);
        assertTrue(active.isTypingActive());
        assertEquals(10, active.sessionKeystrokes());
        assertEquals(60, active.displayWpm());

        // Editing key keeps idle alive at 3.5s without inflating keystrokes
        service.recordActivity(new ActivityEvent(t0 + 3500 * MS, KeyEventKind.EDITING_NON_PRINTABLE));
        TypingTrackerService.TrackerSnapshot editing = service.sampleSnapshot(t0 + 4000 * MS);
        assertTrue(editing.isTypingActive());
        assertEquals(10, editing.sessionKeystrokes());

        // Goes idle 2s after last activity (at t0 + 5500ms)
        TypingTrackerService.TrackerSnapshot idle = service.sampleSnapshot(t0 + 5500 * MS);
        assertFalse(idle.isTypingActive());
        assertEquals(IdleManager.State.IDLE, idle.state());

        // Session clears after 15s of inactivity, but lifetime stats stay preserved
        TypingTrackerService.TrackerSnapshot reset = service.sampleSnapshot(t0 + 19_000 * MS);
        assertEquals(0, reset.sessionKeystrokes());
        assertEquals(0, reset.displayWpm());
        assertEquals(10, reset.lifetimeKeystrokes());
        assertTrue(reset.hasLifetimeAvgWpm());
        assertTrue(reset.lifetimeAvgWpm() >= 58 && reset.lifetimeAvgWpm() <= 63);
    }

    @Test
    void accumulatesLifetimeAverageWpmAcrossPausesSessionResetsAndRestarts() {
        long t0 = 100 * SEC;
        TypingTrackerService service = new TypingTrackerService();
        service.setStateReady();

        // Burst 1: 20 keys at 60 WPM (200 ms apart -> ~4s)
        for (int i = 0; i < 20; i++) {
            service.recordActivity(new ActivityEvent(t0 + i * 200L * MS, KeyEventKind.PRINTABLE_CHAR));
        }
        TypingTrackerService.TrackerSnapshot burst1 = service.sampleSnapshot(t0 + 4 * SEC);
        assertEquals(20, burst1.lifetimeKeystrokes());
        assertTrue(burst1.lifetimeAvgWpm() >= 58 && burst1.lifetimeAvgWpm() <= 62);

        // Long idle pause + session reset must NOT dilute lifetime average with idle time
        service.sampleSnapshot(t0 + 25 * SEC);
        service.resetSession();

        // Simulate app restart by loading persisted stats into a fresh TypingTrackerService
        LifetimeStats persisted = service.snapshotLifetimeStats();
        TypingTrackerService restarted = new TypingTrackerService(
                new SpeedCalculator(),
                new IdleManager(),
                persisted
        );
        restarted.setStateReady();

        // Burst 2: 30 keys at ~90 WPM (133 ms apart -> ~4s)
        long t1 = 1_000 * SEC;
        for (int i = 0; i < 30; i++) {
            restarted.recordActivity(new ActivityEvent(t1 + i * 133L * MS, KeyEventKind.PRINTABLE_CHAR));
        }
        TypingTrackerService.TrackerSnapshot combined = restarted.sampleSnapshot(t1 + 4 * SEC);
        assertEquals(50, combined.lifetimeKeystrokes());
        assertTrue(combined.lifetimeAvgWpm() >= 70 && combined.lifetimeAvgWpm() <= 80,
                "Expected weighted lifetime avg around 75 WPM, got " + combined.lifetimeAvgWpm());

        restarted.resetLifetimeStats();
        TypingTrackerService.TrackerSnapshot cleared = restarted.sampleSnapshot(t1 + 5 * SEC);
        assertEquals(0, cleared.lifetimeKeystrokes());
        assertFalse(cleared.hasLifetimeAvgWpm());
        assertEquals(0, cleared.lifetimeAvgWpm());
    }

    @Test
    void surfacesHookErrorMessageWhenDisabled() {
        TypingTrackerService service = new TypingTrackerService();
        service.setStateDisabled("Hook failed");
        TypingTrackerService.TrackerSnapshot snap = service.sampleSnapshot(10 * SEC);
        assertEquals(IdleManager.State.DISABLED, snap.state());
        assertEquals("Hook failed", snap.hookErrorMessage());
    }
}
