package com.typiq.os;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WindowsStartupManagerTest {

    @Test
    void resolvesInstalledTypiqExeWithQuotesForPathsContainingSpaces(@TempDir Path tempDir) throws Exception {
        Path appDir = Files.createDirectories(tempDir.resolve("My Apps").resolve("Typiq"));
        Path exe = Files.createFile(appDir.resolve("Typiq.exe"));

        Optional<String> cmd = WindowsStartupManager.resolveLaunchCommand(
                Optional.of(exe.toString()),
                null,
                null
        );
        assertEquals(Optional.of("\"" + exe.toAbsolutePath() + "\""), cmd);
    }

    @Test
    void resolvesRunnableJarWithJavawAndReturnsEmptyForUnpackagedClasses(@TempDir Path tempDir) throws Exception {
        Path javaHome = Files.createDirectories(tempDir.resolve("jdk").resolve("bin")).getParent();
        Path javaw = Files.createFile(javaHome.resolve("bin").resolve("javaw.exe"));
        Path jar = Files.createFile(tempDir.resolve("typiq-0.1.0.jar"));

        Optional<String> jarCmd = WindowsStartupManager.resolveLaunchCommand(
                Optional.of("java.exe"),
                jar,
                javaHome
        );
        assertEquals(Optional.of("\"" + javaw.toAbsolutePath() + "\" -jar \"" + jar.toAbsolutePath() + "\""), jarCmd);

        Path classesDir = Files.createDirectories(tempDir.resolve("classes"));
        Optional<String> devCmd = WindowsStartupManager.resolveLaunchCommand(
                Optional.of("java.exe"),
                classesDir,
                javaHome
        );
        assertTrue(devCmd.isEmpty());
    }
}
