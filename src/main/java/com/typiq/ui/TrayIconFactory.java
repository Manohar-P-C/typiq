package com.typiq.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BaseMultiResolutionImage;
import java.awt.image.BufferedImage;

/**
 * Generates crisp vector-rendered multi-resolution icons for the system tray,
 * dialogs, and Windows package assets.
 */
public final class TrayIconFactory {
    public enum IconState {
        ACTIVE,
        PAUSED,
        ERROR
    }

    private TrayIconFactory() {
    }

    public static Image createTrayImage(IconState state) {
        return new BaseMultiResolutionImage(
                renderIcon(16, state),
                renderIcon(24, state),
                renderIcon(32, state),
                renderIcon(48, state)
        );
    }

    public static Image createWindowIcon() {
        return new BaseMultiResolutionImage(
                renderIcon(16, IconState.ACTIVE),
                renderIcon(32, IconState.ACTIVE),
                renderIcon(48, IconState.ACTIVE),
                renderIcon(64, IconState.ACTIVE),
                renderIcon(128, IconState.ACTIVE)
        );
    }

    public static BufferedImage renderIcon(int size, IconState state) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        float pad = Math.max(1.0f, size * 0.06f);
        float box = size - (pad * 2.0f);
        float arc = size * 0.26f;

        Color topColor = switch (state) {
            case ACTIVE -> new Color(24, 34, 46);
            case PAUSED -> new Color(46, 42, 30);
            case ERROR -> new Color(56, 26, 30);
        };
        Color bottomColor = switch (state) {
            case ACTIVE -> new Color(14, 21, 30);
            case PAUSED -> new Color(28, 26, 20);
            case ERROR -> new Color(34, 16, 19);
        };
        Color accent = switch (state) {
            case ACTIVE -> new Color(45, 212, 191);
            case PAUSED -> new Color(251, 191, 36);
            case ERROR -> new Color(248, 113, 113);
        };

        RoundRectangle2D.Float bg = new RoundRectangle2D.Float(pad, pad, box, box, arc, arc);
        g.setPaint(new GradientPaint(0, pad, topColor, 0, pad + box, bottomColor));
        g.fill(bg);

        g.setColor(new Color(255, 255, 255, 48));
        g.setStroke(new BasicStroke(Math.max(1.0f, size / 20.0f)));
        g.draw(bg);

        // Minimalist "T" keycap glyph + live indicator bar.
        g.setColor(new Color(248, 250, 252));
        float barTop = pad + box * 0.24f;
        float barLeft = pad + box * 0.24f;
        float barWidth = box * 0.52f;
        float strokeH = Math.max(1.8f, box * 0.13f);
        g.fill(new RoundRectangle2D.Float(barLeft, barTop, barWidth, strokeH, strokeH, strokeH));

        float stemWidth = Math.max(1.8f, box * 0.14f);
        float stemX = pad + (box - stemWidth) / 2.0f;
        float stemHeight = box * 0.40f;
        g.fill(new RoundRectangle2D.Float(stemX, barTop + strokeH * 0.45f, stemWidth, stemHeight, stemWidth * 0.6f, stemWidth * 0.6f));

        // Accent dot / pulse bar at bottom right.
        float dotSize = Math.max(3.0f, box * 0.24f);
        g.setColor(accent);
        g.fill(new java.awt.geom.Ellipse2D.Float(
                pad + box - dotSize - box * 0.12f,
                pad + box - dotSize - box * 0.12f,
                dotSize,
                dotSize
        ));

        g.dispose();
        return image;
    }
}
