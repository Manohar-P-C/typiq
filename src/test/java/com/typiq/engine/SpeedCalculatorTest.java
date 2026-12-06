package com.typiq.engine;

import com.typiq.model.KeyEventKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpeedCalculatorTest {
    private static final long MS = 1_000_000L;
    private static final long SEC = 1_000_000_000L;

    @Test
    void estimatesSteadySixtyWpmOverRollingWindow() {
        SpeedCalculator calc = new SpeedCalculator();
        long start = 100L * SEC;

        // 5 keystrokes/sec = 60 WPM over 12 seconds.
        for (int i = 0; i < 60; i++) {
            calc.recordEvent(start + i * 200L * MS, KeyEventKind.PRINTABLE_CHAR);
        }
        SpeedCalculator.SpeedSnapshot snapshot = calc.sample(start + 12 * SEC);
        assertEquals(60, snapshot.sessionKeystrokes());
        assertTrue(snapshot.rawWpm() >= 58 && snapshot.rawWpm() <= 62,
                "Expected raw WPM near 60, got " + snapshot.rawWpm());
        assertTrue(snapshot.displayWpm() >= 58 && snapshot.displayWpm() <= 62);
    }

    @Test
    void avoidsSingleKeystrokeSpikeAndHandlesSlowAndBurstTyping() {
        SpeedCalculator calc = new SpeedCalculator();
        long t0 = 10L * SEC;

        calc.recordEvent(t0, KeyEventKind.PRINTABLE_CHAR);
        assertEquals(0, calc.sample(t0 + 50 * MS).displayWpm());

        // Burst: 20 keys in 2 seconds -> (20/5) / (2/60) = 120 WPM.
        for (int i = 1; i < 20; i++) {
            calc.recordEvent(t0 + i * 100L * MS, KeyEventKind.PRINTABLE_CHAR);
        }
        SpeedCalculator.SpeedSnapshot burst = calc.sample(t0 + 2 * SEC);
        assertEquals(120, burst.rawWpm());

        // After 10 seconds without typing, window expires completely.
        SpeedCalculator.SpeedSnapshot afterPause = calc.sample(t0 + 13 * SEC);
        assertEquals(0, afterPause.rawWpm());
        assertEquals(0, afterPause.displayWpm());
    }

    @Test
    void ignoresEditingNonPrintableForWpmAndSupportsReset() {
        SpeedCalculator calc = new SpeedCalculator();
        long t0 = 50L * SEC;

        for (int i = 0; i < 10; i++) {
            calc.recordEvent(t0 + i * 200L * MS, KeyEventKind.PRINTABLE_CHAR);
            calc.recordEvent(t0 + i * 200L * MS + 50 * MS, KeyEventKind.EDITING_NON_PRINTABLE);
        }

        SpeedCalculator.SpeedSnapshot snapshot = calc.sample(t0 + 2 * SEC);
        assertEquals(10, snapshot.sessionKeystrokes());
        assertEquals(60, snapshot.rawWpm());

        calc.reset();
        SpeedCalculator.SpeedSnapshot reset = calc.sample(t0 + 3 * SEC);
        assertEquals(0, reset.sessionKeystrokes());
        assertEquals(0, reset.displayWpm());
        assertEquals(0L, reset.sessionDurationMs());
    }
}
