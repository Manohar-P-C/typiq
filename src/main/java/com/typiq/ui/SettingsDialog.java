package com.typiq.ui;

import com.typiq.Main;
import com.typiq.config.AppSettings;
import com.typiq.config.LifetimeStats;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Local settings dialog for monitoring, idle timeout, theme, widget position,
 * optional Windows startup, and session reset.
 */
public final class SettingsDialog extends JDialog {
    private final JCheckBox monitoringCheckbox;
    private final JSpinner idleTimeoutSecondsSpinner;
    private final JComboBox<AppSettings.ThemeMode> themeCombo;
    private final JComboBox<AppSettings.WidgetCorner> cornerCombo;
    private final JCheckBox rememberPositionCheckbox;
    private final JCheckBox launchAtStartupCheckbox;
    private final JCheckBox autoCheckUpdatesCheckbox;
    private final JLabel statusBanner;
    private final JLabel lifetimeStatsLabel;

    private AppSettings currentSettings;

    public SettingsDialog(
            AppSettings initialSettings,
            String hookErrorMessage,
            LifetimeStats initialLifetimeStats,
            Consumer<AppSettings> onApplySettings,
            Runnable onSnapToCorner,
            Runnable onResetSession,
            Runnable onResetLifetimeStats,
            Runnable onQuitApp
    ) {
        this(initialSettings, hookErrorMessage, initialLifetimeStats, onApplySettings,
                onSnapToCorner, onResetSession, onResetLifetimeStats, () -> {}, onQuitApp);
    }

    public SettingsDialog(
            AppSettings initialSettings,
            String hookErrorMessage,
            LifetimeStats initialLifetimeStats,
            Consumer<AppSettings> onApplySettings,
            Runnable onSnapToCorner,
            Runnable onResetSession,
            Runnable onResetLifetimeStats,
            Runnable onCheckForUpdates,
            Runnable onQuitApp
    ) {
        super((Frame) null, "Typiq Settings", false);
        this.currentSettings = Objects.requireNonNull(initialSettings, "initialSettings");

        setDefaultCloseOperation(HIDE_ON_CLOSE);
        setResizable(false);
        setIconImage(TrayIconFactory.createWindowIcon());

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBorder(BorderFactory.createEmptyBorder(18, 20, 16, 20));

        statusBanner = new JLabel();
        statusBanner.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusBanner.setOpaque(true);
        statusBanner.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 4, 6, 8);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        monitoringCheckbox = new JCheckBox("Enable global keyboard activity monitoring");
        monitoringCheckbox.setSelected(initialSettings.monitoringEnabled());
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        form.add(monitoringCheckbox, gbc);

        gbc.gridwidth = 1;
        gbc.gridy = 1;
        gbc.gridx = 0;
        form.add(new JLabel("Hide widget after idle (seconds):"), gbc);
        idleTimeoutSecondsSpinner = new JSpinner(new SpinnerNumberModel(
                initialSettings.idleTimeoutMs() / 1000.0,
                AppSettings.MIN_IDLE_TIMEOUT_MS / 1000.0,
                AppSettings.MAX_IDLE_TIMEOUT_MS / 1000.0,
                0.5
        ));
        gbc.gridx = 1;
        form.add(idleTimeoutSecondsSpinner, gbc);

        gbc.gridy = 2;
        gbc.gridx = 0;
        form.add(new JLabel("Widget theme:"), gbc);
        themeCombo = new JComboBox<>(AppSettings.ThemeMode.values());
        themeCombo.setSelectedItem(initialSettings.theme());
        gbc.gridx = 1;
        form.add(themeCombo, gbc);

        gbc.gridy = 3;
        gbc.gridx = 0;
        form.add(new JLabel("Default screen corner:"), gbc);
        cornerCombo = new JComboBox<>(AppSettings.WidgetCorner.values());
        cornerCombo.setSelectedItem(initialSettings.corner());
        gbc.gridx = 1;
        form.add(cornerCombo, gbc);

        rememberPositionCheckbox = new JCheckBox("Remember dragged widget position");
        rememberPositionCheckbox.setSelected(initialSettings.rememberPosition());
        gbc.gridy = 4;
        gbc.gridx = 0;
        gbc.gridwidth = 2;
        form.add(rememberPositionCheckbox, gbc);

        launchAtStartupCheckbox = new JCheckBox("Launch Typiq when Windows starts (off by default)");
        launchAtStartupCheckbox.setSelected(initialSettings.launchAtStartup());
        gbc.gridy = 5;
        form.add(launchAtStartupCheckbox, gbc);

        autoCheckUpdatesCheckbox = new JCheckBox("Automatically check GitHub Releases for updates");
        autoCheckUpdatesCheckbox.setSelected(initialSettings.autoCheckUpdates());
        gbc.gridy = 6;
        form.add(autoCheckUpdatesCheckbox, gbc);

        lifetimeStatsLabel = new JLabel();
        lifetimeStatsLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lifetimeStatsLabel.setForeground(new Color(15, 23, 42));
        gbc.gridy = 7;
        gbc.insets = new Insets(10, 4, 2, 4);
        form.add(lifetimeStatsLabel, gbc);

        JLabel privacyNote = new JLabel(
                "<html><body style='width:390px;color:#475569;'>"
                        + "<b>Typiq v" + escapeHtml(Main.appVersion()) + "</b> &bull; "
                        + "Processes event timing only. No typed characters, words, or clipboard data "
                        + "are stored or transmitted. Windows security blocks tracking inside Administrator windows."
                        + "</body></html>"
        );
        privacyNote.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        gbc.gridy = 8;
        gbc.insets = new Insets(6, 4, 2, 4);
        form.add(privacyNote, gbc);

        // Action bar
        JPanel bottomBar = new JPanel();
        bottomBar.setLayout(new BoxLayout(bottomBar, BoxLayout.Y_AXIS));

        JPanel utilityRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        JButton snapBtn = new JButton("Snap to Corner");
        snapBtn.addActionListener(e -> {
            AppSettings updated = buildSettingsFromControls()
                    .withCorner((AppSettings.WidgetCorner) cornerCombo.getSelectedItem());
            currentSettings = updated;
            onApplySettings.accept(updated);
            onSnapToCorner.run();
        });

        JButton resetSessionBtn = new JButton("Reset Session");
        resetSessionBtn.addActionListener(e -> onResetSession.run());

        JButton resetLifetimeBtn = new JButton("Reset All-Time Avg");
        resetLifetimeBtn.addActionListener(e -> {
            int choice = JOptionPane.showConfirmDialog(
                    this,
                    "Reset your all-time average WPM and cumulative keystroke count back to zero?",
                    "Reset All-Time Average",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.QUESTION_MESSAGE
            );
            if (choice == JOptionPane.YES_OPTION && onResetLifetimeStats != null) {
                onResetLifetimeStats.run();
            }
        });

        JButton quitBtn = new JButton("Quit Typiq");
        quitBtn.addActionListener(e -> onQuitApp.run());

        utilityRow.add(snapBtn);
        utilityRow.add(resetSessionBtn);
        utilityRow.add(resetLifetimeBtn);
        utilityRow.add(quitBtn);

        JPanel primaryBar = new JPanel(new BorderLayout());
        JPanel updatePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        JButton checkUpdatesBtn = new JButton("Check for Updates...");
        checkUpdatesBtn.addActionListener(e -> {
            if (onCheckForUpdates != null) {
                onCheckForUpdates.run();
            }
        });
        updatePanel.add(checkUpdatesBtn);

        JPanel primaryRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancelBtn = new JButton("Close");
        cancelBtn.addActionListener(e -> setVisible(false));

        JButton saveBtn = new JButton("Apply");
        saveBtn.setFont(new Font("Segoe UI", Font.BOLD, 12));
        saveBtn.addActionListener(e -> {
            AppSettings updated = buildSettingsFromControls();
            currentSettings = updated;
            onApplySettings.accept(updated);
            setVisible(false);
        });
        getRootPane().setDefaultButton(saveBtn);

        primaryRow.add(cancelBtn);
        primaryRow.add(saveBtn);
        primaryBar.add(updatePanel, BorderLayout.WEST);
        primaryBar.add(primaryRow, BorderLayout.EAST);

        bottomBar.add(utilityRow);
        bottomBar.add(Box.createVerticalStrut(8));
        bottomBar.add(primaryBar);

        root.add(statusBanner, BorderLayout.NORTH);
        root.add(form, BorderLayout.CENTER);
        root.add(bottomBar, BorderLayout.SOUTH);

        setContentPane(root);
        refreshFromSettings(initialSettings, hookErrorMessage, initialLifetimeStats);
        setMinimumSize(new Dimension(520, 460));
        pack();
        setLocationRelativeTo(null);
    }

    public void refreshFromSettings(AppSettings settings, String hookErrorMessage) {
        refreshFromSettings(settings, hookErrorMessage, null);
    }

    public void refreshFromSettings(AppSettings settings, String hookErrorMessage, LifetimeStats lifetimeStats) {
        this.currentSettings = settings;
        monitoringCheckbox.setSelected(settings.monitoringEnabled());
        idleTimeoutSecondsSpinner.setValue(settings.idleTimeoutMs() / 1000.0);
        themeCombo.setSelectedItem(settings.theme());
        cornerCombo.setSelectedItem(settings.corner());
        rememberPositionCheckbox.setSelected(settings.rememberPosition());
        launchAtStartupCheckbox.setSelected(settings.launchAtStartup());
        autoCheckUpdatesCheckbox.setSelected(settings.autoCheckUpdates());
        if (lifetimeStats != null) {
            lifetimeStatsLabel.setText(formatLifetimeSummary(lifetimeStats));
        }

        if (hookErrorMessage != null && !hookErrorMessage.isBlank()) {
            statusBanner.setText("<html><body style='width:390px;'><b>Monitoring unavailable:</b> "
                    + escapeHtml(hookErrorMessage) + "</body></html>");
            statusBanner.setBackground(new Color(254, 242, 242));
            statusBanner.setForeground(new Color(153, 27, 27));
            statusBanner.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(252, 165, 165)),
                    BorderFactory.createEmptyBorder(8, 10, 8, 10)
            ));
        } else if (settings.monitoringEnabled()) {
            statusBanner.setText("Monitoring is active. Type in any app to see the floating WPM widget.");
            statusBanner.setBackground(new Color(240, 253, 250));
            statusBanner.setForeground(new Color(17, 94, 89));
            statusBanner.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(153, 246, 228)),
                    BorderFactory.createEmptyBorder(8, 10, 8, 10)
            ));
        } else {
            statusBanner.setText("Monitoring is paused/disabled. No keyboard activity is being observed.");
            statusBanner.setBackground(new Color(255, 251, 235));
            statusBanner.setForeground(new Color(146, 64, 14));
            statusBanner.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(253, 230, 138)),
                    BorderFactory.createEmptyBorder(8, 10, 8, 10)
            ));
        }
        pack();
    }

    public void showStartupWarning(String message) {
        JOptionPane.showMessageDialog(this, message, "Windows Startup Setting", JOptionPane.WARNING_MESSAGE);
    }

    private AppSettings buildSettingsFromControls() {
        double timeoutSeconds = ((Number) idleTimeoutSecondsSpinner.getValue()).doubleValue();
        int timeoutMs = AppSettings.clampIdleTimeout((int) Math.round(timeoutSeconds * 1000.0));
        boolean monitoring = monitoringCheckbox.isSelected();
        boolean consentDecided = currentSettings.consentDecided() || monitoring;
        AppSettings.ThemeMode theme = (AppSettings.ThemeMode) themeCombo.getSelectedItem();
        AppSettings.WidgetCorner corner = (AppSettings.WidgetCorner) cornerCombo.getSelectedItem();
        boolean rememberPos = rememberPositionCheckbox.isSelected();
        boolean launchStartup = launchAtStartupCheckbox.isSelected();
        boolean autoCheckUpdates = autoCheckUpdatesCheckbox.isSelected();

        int x = rememberPos ? currentSettings.widgetX() : AppSettings.UNSET_COORD;
        int y = rememberPos ? currentSettings.widgetY() : AppSettings.UNSET_COORD;
        if (corner != currentSettings.corner()) {
            x = AppSettings.UNSET_COORD;
            y = AppSettings.UNSET_COORD;
        }
        return new AppSettings(
                consentDecided,
                monitoring,
                timeoutMs,
                theme,
                corner,
                rememberPos,
                x,
                y,
                launchStartup,
                autoCheckUpdates
        );
    }

    private static String formatLifetimeSummary(LifetimeStats stats) {
        String avgText = stats.hasAverageWpm() ? (stats.averageWpm() + " WPM") : "-- WPM";
        long totalSec = stats.totalActiveTypingMs() / 1000L;
        long hours = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        String duration = hours > 0
                ? String.format("%dh %02dm %02ds", hours, mins, secs)
                : String.format("%dm %02ds", mins, secs);
        return String.format("All-time average: %s  (%d keys \u2022 %s active)",
                avgText, stats.totalPrintableKeystrokes(), duration);
    }

    private static String escapeHtml(String raw) {
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
