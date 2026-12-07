package com.typiq.ui;

import com.typiq.config.AppSettings;
import com.typiq.diag.DiagnosticLogger;
import com.typiq.engine.IdleManager;
import com.typiq.engine.TypingTrackerService;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JWindow;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Always-on-top, non-focus-stealing translucent floating WPM widget.
 * Must only be constructed and mutated on the Swing Event Dispatch Thread (EDT).
 */
public final class FloatingWidget extends JWindow {
    private static final int WIDGET_WIDTH = 248;
    private static final int WIDGET_HEIGHT = 102;
    private static final int CORNER_ARC = 22;
    private static final int SCREEN_MARGIN = 20;

    private ThemePalette palette;
    private IdleManager.State currentState = IdleManager.State.DISABLED;
    private int pulsePhase;
    private int lastLoggedUiWpm = -1;
    private long lastLoggedUiKeys = -1;
    private IdleManager.State lastLoggedUiState;
    private boolean lastLoggedUiVisible;

    private final GlassCardPanel cardPanel;
    private final PulseDotIndicator statusDot;
    private final JLabel statusLabel;
    private final JLabel wpmValueLabel;
    private final JLabel wpmUnitLabel;
    private final JLabel avgWpmLabel;
    private final JLabel sessionMetaLabel;
    private final JLabel brandLabel;
    private final GlyphButton pauseResumeButton;
    private final GlyphButton settingsButton;
    private final GlyphButton hideButton;

    private final Consumer<Point> onPositionChanged;
    private boolean manualVisible;
    private boolean manuallyDismissedDuringBurst;
    private Point dragOffset;
    private boolean dragged;

    public FloatingWidget(
            AppSettings settings,
            Runnable onTogglePause,
            Runnable onOpenSettings,
            Consumer<Point> onPositionChanged,
            Runnable onManualHide
    ) {
        Objects.requireNonNull(settings, "settings");
        this.palette = ThemePalette.resolve(settings.theme());
        this.onPositionChanged = Objects.requireNonNull(onPositionChanged, "onPositionChanged");

        setAlwaysOnTop(true);
        setFocusableWindowState(false);
        setAutoRequestFocus(false);
        setBackground(new Color(0, 0, 0, 0));
        setSize(WIDGET_WIDTH, WIDGET_HEIGHT);

        cardPanel = new GlassCardPanel();
        cardPanel.setLayout(new BorderLayout(0, 4));
        cardPanel.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 12));
        cardPanel.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));

        // Header row: status dot + state label on left, compact action controls on right.
        JPanel headerRow = new JPanel(new BorderLayout(6, 0));
        headerRow.setOpaque(false);

        JPanel statusGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        statusGroup.setOpaque(false);
        statusDot = new PulseDotIndicator();
        statusLabel = new JLabel("Ready");
        statusLabel.setFont(new Font("Segoe UI", Font.BOLD, 11));
        statusGroup.add(statusDot);
        statusGroup.add(statusLabel);

        JPanel controlGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        controlGroup.setOpaque(false);
        pauseResumeButton = new GlyphButton(GlyphButton.Glyph.PAUSE, "Pause or resume monitoring", onTogglePause);
        settingsButton = new GlyphButton(GlyphButton.Glyph.SETTINGS, "Open Typiq settings", onOpenSettings);
        hideButton = new GlyphButton(GlyphButton.Glyph.HIDE, "Hide widget", () -> {
            manualVisible = false;
            if (currentState == IdleManager.State.ACTIVE) {
                manuallyDismissedDuringBurst = true;
            }
            setWidgetVisible(false);
            if (onManualHide != null) {
                onManualHide.run();
            }
        });
        controlGroup.add(pauseResumeButton);
        controlGroup.add(settingsButton);
        controlGroup.add(hideButton);

        headerRow.add(statusGroup, BorderLayout.WEST);
        headerRow.add(controlGroup, BorderLayout.EAST);

        // Main center metric row: prominent WPM number + compact metadata on right.
        JPanel metricRow = new JPanel(new BorderLayout(8, 0));
        metricRow.setOpaque(false);

        JPanel wpmGroup = new JPanel();
        wpmGroup.setOpaque(false);
        wpmGroup.setLayout(new BoxLayout(wpmGroup, BoxLayout.X_AXIS));

        wpmValueLabel = new JLabel("0");
        wpmValueLabel.setFont(new Font("Segoe UI", Font.BOLD, 32));
        wpmValueLabel.setAlignmentY(BOTTOM_ALIGNMENT);

        wpmUnitLabel = new JLabel("WPM");
        wpmUnitLabel.setFont(new Font("Segoe UI", Font.BOLD, 11));
        wpmUnitLabel.setAlignmentY(BOTTOM_ALIGNMENT);
        wpmUnitLabel.setBorder(BorderFactory.createEmptyBorder(0, 5, 5, 0));

        wpmGroup.add(wpmValueLabel);
        wpmGroup.add(wpmUnitLabel);

        JPanel metaColumn = new JPanel();
        metaColumn.setOpaque(false);
        metaColumn.setLayout(new BoxLayout(metaColumn, BoxLayout.Y_AXIS));
        metaColumn.add(Box.createVerticalGlue());

        brandLabel = new JLabel("Typiq");
        brandLabel.setFont(new Font("Segoe UI", Font.BOLD, 10));
        brandLabel.setAlignmentX(RIGHT_ALIGNMENT);

        avgWpmLabel = new JLabel("Avg -- WPM");
        avgWpmLabel.setFont(new Font("Segoe UI", Font.BOLD, 11));
        avgWpmLabel.setAlignmentX(RIGHT_ALIGNMENT);

        sessionMetaLabel = new JLabel("0 keys \u2022 0:00");
        sessionMetaLabel.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        sessionMetaLabel.setAlignmentX(RIGHT_ALIGNMENT);

        metaColumn.add(brandLabel);
        metaColumn.add(Box.createVerticalStrut(1));
        metaColumn.add(avgWpmLabel);
        metaColumn.add(Box.createVerticalStrut(1));
        metaColumn.add(sessionMetaLabel);

        metricRow.add(wpmGroup, BorderLayout.WEST);
        metricRow.add(metaColumn, BorderLayout.EAST);

        cardPanel.add(headerRow, BorderLayout.NORTH);
        cardPanel.add(metricRow, BorderLayout.CENTER);
        setContentPane(cardPanel);

        installDragBehavior();
        applyPalette();
        applyPosition(settings);
    }

    public void updateTheme(AppSettings.ThemeMode mode) {
        this.palette = ThemePalette.resolve(mode);
        applyPalette();
        repaint();
    }

    public void applyPosition(AppSettings settings) {
        Point target;
        if (settings.hasSavedPosition()) {
            target = clampToWorkArea(new Point(settings.widgetX(), settings.widgetY()));
        } else {
            target = computeCornerPosition(settings.corner());
        }
        setLocation(target);
    }

    public void snapToCorner(AppSettings.WidgetCorner corner) {
        setLocation(computeCornerPosition(corner));
    }

    public void setManualVisible(boolean visible) {
        this.manualVisible = visible;
        if (visible) {
            this.manuallyDismissedDuringBurst = false;
        }
        setWidgetVisible(visible || currentState == IdleManager.State.ACTIVE);
    }

    public boolean isManualVisible() {
        return manualVisible;
    }

    public void updateSnapshot(TypingTrackerService.TrackerSnapshot snapshot) {
        IdleManager.State previousState = currentState;
        currentState = snapshot.state();
        pulsePhase = (pulsePhase + 1) % 8;

        if (previousState == IdleManager.State.ACTIVE && currentState != IdleManager.State.ACTIVE) {
            manuallyDismissedDuringBurst = false;
        }
        if (currentState == IdleManager.State.ACTIVE && manualVisible) {
            // Once typing begins after a manual peek, return to normal auto-hide after idle.
            manualVisible = false;
        }

        wpmValueLabel.setText(Integer.toString(snapshot.displayWpm()));
        avgWpmLabel.setText(snapshot.hasLifetimeAvgWpm()
                ? "Avg " + snapshot.lifetimeAvgWpm() + " WPM"
                : "Avg -- WPM");
        sessionMetaLabel.setText(formatSessionMeta(snapshot.sessionKeystrokes(), snapshot.sessionDurationMs()));

        switch (currentState) {
            case ACTIVE -> {
                statusLabel.setText("Typing");
                pauseResumeButton.setGlyph(GlyphButton.Glyph.PAUSE);
                pauseResumeButton.setToolTipText("Pause monitoring");
            }
            case IDLE -> {
                statusLabel.setText("Ready");
                pauseResumeButton.setGlyph(GlyphButton.Glyph.PAUSE);
                pauseResumeButton.setToolTipText("Pause monitoring");
            }
            case PAUSED -> {
                statusLabel.setText("Paused");
                pauseResumeButton.setGlyph(GlyphButton.Glyph.PLAY);
                pauseResumeButton.setToolTipText("Resume monitoring");
            }
            case DISABLED -> {
                statusLabel.setText(snapshot.hookErrorMessage() == null ? "Disabled" : "Hook Off");
                pauseResumeButton.setGlyph(GlyphButton.Glyph.PLAY);
                pauseResumeButton.setToolTipText("Enable monitoring");
            }
        }
        applyStatusForeground();

        statusDot.repaint();
        boolean shouldShow = manualVisible
                || (currentState == IdleManager.State.ACTIVE && !manuallyDismissedDuringBurst);
        setWidgetVisible(shouldShow);
        if (currentState != lastLoggedUiState
                || snapshot.displayWpm() != lastLoggedUiWpm
                || snapshot.sessionKeystrokes() != lastLoggedUiKeys
                || isVisible() != lastLoggedUiVisible) {
            DiagnosticLogger.log("UI_WIDGET_UPDATED",
                    "edt=" + javax.swing.SwingUtilities.isEventDispatchThread()
                            + " state=" + currentState + " visible=" + isVisible()
                            + " wpm=" + snapshot.displayWpm()
                            + " keys=" + snapshot.sessionKeystrokes());
            lastLoggedUiState = currentState;
            lastLoggedUiWpm = snapshot.displayWpm();
            lastLoggedUiKeys = snapshot.sessionKeystrokes();
            lastLoggedUiVisible = isVisible();
        }
    }

    private void setWidgetVisible(boolean visible) {
        if (visible == isVisible()) {
            return;
        }
        if (visible) {
            setLocation(clampToWorkArea(getLocation()));
        }
        setVisible(visible);
    }

    private void applyPalette() {
        applyStatusForeground();
        wpmValueLabel.setForeground(palette.primaryText());
        wpmUnitLabel.setForeground(palette.secondaryText());
        avgWpmLabel.setForeground(palette.accent());
        sessionMetaLabel.setForeground(palette.secondaryText());
        brandLabel.setForeground(palette.mutedText());
        pauseResumeButton.repaint();
        settingsButton.repaint();
        hideButton.repaint();
        cardPanel.repaint();
    }

    private void applyStatusForeground() {
        Color statusColor = switch (currentState) {
            case ACTIVE -> palette.accent();
            case IDLE -> palette.secondaryText();
            case PAUSED, DISABLED -> palette.warningAccent();
        };
        statusLabel.setForeground(statusColor);
    }

    private void installDragBehavior() {
        MouseAdapter dragHandler = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1) {
                    Point windowLoc = getLocation();
                    dragOffset = new Point(e.getXOnScreen() - windowLoc.x, e.getYOnScreen() - windowLoc.y);
                    dragged = false;
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragOffset != null) {
                    Point raw = new Point(e.getXOnScreen() - dragOffset.x, e.getYOnScreen() - dragOffset.y);
                    setLocation(clampToWorkArea(raw));
                    dragged = true;
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (dragged) {
                    onPositionChanged.accept(getLocation());
                }
                dragOffset = null;
                dragged = false;
            }
        };
        cardPanel.addMouseListener(dragHandler);
        cardPanel.addMouseMotionListener(dragHandler);
    }

    private Point computeCornerPosition(AppSettings.WidgetCorner corner) {
        GraphicsConfiguration gc = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice()
                .getDefaultConfiguration();
        Rectangle work = getUsableWorkArea(gc);
        return switch (corner) {
            case BOTTOM_RIGHT -> new Point(
                    work.x + work.width - WIDGET_WIDTH - SCREEN_MARGIN,
                    work.y + work.height - WIDGET_HEIGHT - SCREEN_MARGIN
            );
            case BOTTOM_LEFT -> new Point(
                    work.x + SCREEN_MARGIN,
                    work.y + work.height - WIDGET_HEIGHT - SCREEN_MARGIN
            );
            case TOP_RIGHT -> new Point(
                    work.x + work.width - WIDGET_WIDTH - SCREEN_MARGIN,
                    work.y + SCREEN_MARGIN
            );
            case TOP_LEFT -> new Point(
                    work.x + SCREEN_MARGIN,
                    work.y + SCREEN_MARGIN
            );
        };
    }

    private Point clampToWorkArea(Point candidate) {
        GraphicsConfiguration targetConfig = findBestConfiguration(candidate);
        Rectangle work = getUsableWorkArea(targetConfig);
        int minX = work.x + 8;
        int maxX = Math.max(minX, work.x + work.width - WIDGET_WIDTH - 8);
        int minY = work.y + 8;
        int maxY = Math.max(minY, work.y + work.height - WIDGET_HEIGHT - 8);
        int clampedX = Math.max(minX, Math.min(maxX, candidate.x));
        int clampedY = Math.max(minY, Math.min(maxY, candidate.y));
        return new Point(clampedX, clampedY);
    }

    private static GraphicsConfiguration findBestConfiguration(Point point) {
        int centerX = point.x + WIDGET_WIDTH / 2;
        int centerY = point.y + WIDGET_HEIGHT / 2;
        GraphicsEnvironment env = GraphicsEnvironment.getLocalGraphicsEnvironment();
        for (GraphicsDevice device : env.getScreenDevices()) {
            GraphicsConfiguration gc = device.getDefaultConfiguration();
            if (gc.getBounds().contains(centerX, centerY)) {
                return gc;
            }
        }
        return env.getDefaultScreenDevice().getDefaultConfiguration();
    }

    private static Rectangle getUsableWorkArea(GraphicsConfiguration gc) {
        Rectangle bounds = gc.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        return new Rectangle(
                bounds.x + insets.left,
                bounds.y + insets.top,
                Math.max(WIDGET_WIDTH + 32, bounds.width - insets.left - insets.right),
                Math.max(WIDGET_HEIGHT + 32, bounds.height - insets.top - insets.bottom)
        );
    }

    private static String formatSessionMeta(long keystrokes, long durationMs) {
        long totalSeconds = Math.max(0L, durationMs / 1000L);
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        return String.format("%d keys \u2022 %d:%02d", keystrokes, minutes, seconds);
    }

    private final class GlassCardPanel extends JPanel {
        GlassCardPanel() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

            int w = getWidth();
            int h = getHeight();

            RoundRectangle2D.Float outer = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, CORNER_ARC, CORNER_ARC);
            g.setPaint(new GradientPaint(0, 0, palette.surfaceTop(), 0, h, palette.surfaceBottom()));
            g.fill(outer);

            if (palette.liquidGlass()) {
                java.awt.Shape oldClip = g.getClip();
                g.clip(outer);

                // Upper-left diagonal glossy specular sheen.
                g.setPaint(new GradientPaint(
                        0, 0, new Color(255, 255, 255, 82),
                        w * 0.65f, h * 0.72f, new Color(165, 235, 255, 6)
                ));
                g.fillRect(0, 0, w, h);

                // Subtle bottom-right aqua caustic refraction glow.
                g.setPaint(new GradientPaint(
                        w * 0.45f, h * 0.35f, new Color(45, 212, 191, 0),
                        w, h, new Color(56, 189, 248, 42)
                ));
                g.fillRect(0, 0, w, h);
                g.setClip(oldClip);

                RoundRectangle2D.Float inner = new RoundRectangle2D.Float(
                        1.6f, 1.6f, w - 3.2f, h - 3.2f, Math.max(4, CORNER_ARC - 2), Math.max(4, CORNER_ARC - 2));
                g.setPaint(new GradientPaint(
                        0, 1.6f, new Color(255, 255, 255, 190),
                        0, h * 0.55f, new Color(186, 230, 253, 24)
                ));
                g.setStroke(new BasicStroke(1.35f));
                g.draw(inner);
            } else {
                // Subtle inner glass highlight.
                RoundRectangle2D.Float inner = new RoundRectangle2D.Float(
                        1.5f, 1.5f, w - 3f, h - 3f, Math.max(4, CORNER_ARC - 2), Math.max(4, CORNER_ARC - 2));
                g.setColor(palette.innerHighlight());
                g.setStroke(new BasicStroke(1.0f));
                g.draw(inner);
            }

            g.setColor(palette.outerBorder());
            g.setStroke(new BasicStroke(1.1f));
            g.draw(outer);
            g.dispose();
        }
    }

    private final class PulseDotIndicator extends JComponent {
        PulseDotIndicator() {
            setPreferredSize(new Dimension(10, 10));
            setMinimumSize(new Dimension(10, 10));
            setMaximumSize(new Dimension(10, 10));
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            Color coreColor = switch (currentState) {
                case ACTIVE -> palette.accent();
                case IDLE -> palette.mutedText();
                case PAUSED, DISABLED -> palette.warningAccent();
            };

            if (currentState == IdleManager.State.ACTIVE) {
                int alpha = (pulsePhase % 4 < 2) ? 70 : 35;
                g.setColor(new Color(coreColor.getRed(), coreColor.getGreen(), coreColor.getBlue(), alpha));
                g.fill(new Ellipse2D.Float(0f, 0f, 10f, 10f));
            }
            g.setColor(coreColor);
            g.fill(new Ellipse2D.Float(2.2f, 2.2f, 5.6f, 5.6f));
            g.dispose();
        }
    }

    private final class GlyphButton extends JPanel {
        enum Glyph {
            PAUSE,
            PLAY,
            SETTINGS,
            HIDE
        }

        private Glyph glyph;
        private boolean hovered;

        GlyphButton(Glyph glyph, String accessibleName, Runnable action) {
            this.glyph = glyph;
            setOpaque(false);
            setPreferredSize(new Dimension(20, 20));
            setMinimumSize(new Dimension(20, 20));
            setMaximumSize(new Dimension(20, 20));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(accessibleName);
            getAccessibleContext().setAccessibleName(accessibleName);

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getButton() == MouseEvent.BUTTON1 && action != null) {
                        action.run();
                    }
                }
            });
        }

        @Override
        public AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJPanel() {
                    @Override
                    public AccessibleRole getAccessibleRole() {
                        return AccessibleRole.PUSH_BUTTON;
                    }
                };
            }
            return accessibleContext;
        }

        void setGlyph(Glyph glyph) {
            if (this.glyph != glyph) {
                this.glyph = glyph;
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            int w = getWidth();
            int h = getHeight();
            if (hovered) {
                g.setColor(palette.buttonHoverBg());
                g.fill(new RoundRectangle2D.Float(1f, 1f, w - 2f, h - 2f, 7f, 7f));
            }

            g.setColor(hovered ? palette.primaryText() : palette.secondaryText());
            g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            switch (glyph) {
                case PAUSE -> {
                    g.draw(new Line2D.Float(7.5f, 5.5f, 7.5f, 14.5f));
                    g.draw(new Line2D.Float(12.5f, 5.5f, 12.5f, 14.5f));
                }
                case PLAY -> {
                    Path2D.Float tri = new Path2D.Float();
                    tri.moveTo(7.2f, 5.4f);
                    tri.lineTo(14.2f, 10.0f);
                    tri.lineTo(7.2f, 14.6f);
                    tri.closePath();
                    g.fill(tri);
                }
                case SETTINGS -> {
                    float cx = w / 2.0f;
                    float cy = h / 2.0f;
                    g.draw(new Ellipse2D.Float(cx - 2.6f, cy - 2.6f, 5.2f, 5.2f));
                    for (int i = 0; i < 6; i++) {
                        double angle = i * (Math.PI / 3.0);
                        float x1 = (float) (cx + Math.cos(angle) * 3.8);
                        float y1 = (float) (cy + Math.sin(angle) * 3.8);
                        float x2 = (float) (cx + Math.cos(angle) * 5.2);
                        float y2 = (float) (cy + Math.sin(angle) * 5.2);
                        g.draw(new Line2D.Float(x1, y1, x2, y2));
                    }
                }
                case HIDE -> {
                    g.draw(new Line2D.Float(6.5f, 6.5f, 13.5f, 13.5f));
                    g.draw(new Line2D.Float(13.5f, 6.5f, 6.5f, 13.5f));
                }
            }
            g.dispose();
        }
    }
}
