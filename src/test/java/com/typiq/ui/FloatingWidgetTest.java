package com.typiq.ui;

import com.typiq.config.AppSettings;
import com.typiq.engine.IdleManager;
import com.typiq.engine.SpeedCalculator;
import com.typiq.engine.TypingTrackerService;
import com.typiq.model.ActivityEvent;
import com.typiq.model.KeyEventKind;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FloatingWidgetTest {

    @Test
    void showsOnTypingHidesAfterIdleAndReappearsOnResumeWithoutStealingFocus() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());

        TypingTrackerService service = new TypingTrackerService(
                new SpeedCalculator(),
                new IdleManager(2_000_000_000L, 15_000_000_000L)
        );
        service.setStateReady();

        final FloatingWidget[] widgetHolder = new FloatingWidget[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                FloatingWidget widget = new FloatingWidget(
                        AppSettings.defaults().withConsent(true, true),
                        () -> {},
                        () -> {},
                        p -> {},
                        () -> {}
                );
                widgetHolder[0] = widget;

                assertFalse(widget.getFocusableWindowState());
                assertFalse(widget.isAutoRequestFocus());
                assertTrue(widget.isAlwaysOnTop());

                long t0 = 1_000_000_000_000L;
                widget.updateSnapshot(service.sampleSnapshot(t0));
                assertFalse(widget.isVisible());

                // Typing starts -> widget becomes visible with WPM > 0
                for (int i = 0; i < 6; i++) {
                    service.recordActivity(new ActivityEvent(t0 + i * 180_000_000L, KeyEventKind.PRINTABLE_CHAR));
                }
                TypingTrackerService.TrackerSnapshot active = service.sampleSnapshot(t0 + 1_100_000_000L);
                assertTrue(active.isTypingActive());
                assertTrue(active.displayWpm() > 0);
                widget.updateSnapshot(active);
                assertTrue(widget.isVisible());

                // Idle past 2 seconds -> widget hides
                TypingTrackerService.TrackerSnapshot idle = service.sampleSnapshot(t0 + 3_200_000_000L);
                assertFalse(idle.isTypingActive());
                widget.updateSnapshot(idle);
                assertFalse(widget.isVisible());

                // Resume typing -> widget reappears
                service.recordActivity(new ActivityEvent(t0 + 3_500_000_000L, KeyEventKind.PRINTABLE_CHAR));
                TypingTrackerService.TrackerSnapshot resumed = service.sampleSnapshot(t0 + 3_600_000_000L);
                assertTrue(resumed.isTypingActive());
                widget.updateSnapshot(resumed);
                assertTrue(widget.isVisible());

                // Live theme switching across all themes including Case File works safely
                for (AppSettings.ThemeMode mode : AppSettings.ThemeMode.values()) {
                    widget.updateTheme(mode);
                }
                assertTrue(widget.isVisible());
                assertFalse(widget.getFocusableWindowState());
            });
        } finally {
            if (widgetHolder[0] != null) {
                SwingUtilities.invokeAndWait(() -> widgetHolder[0].dispose());
            }
        }
    }
}
