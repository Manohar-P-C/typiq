package com.typiq.ui;

import com.typiq.config.AppSettings;

import java.awt.Color;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Defines high-contrast glassmorphism, Liquid Glass, and Case File color tokens,
 * plus Windows system theme detection.
 */
public record ThemePalette(
        boolean dark,
        boolean liquidGlass,
        boolean caseFile,
        Color surfaceTop,
        Color surfaceBottom,
        Color outerBorder,
        Color innerHighlight,
        Color primaryText,
        Color secondaryText,
        Color mutedText,
        Color accent,
        Color accentSoftBg,
        Color warningAccent,
        Color warningSoftBg,
        Color buttonHoverBg,
        Color pillIdleBg
) {
    public ThemePalette(
            boolean dark,
            boolean liquidGlass,
            Color surfaceTop,
            Color surfaceBottom,
            Color outerBorder,
            Color innerHighlight,
            Color primaryText,
            Color secondaryText,
            Color mutedText,
            Color accent,
            Color accentSoftBg,
            Color warningAccent,
            Color warningSoftBg,
            Color buttonHoverBg,
            Color pillIdleBg
    ) {
        this(dark, liquidGlass, false, surfaceTop, surfaceBottom, outerBorder, innerHighlight,
                primaryText, secondaryText, mutedText, accent, accentSoftBg, warningAccent,
                warningSoftBg, buttonHoverBg, pillIdleBg);
    }

    private static final ThemePalette DARK = new ThemePalette(
            true,
            false,
            new Color(26, 30, 38, 224),
            new Color(17, 20, 27, 234),
            new Color(255, 255, 255, 48),
            new Color(255, 255, 255, 34),
            new Color(248, 250, 252),
            new Color(176, 187, 204),
            new Color(132, 144, 164),
            new Color(45, 212, 191),
            new Color(45, 212, 191, 34),
            new Color(251, 191, 36),
            new Color(251, 191, 36, 34),
            new Color(255, 255, 255, 28),
            new Color(255, 255, 255, 20)
    );

    private static final ThemePalette LIGHT = new ThemePalette(
            false,
            false,
            new Color(252, 253, 255, 232),
            new Color(238, 242, 249, 238),
            new Color(15, 23, 42, 36),
            new Color(255, 255, 255, 215),
            new Color(15, 23, 42),
            new Color(65, 79, 98),
            new Color(100, 116, 139),
            new Color(15, 118, 110),
            new Color(15, 118, 110, 26),
            new Color(180, 83, 9),
            new Color(245, 158, 11, 28),
            new Color(15, 23, 42, 18),
            new Color(15, 23, 42, 14)
    );

    private static final ThemePalette LIQUID_GLASS = new ThemePalette(
            true,
            true,
            new Color(22, 34, 52, 174),
            new Color(14, 24, 38, 162),
            new Color(196, 236, 255, 148),
            new Color(255, 255, 255, 128),
            new Color(255, 255, 255),
            new Color(218, 236, 252),
            new Color(178, 210, 236),
            new Color(94, 234, 212),
            new Color(94, 234, 212, 42),
            new Color(253, 224, 71),
            new Color(253, 224, 71, 42),
            new Color(255, 255, 255, 48),
            new Color(255, 255, 255, 28)
    );

    private static final ThemePalette CASE_FILE = new ThemePalette(
            true,
            false,
            true,
            new Color(28, 26, 23, 246),
            new Color(15, 14, 12, 250),
            new Color(198, 173, 124, 235),
            new Color(235, 215, 170, 160),
            new Color(243, 231, 204),
            new Color(222, 206, 171),
            new Color(194, 177, 142),
            new Color(34, 197, 94),
            new Color(22, 163, 74, 38),
            new Color(217, 119, 6),
            new Color(217, 119, 6, 40),
            new Color(245, 231, 198, 230),
            new Color(231, 211, 165, 240)
    );

    public static ThemePalette resolve(AppSettings.ThemeMode mode) {
        if (mode == AppSettings.ThemeMode.LIGHT) {
            return LIGHT;
        }
        if (mode == AppSettings.ThemeMode.DARK) {
            return DARK;
        }
        if (mode == AppSettings.ThemeMode.LIQUID_GLASS) {
            return LIQUID_GLASS;
        }
        if (mode == AppSettings.ThemeMode.CASE_FILE) {
            return CASE_FILE;
        }
        return isWindowsLightTheme() ? LIGHT : DARK;
    }

    static boolean isWindowsLightTheme() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("win")) {
            return false;
        }
        try {
            Process process = new ProcessBuilder(
                    "reg.exe", "query",
                    "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                    "/v", "AppsUseLightTheme"
            ).redirectErrorStream(true).start();
            if (!process.waitFor(2, TimeUnit.SECONDS) || process.exitValue() != 0) {
                return false;
            }
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.contains("AppsUseLightTheme")) {
                        return line.trim().endsWith("0x1");
                    }
                }
            }
        } catch (Exception ignored) {
            // Default cleanly to dark glass palette.
        }
        return false;
    }
}
