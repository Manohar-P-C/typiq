package com.typiq.update;

import com.typiq.ui.TrayIconFactory;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Coordinates automatic and user-initiated GitHub Release update checks,
 * SHA-256 verified MSI downloads, and seamless restart/upgrade prompts.
 */
public final class UpdateCoordinator {
    private static final int STARTUP_CHECK_DELAY_MS = 8_000;

    private final SemanticVersion currentVersion;
    private final String currentVersionText;
    private final GitHubReleaseClient releaseClient;
    private final WindowsUpdateInstaller installer;
    private final Supplier<Window> ownerSupplier;
    private final Runnable onRequestAppQuit;

    private final AtomicBoolean operationInFlight = new AtomicBoolean(false);
    private final AtomicBoolean promptOpen = new AtomicBoolean(false);
    private volatile String promptedTagInSession;
    private volatile Thread activeWorkerThread;
    private Timer startupTimer;

    public UpdateCoordinator(
            String currentVersionText,
            Supplier<Window> ownerSupplier,
            Runnable onRequestAppQuit
    ) {
        this(
                currentVersionText,
                new GitHubReleaseClient(currentVersionText),
                new WindowsUpdateInstaller(),
                ownerSupplier,
                onRequestAppQuit
        );
    }

    UpdateCoordinator(
            String currentVersionText,
            GitHubReleaseClient releaseClient,
            WindowsUpdateInstaller installer,
            Supplier<Window> ownerSupplier,
            Runnable onRequestAppQuit
    ) {
        this.currentVersionText = (currentVersionText == null || currentVersionText.isBlank())
                ? "0.0.0" : currentVersionText.trim();
        this.currentVersion = SemanticVersion.parse(this.currentVersionText)
                .orElse(new SemanticVersion(0, 0, 0, ""));
        this.releaseClient = Objects.requireNonNull(releaseClient, "releaseClient");
        this.installer = Objects.requireNonNull(installer, "installer");
        this.ownerSupplier = ownerSupplier == null ? () -> null : ownerSupplier;
        this.onRequestAppQuit = Objects.requireNonNull(onRequestAppQuit, "onRequestAppQuit");
    }

    public void scheduleStartupCheckIfEnabled(boolean consentDecided, boolean autoCheckUpdates) {
        if (!consentDecided || !autoCheckUpdates) {
            return;
        }
        if (startupTimer != null) {
            startupTimer.stop();
        }
        startupTimer = new Timer(STARTUP_CHECK_DELAY_MS, e -> runCheckAsync(true));
        startupTimer.setRepeats(false);
        startupTimer.start();
    }

    public void checkForUpdatesManually() {
        runCheckAsync(false);
    }

    public void dispose() {
        if (startupTimer != null) {
            startupTimer.stop();
            startupTimer = null;
        }
        Thread worker = activeWorkerThread;
        if (worker != null) {
            worker.interrupt();
        }
    }

    private void runCheckAsync(boolean silentIfCurrentOrOffline) {
        if (promptOpen.get() || !operationInFlight.compareAndSet(false, true)) {
            if (!silentIfCurrentOrOffline) {
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                        resolveVisibleOwner(),
                        "An update check or download is already in progress.",
                        "Typiq Updates",
                        JOptionPane.INFORMATION_MESSAGE
                ));
            }
            return;
        }

        UpdateProgressDialog progressDialog = silentIfCurrentOrOffline
                ? null
                : new UpdateProgressDialog(resolveVisibleOwner(), "Checking for Updates",
                        "Checking GitHub Releases for a newer version of Typiq...", true);

        Thread worker = new Thread(() -> {
            activeWorkerThread = Thread.currentThread();
            try {
                if (progressDialog != null) {
                    SwingUtilities.invokeLater(() -> progressDialog.setVisible(true));
                }
                installer.cleanupStaleArtifacts();
                Optional<ReleaseInfo> latestOpt = releaseClient.fetchLatestRelease();
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
                SwingUtilities.invokeLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.dispose();
                    }
                    handleCheckResult(latestOpt.orElse(null), silentIfCurrentOrOffline);
                });
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                SwingUtilities.invokeLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.dispose();
                    }
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.dispose();
                    }
                    if (!silentIfCurrentOrOffline) {
                        showCheckErrorDialog(ex.getMessage());
                    }
                });
            } finally {
                activeWorkerThread = null;
                operationInFlight.set(false);
            }
        }, "typiq-update-check");
        worker.setDaemon(true);
        if (progressDialog != null) {
            progressDialog.setOnCancel(worker::interrupt);
        }
        worker.start();
    }

    private void handleCheckResult(ReleaseInfo latest, boolean silentIfCurrent) {
        if (latest == null) {
            if (!silentIfCurrent) {
                JOptionPane.showMessageDialog(
                        resolveVisibleOwner(),
                        "You are up to date.\nInstalled version: Typiq v" + currentVersionText,
                        "Typiq Updates",
                        JOptionPane.INFORMATION_MESSAGE
                );
            }
            return;
        }

        if (!latest.version().isNewerThan(currentVersion)) {
            if (!silentIfCurrent) {
                JOptionPane.showMessageDialog(
                        resolveVisibleOwner(),
                        "You are already running the latest version (Typiq v" + currentVersionText + ").",
                        "Typiq Updates",
                        JOptionPane.INFORMATION_MESSAGE
                );
            }
            return;
        }

        if (silentIfCurrent && latest.tagName().equals(promptedTagInSession)) {
            return;
        }
        promptedTagInSession = latest.tagName();
        promptUpdateAvailable(latest);
    }

    private void promptUpdateAvailable(ReleaseInfo release) {
        if (!promptOpen.compareAndSet(false, true)) {
            return;
        }
        try {
            Window owner = resolveVisibleOwner();
            boolean canSelfUpgrade = installer.supportsAutomaticMsiUpgrade() && release.supportsVerifiedMsiUpgrade();

            if (canSelfUpgrade) {
                Object[] options = {"Update & Restart Now", "Open Release Page", "Later"};
                int choice = JOptionPane.showOptionDialog(
                        owner,
                        "A new version of Typiq is available!\n\n"
                                + "Installed version: v" + currentVersionText + "\n"
                                + "Latest version: " + release.tagName() + "\n\n"
                                + "Typiq can download the verified Windows installer, preserve all\n"
                                + "settings and all-time WPM stats, upgrade cleanly, and relaunch.",
                        "Typiq Update Available",
                        JOptionPane.YES_NO_CANCEL_OPTION,
                        JOptionPane.INFORMATION_MESSAGE,
                        null,
                        options,
                        options[0]
                );
                if (choice == 0) {
                    startDownloadAndUpgrade(release);
                } else if (choice == 1) {
                    openUrlInBrowser(release.releasePageUrl());
                }
            } else {
                Object[] options = {"Open Download Page", "Later"};
                int choice = JOptionPane.showOptionDialog(
                        owner,
                        "A new version of Typiq is available!\n\n"
                                + "Installed version: v" + currentVersionText + "\n"
                                + "Latest version: " + release.tagName() + "\n\n"
                                + "Open the GitHub Releases page to download the latest Windows package?",
                        "Typiq Update Available",
                        JOptionPane.YES_NO_OPTION,
                        JOptionPane.INFORMATION_MESSAGE,
                        null,
                        options,
                        options[0]
                );
                if (choice == 0) {
                    openUrlInBrowser(release.releasePageUrl());
                }
            }
        } finally {
            promptOpen.set(false);
        }
    }

    private void startDownloadAndUpgrade(ReleaseInfo release) {
        if (!operationInFlight.compareAndSet(false, true)) {
            return;
        }

        UpdateProgressDialog progressDialog = new UpdateProgressDialog(
                resolveVisibleOwner(),
                "Updating Typiq",
                "Preparing to download " + release.msiAssetName() + "...",
                false
        );

        Thread worker = new Thread(() -> {
            activeWorkerThread = Thread.currentThread();
            try {
                SwingUtilities.invokeLater(() -> progressDialog.setVisible(true));
                Path stagingDir = installer.defaultStagingDirectory();
                Path verifiedMsi = releaseClient.downloadVerifiedMsi(release, stagingDir, (downloaded, total) ->
                        SwingUtilities.invokeLater(() -> progressDialog.updateDownloadProgress(downloaded, total, release.msiAssetName())));

                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
                SwingUtilities.invokeLater(() -> progressDialog.setStatusText("Starting Windows installer and restarting Typiq..."));
                installer.startUpgradeAndQuit(verifiedMsi, () -> SwingUtilities.invokeLater(() -> {
                    progressDialog.dispose();
                    onRequestAppQuit.run();
                }));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                SwingUtilities.invokeLater(progressDialog::dispose);
            } catch (IOException ex) {
                SwingUtilities.invokeLater(() -> {
                    progressDialog.dispose();
                    showDownloadErrorDialog(release, ex.getMessage());
                });
            } finally {
                activeWorkerThread = null;
                operationInFlight.set(false);
            }
        }, "typiq-update-download");
        worker.setDaemon(true);
        progressDialog.setOnCancel(worker::interrupt);
        worker.start();
    }

    private void showCheckErrorDialog(String details) {
        Object[] options = {"Open Releases Page", "Close"};
        int choice = JOptionPane.showOptionDialog(
                resolveVisibleOwner(),
                "Could not check for updates right now.\n\nDetails: "
                        + (details == null || details.isBlank() ? "Network request failed." : details),
                "Typiq Update Check",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE,
                null,
                options,
                options[1]
        );
        if (choice == 0) {
            openUrlInBrowser(GitHubReleaseClient.DEFAULT_RELEASES_PAGE_URL);
        }
    }

    private void showDownloadErrorDialog(ReleaseInfo release, String details) {
        Object[] options = {"Open Download Page", "Close"};
        int choice = JOptionPane.showOptionDialog(
                resolveVisibleOwner(),
                "Failed to complete automatic update.\n\nDetails: "
                        + (details == null || details.isBlank() ? "Installer download failed." : details),
                "Typiq Update Failed",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.ERROR_MESSAGE,
                null,
                options,
                options[0]
        );
        if (choice == 0) {
            openUrlInBrowser(release.releasePageUrl());
        }
    }

    private Window resolveVisibleOwner() {
        Window candidate = ownerSupplier.get();
        return (candidate != null && candidate.isVisible()) ? candidate : null;
    }

    private void openUrlInBrowser(String url) {
        String target = (url == null || url.isBlank()) ? GitHubReleaseClient.DEFAULT_RELEASES_PAGE_URL : url;
        if (!Desktop.isDesktopSupported()) {
            return;
        }
        try {
            Desktop.getDesktop().browse(URI.create(target));
        } catch (Exception ignored) {
            JOptionPane.showMessageDialog(
                    resolveVisibleOwner(),
                    "Please open this URL in your browser:\n" + target,
                    "Typiq Releases",
                    JOptionPane.INFORMATION_MESSAGE
            );
        }
    }

    private static final class UpdateProgressDialog extends JDialog {
        private final JLabel statusLabel;
        private final JProgressBar progressBar;
        private Runnable onCancel;

        private UpdateProgressDialog(Window owner, String title, String initialStatus, boolean indeterminate) {
            super(owner, title, ModalityType.MODELESS);
            setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
            setResizable(false);
            setIconImage(TrayIconFactory.createWindowIcon());

            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));

            statusLabel = new JLabel(initialStatus);
            statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));

            progressBar = new JProgressBar(0, 100);
            progressBar.setIndeterminate(indeterminate);
            progressBar.setPreferredSize(new Dimension(360, 18));

            JButton cancelButton = new JButton("Cancel");
            cancelButton.addActionListener(e -> triggerCancel());

            addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent e) {
                    triggerCancel();
                }
            });

            JPanel buttonRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            buttonRow.add(cancelButton);

            root.add(statusLabel, BorderLayout.NORTH);
            root.add(progressBar, BorderLayout.CENTER);
            root.add(buttonRow, BorderLayout.SOUTH);

            setContentPane(root);
            pack();
            setLocationRelativeTo(owner);
        }

        private void setOnCancel(Runnable onCancel) {
            this.onCancel = onCancel;
        }

        private void setStatusText(String text) {
            statusLabel.setText(text);
        }

        private void updateDownloadProgress(long downloadedBytes, long totalBytes, String assetName) {
            double downloadedMb = downloadedBytes / (1024.0 * 1024.0);
            if (totalBytes > 0 && downloadedBytes >= totalBytes) {
                progressBar.setValue(100);
                progressBar.setIndeterminate(true);
                statusLabel.setText("Verifying SHA-256 checksum for " + assetName + "...");
            } else if (totalBytes > 0) {
                int percent = (int) Math.min(99, (downloadedBytes * 100L) / totalBytes);
                double totalMb = totalBytes / (1024.0 * 1024.0);
                progressBar.setIndeterminate(false);
                progressBar.setValue(percent);
                statusLabel.setText(String.format(
                        Locale.US,
                        "Downloading %s (%.1f / %.1f MB — %d%%)...",
                        assetName, downloadedMb, totalMb, percent
                ));
            } else {
                progressBar.setIndeterminate(true);
                statusLabel.setText(String.format(Locale.US, "Downloading %s (%.1f MB)...", assetName, downloadedMb));
            }
        }

        private void triggerCancel() {
            if (onCancel != null) {
                onCancel.run();
            }
            dispose();
        }
    }
}
