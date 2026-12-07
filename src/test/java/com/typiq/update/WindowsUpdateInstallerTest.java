package com.typiq.update;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WindowsUpdateInstallerTest {

    @Test
    void recognizesInstalledPackageVsPortableOrUnpackagedLaunch(@TempDir Path tempDir) throws Exception {
        Path localAppDataTypiq = Files.createDirectories(tempDir.resolve("LocalAppData").resolve("Typiq"));
        Path installedExe = Files.createFile(localAppDataTypiq.resolve("Typiq.exe"));
        assertTrue(WindowsUpdateInstaller.isInstalledPackage(true, Optional.of(installedExe.toString()), localAppDataTypiq, false));
        assertFalse(WindowsUpdateInstaller.isInstalledPackage(false, Optional.of(installedExe.toString()), localAppDataTypiq, false));

        Path portableDir = Files.createDirectories(tempDir.resolve("Desktop").resolve("Typiq"));
        Path portableExe = Files.createFile(portableDir.resolve("Typiq.exe"));
        assertFalse(WindowsUpdateInstaller.isInstalledPackage(true, Optional.of(portableExe.toString()), localAppDataTypiq, false));
        assertTrue(WindowsUpdateInstaller.isInstalledPackage(true, Optional.of(portableExe.toString()), localAppDataTypiq, true));

        Path javawExe = Files.createFile(localAppDataTypiq.resolve("javaw.exe"));
        assertFalse(WindowsUpdateInstaller.isInstalledPackage(true, Optional.of(javawExe.toString()), localAppDataTypiq, true));
    }

    @Test
    void buildsSafePowerShellUpdaterScriptWithProcessWaitPassiveMsiAndEscapedQuotes(@TempDir Path tempDir) {
        Path installDir = tempDir.resolve("User's Typiq");
        Path msiPath = tempDir.resolve("AppData").resolve("Typiq-0.3.0.msi");
        Path exePath = installDir.resolve("Typiq.exe");

        String script = WindowsUpdateInstaller.buildPowerShellUpdaterScript(installDir, msiPath, exePath);

        assertTrue(script.contains("User''s Typiq"));
        assertTrue(script.contains("Name = 'Typiq.exe'"));
        assertTrue(script.contains("'msiexec.exe'"));
        assertTrue(script.contains("'/passive', '/norestart'"));
        assertTrue(script.contains("$proc.ExitCode -eq 0 -or $proc.ExitCode -eq 3010"));
        assertTrue(script.contains("Start-Process -FilePath $relaunchExe"));
    }
}
