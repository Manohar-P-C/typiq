package com.typiq.ui;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;

/**
 * First-run privacy disclosure and explicit user consent dialog.
 * Global keyboard monitoring remains inactive unless the user clicks Enable Monitoring.
 */
public final class ConsentDialog extends JDialog {
    private boolean monitoringEnabledChoice;

    private ConsentDialog() {
        super((Frame) null, "Welcome to Typiq", true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);
        setIconImage(TrayIconFactory.createWindowIcon());

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBorder(BorderFactory.createEmptyBorder(20, 22, 18, 22));
        root.setBackground(Color.WHITE);

        JLabel title = new JLabel("Live Typing Speed Without Recording Text");
        title.setFont(new Font("Segoe UI", Font.BOLD, 17));
        title.setForeground(new Color(15, 23, 42));

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

        JTextArea explanation = createBodyText(
                "Typiq displays a small floating WPM widget while you type in other Windows applications.\n\n"
                        + "To know when you are typing and estimate your speed, Typiq needs permission to listen for "
                        + "global keyboard activity across Windows."
        );

        JPanel privacyCard = new JPanel(new BorderLayout(0, 6));
        privacyCard.setBackground(new Color(240, 253, 250));
        privacyCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(153, 246, 228)),
                BorderFactory.createEmptyBorder(12, 14, 12, 14)
        ));

        JLabel privacyHeading = new JLabel("Privacy & Limitations");
        privacyHeading.setFont(new Font("Segoe UI", Font.BOLD, 13));
        privacyHeading.setForeground(new Color(13, 148, 136));

        JTextArea bullets = createBodyText(
                "\u2022 Only event timing and coarse keystroke categories are processed in memory.\n"
                        + "\u2022 Typed characters, passwords, and text strings are never logged, saved, or sent anywhere.\n"
                        + "\u2022 Live accuracy is not shown because Typiq never inspects what you type.\n"
                        + "\u2022 Windows security (UIPI) blocks standard apps from reading activity in Administrator windows.\n"
                        + "\u2022 You can pause or disable monitoring anytime from the widget or system tray."
        );
        bullets.setBackground(new Color(240, 253, 250));

        privacyCard.add(privacyHeading, BorderLayout.NORTH);
        privacyCard.add(bullets, BorderLayout.CENTER);

        body.add(explanation);
        body.add(Box.createVerticalStrut(12));
        body.add(privacyCard);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);

        JButton keepDisabledBtn = new JButton("Keep Disabled");
        keepDisabledBtn.setFocusable(true);
        keepDisabledBtn.addActionListener(e -> {
            monitoringEnabledChoice = false;
            dispose();
        });

        JButton enableBtn = new JButton("Enable Monitoring");
        enableBtn.setFont(new Font("Segoe UI", Font.BOLD, 12));
        enableBtn.addActionListener(e -> {
            monitoringEnabledChoice = true;
            dispose();
        });
        getRootPane().setDefaultButton(enableBtn);

        actions.add(keepDisabledBtn);
        actions.add(enableBtn);

        root.add(title, BorderLayout.NORTH);
        root.add(body, BorderLayout.CENTER);
        root.add(actions, BorderLayout.SOUTH);

        setContentPane(root);
        pack();
        setMinimumSize(new Dimension(500, getHeight()));
        setLocationRelativeTo(null);
    }

    public static boolean promptForMonitoringConsent() {
        ConsentDialog dialog = new ConsentDialog();
        dialog.setVisible(true);
        return dialog.monitoringEnabledChoice;
    }

    private static JTextArea createBodyText(String text) {
        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        area.setFocusable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setSize(new Dimension(430, Short.MAX_VALUE));
        area.setBackground(Color.WHITE);
        area.setForeground(new Color(51, 65, 85));
        area.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        area.setBorder(null);
        return area;
    }
}
