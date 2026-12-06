package com.typiq.os;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Manages optional Windows sign-in launch via {@code HKCU\...\Run}.
 * Disabled by default per product privacy and consent requirements.
 */
public final class WindowsStartupManager {
    private static final String RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    private static final String VALUE_NAME = "Typiq";

    public record StartupResult(boolean success, String message) {
    }

    public boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    public boolean isLaunchAtStartupEnabled() {
        if (!isWindows()) {
            return false;
        }
        try {
            Process process = new ProcessBuilder("reg.exe", "query", RUN_KEY, "/v", VALUE_NAME)
                    .redirectErrorStream(true)
                    .start();
            boolean finished = process.waitFor(3, TimeUnit.SECONDS);
            return finished && process.exitValue() == 0;
        } catch (Exception ex) {
            return false;
        }
    }

    public StartupResult setLaunchAtStartup(boolean enabled) {
        if (!isWindows()) {
            return new StartupResult(false, "Startup registration is only supported on Windows.");
        }
        if (!enabled) {
            return removeStartupEntry();
        }
        Optional<String> launchCommand = resolveLaunchCommand();
        if (launchCommand.isEmpty()) {
            return new StartupResult(false,
                    "Launch at startup can only be registered from the packaged Typiq app or runnable JAR.");
        }
        try {
            Process process = new ProcessBuilder(
                    "reg.exe", "add", RUN_KEY,
                    "/v", VALUE_NAME,
                    "/t", "REG_SZ",
                    "/d", launchCommand.get(),
                    "/f"
            ).redirectErrorStream(true).start();
            String output = readProcessOutput(process);
            if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0) {
                return new StartupResult(false, "Could not update Windows startup setting: " + output.trim());
            }
            return new StartupResult(true, "Launch at Windows startup enabled.");
        } catch (Exception ex) {
            return new StartupResult(false, "Could not update Windows startup setting: " + ex.getMessage());
        }
    }

    private StartupResult removeStartupEntry() {
        try {
            Process process = new ProcessBuilder("reg.exe", "delete", RUN_KEY, "/v", VALUE_NAME, "/f")
                    .redirectErrorStream(true)
                    .start();
            process.waitFor(5, TimeUnit.SECONDS);
            // Exit code 1 simply means the value did not exist; either way startup is now off.
            return new StartupResult(true, "Launch at Windows startup disabled.");
        } catch (Exception ex) {
            return new StartupResult(false, "Could not remove Windows startup entry: " + ex.getMessage());
        }
    }

    static Optional<String> resolveLaunchCommand() {
        Optional<String> currentExe = ProcessHandle.current().info().command();
        Path codeSourcePath = null;
        try {
            var codeSource = WindowsStartupManager.class.getProtectionDomain().getCodeSource();
            if (codeSource != null && codeSource.getLocation() != null) {
                codeSourcePath = Paths.get(codeSource.getLocation().toURI());
            }
        } catch (URISyntaxException | SecurityException ignored) {
            // Fall through when running unpackaged classes.
        }
        Path javaHome = Paths.get(System.getProperty("java.home", ""));
        return resolveLaunchCommand(currentExe, codeSourcePath, javaHome);
    }

    static Optional<String> resolveLaunchCommand(Optional<String> currentExe, Path codeSourcePath, Path javaHome) {
        if (currentExe != null && currentExe.isPresent()) {
            Path exePath = Paths.get(currentExe.get());
            String fileName = exePath.getFileName() == null ? "" : exePath.getFileName().toString().toLowerCase(Locale.ROOT);
            if ("typiq.exe".equals(fileName) && Files.isRegularFile(exePath)) {
                return Optional.of("\"" + exePath.toAbsolutePath() + "\"");
            }
        }

        if (codeSourcePath != null
                && Files.isRegularFile(codeSourcePath)
                && codeSourcePath.toString().toLowerCase(Locale.ROOT).endsWith(".jar")
                && javaHome != null) {
            Path javaw = javaHome.resolve("bin").resolve("javaw.exe");
            if (!Files.isRegularFile(javaw)) {
                javaw = javaHome.resolve("bin").resolve("java.exe");
            }
            if (Files.isRegularFile(javaw)) {
                return Optional.of("\"" + javaw.toAbsolutePath() + "\" -jar \"" + codeSourcePath.toAbsolutePath() + "\"");
            }
        }
        return Optional.empty();
    }

    private static String readProcessOutput(Process process) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append(line);
            }
            return sb.toString();
        } catch (Exception ex) {
            return "";
        }
    }
}
