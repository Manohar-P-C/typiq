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
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JWindow;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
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
import java.awt.Shape;
import java.awt.Toolkit;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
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
    private final StatusTagPanel statusGroup;
    private final PulseDotIndicator statusDot;
    private final JLabel statusLabel;
    private final JPanel wpmGroup;
    private final JLabel wpmValueLabel;
    private final JLabel wpmUnitLabel;
    private final JPanel metaColumn;
    private final JLabel avgWpmLabel;
    private final JLabel sessionMetaLabel;
    private final JLabel brandLabel;
    private final GlyphButton pauseResumeButton;
    private final GlyphButton settingsButton;
    private final GlyphButton hideButton;
    private final Icon caseFileKeyboardIcon = new KeyboardGlyphIcon();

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

        statusGroup = new StatusTagPanel();
        statusDot = new PulseDotIndicator();
        statusLabel = new JLabel("Ready");
        statusLabel.setFont(new Font("Segoe UI", Font.BOLD, 11));
        statusGroup.add(statusDot);
        statusGroup.add(statusLabel);

        JPanel controlGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 3, 0));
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

        wpmGroup = new JPanel();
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

        metaColumn = new JPanel();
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
        sessionMetaLabel.setIconTextGap(5);
        sessionMetaLabel.setAlignmentX(RIGHT_ALIGNMENT);

        metaColumn.add(brandLabel);
        metaColumn.add(Box.createVerticalStrut(1));
        metaColumn.add(avgWpmLabel);
        metaColumn.add(Box.createVerticalStrut(1));
        metaColumn.add(sessionMetaLabel);
        metaColumn.add(Box.createVerticalStrut(4));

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
        boolean isCaseFile = palette.caseFile();
        String fontFamily = isCaseFile ? Font.SERIF : "Segoe UI";

        cardPanel.setBorder(isCaseFile
                ? BorderFactory.createEmptyBorder(11, 14, 10, 16)
                : BorderFactory.createEmptyBorder(10, 14, 10, 12));
        statusGroup.setBorder(isCaseFile
                ? BorderFactory.createEmptyBorder(1, 5, 1, 7)
                : BorderFactory.createEmptyBorder(0, 0, 0, 0));

        statusLabel.setFont(new Font(fontFamily, Font.BOLD, 11));
        wpmValueLabel.setFont(new Font(fontFamily, Font.BOLD, isCaseFile ? 30 : 32));
        wpmUnitLabel.setFont(new Font(fontFamily, Font.BOLD, 11));
        brandLabel.setFont(new Font(fontFamily, Font.BOLD, 10));
        avgWpmLabel.setFont(new Font(fontFamily, Font.BOLD, 11));
        sessionMetaLabel.setFont(new Font(fontFamily, Font.PLAIN, isCaseFile ? 10 : 11));
        sessionMetaLabel.setIconTextGap(isCaseFile ? 4 : 5);
        sessionMetaLabel.setBorder(isCaseFile
                ? BorderFactory.createEmptyBorder(0, 0, 0, 2)
                : BorderFactory.createEmptyBorder());
        sessionMetaLabel.setIcon(isCaseFile ? caseFileKeyboardIcon : null);

        applyStatusForeground();
        wpmValueLabel.setForeground(palette.primaryText());
        wpmUnitLabel.setForeground(palette.secondaryText());
        avgWpmLabel.setForeground(isCaseFile ? palette.primaryText() : palette.accent());
        sessionMetaLabel.setForeground(palette.secondaryText());
        brandLabel.setForeground(palette.mutedText());

        cardPanel.revalidate();
        statusGroup.repaint();
        pauseResumeButton.repaint();
        settingsButton.repaint();
        hideButton.repaint();
        cardPanel.repaint();
    }

    private void applyStatusForeground() {
        if (palette.caseFile()) {
            statusLabel.setForeground(new Color(28, 22, 16));
            return;
        }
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

    private final class StatusTagPanel extends JPanel {
        StatusTagPanel() {
            super(new FlowLayout(FlowLayout.LEFT, 6, 0));
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            if (!palette.caseFile()) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();

            // Aged parchment slip behind top-left status label.
            Path2D.Float slip = buildTornParchmentTag(1.5f, 1.0f, w - 3f, h - 2.5f);
            g.setColor(new Color(0, 0, 0, 95));
            g.translate(0.8f, 1.2f);
            g.fill(slip);
            g.translate(-0.8f, -1.2f);

            g.setPaint(new GradientPaint(0, 0, new Color(236, 217, 173), 0, h, new Color(209, 184, 132)));
            g.fill(slip);
            g.setColor(new Color(128, 102, 62, 185));
            g.setStroke(new BasicStroke(0.9f));
            g.draw(slip);
            g.dispose();
        }

        private static Path2D.Float buildTornParchmentTag(float x, float y, float w, float h) {
            Path2D.Float p = new Path2D.Float();
            p.moveTo(x + 2f, y);
            p.lineTo(x + w - 2.5f, y + 0.6f);
            p.lineTo(x + w, y + h * 0.30f);
            p.lineTo(x + w - 1.6f, y + h * 0.56f);
            p.lineTo(x + w - 0.3f, y + h - 0.8f);
            p.lineTo(x + 1.5f, y + h);
            p.lineTo(x, y + h * 0.65f);
            p.lineTo(x + 1.1f, y + h * 0.32f);
            p.closePath();
            return p;
        }
    }

    private final class KeyboardGlyphIcon implements Icon {
        @Override
        public int getIconWidth() {
            return 13;
        }

        @Override
        public int getIconHeight() {
            return 9;
        }

        @Override
        public void paintIcon(Component c, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(palette.secondaryText());
            g.setStroke(new BasicStroke(1.0f));
            g.draw(new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, 12f, 8f, 2f, 2f));
            // Compact keycap dots + spacebar
            g.fillRect(x + 2, y + 2, 2, 1);
            g.fillRect(x + 5, y + 2, 2, 1);
            g.fillRect(x + 8, y + 2, 3, 1);
            g.fillRect(x + 2, y + 4, 2, 1);
            g.fillRect(x + 5, y + 4, 2, 1);
            g.fillRect(x + 8, y + 4, 3, 1);
            g.fillRect(x + 3, y + 6, 7, 1);
            g.dispose();
        }
    }

    private final class GlassCardPanel extends JPanel {
        private static final float[] GRAIN_X = {
                0.08f, 0.14f, 0.21f, 0.29f, 0.36f, 0.44f, 0.53f, 0.61f, 0.72f, 0.83f, 0.91f,
                0.11f, 0.19f, 0.27f, 0.38f, 0.49f, 0.58f, 0.67f, 0.76f, 0.86f, 0.94f, 0.16f,
                0.24f, 0.33f, 0.42f, 0.55f, 0.64f, 0.74f, 0.81f, 0.89f, 0.06f, 0.47f, 0.69f
        };
        private static final float[] GRAIN_Y = {
                0.18f, 0.42f, 0.67f, 0.25f, 0.81f, 0.34f, 0.56f, 0.19f, 0.73f, 0.31f, 0.62f,
                0.78f, 0.31f, 0.51f, 0.69f, 0.22f, 0.84f, 0.45f, 0.28f, 0.65f, 0.49f, 0.58f,
                0.86f, 0.37f, 0.16f, 0.72f, 0.39f, 0.88f, 0.52f, 0.21f, 0.53f, 0.46f, 0.61f
        };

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

            if (palette.caseFile()) {
                paintCaseFile(g, w, h);
                g.dispose();
                return;
            }

            RoundRectangle2D.Float outer = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, CORNER_ARC, CORNER_ARC);
            g.setPaint(new GradientPaint(0, 0, palette.surfaceTop(), 0, h, palette.surfaceBottom()));
            g.fill(outer);

            if (palette.liquidGlass()) {
                Shape oldClip = g.getClip();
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

        private void paintCaseFile(Graphics2D g, int w, int h) {
            RoundRectangle2D.Float parchmentFrame = new RoundRectangle2D.Float(
                    1.0f, 3.0f, w - 2.0f, h - 4.0f, 18f, 18f);

            // Outer aged-parchment backing frame.
            g.setPaint(new GradientPaint(0, 2, new Color(233, 214, 170), w, h, new Color(193, 165, 114)));
            g.fill(parchmentFrame);

            // Subtle torn-paper dark inner board cutout.
            Path2D.Float tornInner = buildTornInnerCutout(w, h);
            Shape oldClip = g.getClip();
            g.clip(tornInner);

            g.setPaint(new GradientPaint(0, 6, palette.surfaceTop(), 0, h, palette.surfaceBottom()));
            g.fillRect(0, 0, w, h);

            // Light charcoal paper texture speckles (static array for minimal paint cost).
            for (int i = 0; i < GRAIN_X.length; i++) {
                float gx = GRAIN_X[i] * w;
                float gy = GRAIN_Y[i] * h;
                g.setColor((i % 2 == 0) ? new Color(240, 224, 186, 16) : new Color(0, 0, 0, 48));
                g.fillRect(Math.round(gx), Math.round(gy), 2, 1);
            }

            // Subtle fingerprint watermark on right side behind metadata.
            float fpCenterX = w - 28f;
            float fpCenterY = h * 0.62f;
            g.setStroke(new BasicStroke(0.85f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int ring = 1; ring <= 9; ring++) {
                float rx = ring * 3.1f;
                float ry = ring * 4.3f;
                g.setColor(new Color(235, 218, 182, ring % 2 == 0 ? 22 : 14));
                g.draw(new Arc2D.Float(
                        fpCenterX - rx, fpCenterY - ry, rx * 2f, ry * 2f,
                        (ring * 19) % 45, 290f - (ring * 8f), Arc2D.OPEN
                ));
            }

            // Vertical divider between WPM readout and right-side metadata.
            int dividerX = resolveDividerX(w);
            g.setColor(new Color(228, 209, 168, 120));
            g.setStroke(new BasicStroke(0.95f));
            g.draw(new Line2D.Float(dividerX, 38f, dividerX, h - 13f));

            // Hand-drawn red evidence underline accents under live WPM and Avg WPM.
            g.setPaint(new GradientPaint(18, 0, new Color(185, 28, 28, 230), dividerX - 10, 0, new Color(220, 38, 38, 175)));
            g.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D.Float wpmUnderline = new Path2D.Float();
            wpmUnderline.moveTo(18f, h - 12.5f);
            wpmUnderline.quadTo((18f + dividerX - 11f) * 0.5f, h - 14.5f, dividerX - 12f, h - 13.0f);
            g.draw(wpmUnderline);

            Point avgOrigin = javax.swing.SwingUtilities.convertPoint(avgWpmLabel, 0, avgWpmLabel.getHeight(), this);
            int avgY = avgOrigin.y + 1;
            int avgLeft = Math.max(dividerX + 9, avgOrigin.x);
            int avgRight = avgOrigin.x + avgWpmLabel.getWidth();
            if (avgY > 40 && avgY < h - 10 && avgRight > avgLeft) {
                g.setPaint(new GradientPaint(avgLeft, 0, new Color(185, 28, 28, 235), avgRight, 0, new Color(220, 38, 38, 175)));
                g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Float(avgLeft, avgY, avgRight, avgY - 0.8f));
            }

            g.setClip(oldClip);

            // Crisp warm deckled edge highlight along the torn paper border.
            g.setColor(new Color(246, 232, 198, 200));
            g.setStroke(new BasicStroke(0.95f));
            g.draw(tornInner);

            // Subtle corner & top red investigation strings.
            paintRedStrings(g, w, h);

            // Outer parchment frame rim.
            g.setColor(new Color(128, 102, 62, 210));
            g.setStroke(new BasicStroke(1.1f));
            g.draw(parchmentFrame);

            // Red pushpin centered on the top rim.
            paintPushpin(g, w / 2.0f, 5.0f);
        }

        private int resolveDividerX(int w) {
            int wpmRight = wpmGroup.getX() + wpmGroup.getWidth();
            int metaLeft = metaColumn.getX();
            if (wpmRight > 20 && metaLeft > wpmRight + 4) {
                return (wpmRight + metaLeft) / 2;
            }
            return Math.round(w * 0.48f);
        }

        private static Path2D.Float buildTornInnerCutout(int w, int h) {
            float left = 5.5f;
            float top = 8.0f;
            float right = w - 5.5f;
            float bottom = h - 5.5f;
            Path2D.Float p = new Path2D.Float();
            p.moveTo(left + 8f, top);
            int topSteps = 14;
            for (int i = 1; i <= topSteps; i++) {
                float t = i / (float) topSteps;
                float x = (left + 8f) + t * ((right - 8f) - (left + 8f));
                float jitter = ((i % 3 == 0) ? 1.1f : ((i % 2 == 0) ? -0.9f : 0.4f));
                p.lineTo(x, top + jitter);
            }
            p.lineTo(right, top + 7f);
            p.lineTo(right - 0.9f, h * 0.45f);
            p.lineTo(right + 0.5f, bottom - 7f);
            p.lineTo(right - 8f, bottom);
            for (int i = topSteps - 1; i >= 1; i--) {
                float t = i / (float) topSteps;
                float x = (left + 8f) + t * ((right - 8f) - (left + 8f));
                float jitter = ((i % 3 == 1) ? -1.1f : ((i % 2 == 0) ? 0.8f : -0.3f));
                p.lineTo(x, bottom + jitter);
            }
            p.lineTo(left + 8f, bottom);
            p.lineTo(left, bottom - 7f);
            p.lineTo(left + 0.8f, h * 0.50f);
            p.lineTo(left - 0.5f, top + 7f);
            p.closePath();
            return p;
        }

        private void paintRedStrings(Graphics2D g, int w, int h) {
            float pinX = w / 2.0f;
            float pinY = 5.0f;
            int statusRight = Math.max(76, statusGroup.getX() + statusGroup.getWidth() - 2);

            g.setStroke(new BasicStroke(1.25f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(0, 0, 0, 95));
            g.draw(new Line2D.Float(statusRight, 17.5f, pinX, pinY + 1.0f));
            g.draw(new Line2D.Float(pinX, pinY + 1.0f, w - 12f, 8.5f));

            g.setColor(new Color(185, 28, 28, 235));
            g.setStroke(new BasicStroke(1.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Float(statusRight, 16.5f, pinX, pinY));
            g.draw(new Line2D.Float(pinX, pinY, w - 12f, 7.5f));

            // Corner forensic string wraps & knots kept tightly on the parchment border.
            g.setStroke(new BasicStroke(1.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            // Top-left corner wrap
            g.draw(new Line2D.Float(3.5f, 18f, 12f, 5f));
            g.draw(new Line2D.Float(3.5f, 25f, 7.5f, 8f));
            // Bottom-left corner wrap & knot
            g.draw(new Line2D.Float(3.5f, h - 11f, 11f, h - 3.5f));
            g.draw(new Line2D.Float(6f, h - 3.5f, 12.5f, h - 8.5f));
            g.fill(new Ellipse2D.Float(6.8f, h - 8.5f, 2.8f, 2.8f));
            // Bottom-right corner wrap & knot (strictly on the outer parchment corner)
            g.draw(new Line2D.Float(w - 11f, h - 3.5f, w - 3.5f, h - 11f));
            g.draw(new Line2D.Float(w - 13f, h - 6f, w - 4f, h - 13f));
            g.fill(new Ellipse2D.Float(w - 9.0f, h - 8.5f, 2.8f, 2.8f));
            // Top-right corner thread
            g.draw(new Line2D.Float(w - 12f, 5.5f, w - 4.5f, 23f));
        }

        private static void paintPushpin(Graphics2D g, float cx, float cy) {
            g.setColor(new Color(0, 0, 0, 120));
            g.fill(new Ellipse2D.Float(cx - 4.0f, cy + 0.8f, 8.2f, 8.2f));

            g.setColor(new Color(145, 22, 22));
            g.fill(new Ellipse2D.Float(cx - 4.2f, cy - 3.6f, 8.4f, 8.4f));

            g.setPaint(new GradientPaint(cx - 3f, cy - 3.5f, new Color(239, 68, 68), cx + 3f, cy + 3f, new Color(153, 27, 27)));
            g.fill(new Ellipse2D.Float(cx - 3.6f, cy - 4.4f, 7.2f, 7.2f));

            g.setColor(new Color(255, 255, 255, 195));
            g.fill(new Ellipse2D.Float(cx - 1.7f, cy - 3.2f, 2.2f, 2.2f));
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
                case IDLE -> palette.caseFile() ? new Color(22, 163, 74) : palette.mutedText();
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
            if (palette.caseFile()) {
                RoundRectangle2D.Float tile = new RoundRectangle2D.Float(0.8f, 0.8f, w - 1.6f, h - 1.6f, 6f, 6f);
                g.setPaint(hovered
                        ? new GradientPaint(0, 0, new Color(247, 234, 201), 0, h, new Color(224, 200, 148))
                        : new GradientPaint(0, 0, new Color(235, 217, 173), 0, h, new Color(209, 183, 130)));
                g.fill(tile);
                g.setColor(new Color(120, 95, 56, 190));
                g.setStroke(new BasicStroke(0.95f));
                g.draw(tile);
                g.setColor(new Color(28, 22, 16));
            } else {
                if (hovered) {
                    g.setColor(palette.buttonHoverBg());
                    g.fill(new RoundRectangle2D.Float(1f, 1f, w - 2f, h - 2f, 7f, 7f));
                }

                g.setColor(hovered ? palette.primaryText() : palette.secondaryText());
            }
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
