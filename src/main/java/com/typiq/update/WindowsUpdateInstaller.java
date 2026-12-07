package com.typiq.update;

import com.typiq.config.SettingsStore;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Coordinates safe Windows in-place MSI upgrades once Typiq exits cleanly.
 */
public final class WindowsUpdateInstaller {
    private static final String SCRIPT_NAME = "typiq-apply-update.ps1";
    private static final List<String> UNINSTALL_KEYS = List.of(
            "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
            "HKLM\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
            "HKLM\\Software\\WOW6432Node\\Microsoft\\Windows\\CurrentVersion\\Uninstall"
    );

    public boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    public Path defaultStagingDirectory() {
        return SettingsStore.defaultSettingsDirectory().resolve("updates");
    }

    public void cleanupStaleArtifacts() {
        Path stagingDir = defaultStagingDirectory();
        if (!Files.isDirectory(stagingDir)) {
            return;
        }
        try (var stream = Files.list(stagingDir)) {
            stream.filter(Files::isRegularFile).forEach(path -> {
                String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.endsWith(".msi") || name.endsWith(".part") || SCRIPT_NAME.equalsIgnoreCase(name)) {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                        // File may still be open; skip safely.
                    }
                }
            });
        } catch (IOException ignored) {
            // Non-critical housekeeping.
        }
    }

    public Optional<Path> resolvePackagedExecutable() {
        Optional<String> currentCommand = ProcessHandle.current().info().command();
        if (currentCommand.isEmpty()) {
            return Optional.empty();
        }
        Path exePath = Paths.get(currentCommand.get()).toAbsolutePath().normalize();
        String fileName = exePath.getFileName() == null ? "" : exePath.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!"typiq.exe".equals(fileName) || !Files.isRegularFile(exePath)) {
            return Optional.empty();
        }
        return Optional.of(exePath);
    }

    public boolean supportsAutomaticMsiUpgrade() {
        Optional<String> currentCommand = ProcessHandle.current().info().command();
        Path localAppData = resolveLocalAppDataTypiqDir();
        boolean registered = currentCommand
                .map(cmd -> hasMatchingMsiUninstallEntry(Paths.get(cmd).toAbsolutePath().normalize().getParent()))
                .orElse(false);
        return isInstalledPackage(isWindows(), currentCommand, localAppData, registered);
    }

    static boolean isInstalledPackage(
            boolean windowsOs,
            Optional<String> currentExeCommand,
            Path localAppDataTypiqDir,
            boolean msiUninstallRegistered
    ) {
        if (!windowsOs || currentExeCommand == null || currentExeCommand.isEmpty()) {
            return false;
        }
        Path exePath = Paths.get(currentExeCommand.get()).toAbsolutePath().normalize();
        String fileName = exePath.getFileName() == null ? "" : exePath.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!"typiq.exe".equals(fileName) || !Files.isRegularFile(exePath)) {
            return false;
        }
        if (msiUninstallRegistered) {
            return true;
        }
        if (localAppDataTypiqDir == null || exePath.getParent() == null) {
            return false;
        }
        Path normalizedLocalDir = localAppDataTypiqDir.toAbsolutePath().normalize();
        Path exeDir = exePath.getParent().toAbsolutePath().normalize();
        return exeDir.toString().equalsIgnoreCase(normalizedLocalDir.toString());
    }

    public void startUpgradeAndQuit(Path verifiedMsiPath, Runnable requestAppExit) throws IOException {
        Objects.requireNonNull(verifiedMsiPath, "verifiedMsiPath");
        Objects.requireNonNull(requestAppExit, "requestAppExit");
        if (!isWindows()) {
            throw new IOException("Automatic MSI upgrades are only supported on Windows.");
        }
        if (!Files.isRegularFile(verifiedMsiPath)) {
            throw new IOException("Verified installer not found: " + verifiedMsiPath);
        }

        Path exePath = resolvePackagedExecutable()
                .orElseThrow(() -> new IOException("Automatic upgrade requires running from installed Typiq.exe."));
        Path installDir = exePath.getParent();
        if (installDir == null) {
            throw new IOException("Cannot resolve Typiq installation directory.");
        }

        Path stagingDir = defaultStagingDirectory();
        Files.createDirectories(stagingDir);
        Path scriptPath = stagingDir.resolve(SCRIPT_NAME);
        String scriptContent = buildPowerShellUpdaterScript(
                installDir,
                verifiedMsiPath.toAbsolutePath().normalize(),
                exePath
        );
        writeUtf8WithBom(scriptPath, scriptContent);

        ProcessBuilder pb = new ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy", "Bypass",
                "-WindowStyle", "Hidden",
                "-File", scriptPath.toAbsolutePath().toString()
        );
        pb.directory(stagingDir.toFile());
        pb.start();

        requestAppExit.run();
    }

    static String buildPowerShellUpdaterScript(Path installDir, Path msiPath, Path relaunchExePath) {
        String installDirStr = ensureTrailingSlash(installDir.toAbsolutePath().normalize().toString());
        String msiStr = msiPath.toAbsolutePath().normalize().toString();
        String exeStr = relaunchExePath.toAbsolutePath().normalize().toString();

        return "$ErrorActionPreference = 'Stop'\r\n"
                + "$installPrefix = '" + escapeSingleQuotes(installDirStr) + "'\r\n"
                + "$msiPath = '" + escapeSingleQuotes(msiStr) + "'\r\n"
                + "$relaunchExe = '" + escapeSingleQuotes(exeStr) + "'\r\n"
                + "\r\n"
                + "for ($i = 0; $i -lt 120; $i++) {\r\n"
                + "    $running = Get-CimInstance Win32_Process -Filter \"Name = 'Typiq.exe'\" -ErrorAction SilentlyContinue | Where-Object {\r\n"
                + "        $_.ExecutablePath -and (\r\n"
                + "            $_.ExecutablePath.StartsWith($installPrefix, [System.StringComparison]::OrdinalIgnoreCase) -or\r\n"
                + "            $_.ExecutablePath.Equals($relaunchExe, [System.StringComparison]::OrdinalIgnoreCase)\r\n"
                + "        )\r\n"
                + "    }\r\n"
                + "    if (-not $running) { break }\r\n"
                + "    Start-Sleep -Milliseconds 250\r\n"
                + "}\r\n"
                + "\r\n"
                + "$proc = Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', $msiPath, '/passive', '/norestart') -Wait -PassThru\r\n"
                + "if ($proc.ExitCode -eq 0 -or $proc.ExitCode -eq 3010) {\r\n"
                + "    Remove-Item -LiteralPath $msiPath -Force -ErrorAction SilentlyContinue\r\n"
                + "    if (Test-Path -LiteralPath $relaunchExe) {\r\n"
                + "        Start-Process -FilePath $relaunchExe\r\n"
                + "    }\r\n"
                + "} elseif ($proc.ExitCode -ne 1602) {\r\n"
                + "    try {\r\n"
                + "        Add-Type -AssemblyName System.Windows.Forms\r\n"
                + "        [System.Windows.Forms.MessageBox]::Show(\r\n"
                + "            \"Typiq update installer exited with code $($proc.ExitCode). You can run the installer manually from:`n$msiPath\",\r\n"
                + "            'Typiq Update',\r\n"
                + "            [System.Windows.Forms.MessageBoxButtons]::OK,\r\n"
                + "            [System.Windows.Forms.MessageBoxIcon]::Warning\r\n"
                + "        ) | Out-Null\r\n"
                + "    } catch {}\r\n"
                + "}\r\n";
    }

    private static Path resolveLocalAppDataTypiqDir() {
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData == null || localAppData.isBlank()) {
            return null;
        }
        return Paths.get(localAppData, "Typiq").toAbsolutePath().normalize();
    }

    private boolean hasMatchingMsiUninstallEntry(Path installDir) {
        if (!isWindows() || installDir == null) {
            return false;
        }
        String normalizedInstallDir = installDir.toAbsolutePath().normalize().toString();
        for (String rootKey : UNINSTALL_KEYS) {
            try {
                Process process = new ProcessBuilder(
                        "reg.exe", "query", rootKey, "/s", "/f", "Typiq", "/v", "DisplayName"
                ).redirectErrorStream(true).start();
                String output = readAll(process);
                if (!process.waitFor(3, TimeUnit.SECONDS) || process.exitValue() != 0) {
                    continue;
                }
                if (output.contains("Typiq") && outputContainsInstallDir(rootKey, normalizedInstallDir)) {
                    return true;
                }
            } catch (Exception ignored) {
                // Ignore registry query issues and fall back safely.
            }
        }
        return false;
    }

    private boolean outputContainsInstallDir(String rootKey, String expectedDir) {
        try {
            Process process = new ProcessBuilder(
                    "reg.exe", "query", rootKey, "/s", "/v", "InstallLocation"
            ).redirectErrorStream(true).start();
            String output = readAll(process);
            if (!process.waitFor(3, TimeUnit.SECONDS) || process.exitValue() != 0) {
                return false;
            }
            String lowerOut = output.toLowerCase(Locale.ROOT);
            String lowerExpected = expectedDir.toLowerCase(Locale.ROOT);
            return lowerOut.contains(lowerExpected);
        } catch (Exception ex) {
            return false;
        }
    }

    private static String readAll(Process process) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString();
        }
    }

    private static void writeUtf8WithBom(Path target, String content) throws IOException {
        byte[] bom = new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] body = content.getBytes(StandardCharsets.UTF_8);
        byte[] all = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, all, 0, bom.length);
        System.arraycopy(body, 0, all, bom.length, body.length);
        Files.write(target, all);
    }

    private static String escapeSingleQuotes(String value) {
        return value.replace("'", "''");
    }

    private static String ensureTrailingSlash(String dir) {
        return dir.endsWith("\\") || dir.endsWith("/") ? dir : (dir + "\\");
    }
}
