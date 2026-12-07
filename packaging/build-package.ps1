param(
    [ValidateSet("auto", "app-image", "exe", "msi", "all")]
    [string]$PackageType = "auto",
    [string]$AppVersion = "0.4.0",
    [switch]$BootstrapWix
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
$ProjectRoot = Split-Path -Parent $PSScriptRoot
$UpgradeUuid = "7a9e4c1b-3f52-4d8a-9c6e-2b8d1f4e5a07"
$WixZipUrl = "https://github.com/wixtoolset/wix3/releases/download/wix3141rtm/wix314-binaries.zip"

function Resolve-WixToolset {
    param([bool]$AllowBootstrap)

    $candle = Get-Command candle.exe -ErrorAction SilentlyContinue
    $light = Get-Command light.exe -ErrorAction SilentlyContinue
    if ($candle -and $light) {
        return $true
    }

    $localWix = Join-Path $ProjectRoot "tools\wix3"
    if ((Test-Path (Join-Path $localWix "candle.exe")) -and (Test-Path (Join-Path $localWix "light.exe"))) {
        $env:PATH = "$localWix;$env:PATH"
        return $true
    }

    $wixBin = Get-ChildItem "C:\Program Files (x86)\WiX Toolset v3*\bin" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($wixBin -and (Test-Path (Join-Path $wixBin.FullName "candle.exe"))) {
        $env:PATH = "$($wixBin.FullName);$env:PATH"
        return $true
    }

    if ($AllowBootstrap) {
        Write-Host "Downloading portable WiX Toolset v3.14.1 binaries..."
        New-Item -ItemType Directory -Force -Path $localWix | Out-Null
        $wixZip = Join-Path $ProjectRoot "tools\wix314-binaries.zip"
        Invoke-WebRequest -Uri $WixZipUrl -OutFile $wixZip
        Expand-Archive -Path $wixZip -DestinationPath $localWix -Force
        Remove-Item -Force $wixZip
        if ((Test-Path (Join-Path $localWix "candle.exe")) -and (Test-Path (Join-Path $localWix "light.exe"))) {
            $env:PATH = "$localWix;$env:PATH"
            return $true
        }
    }

    return $false
}

Push-Location $ProjectRoot
try {
    Write-Host "Running Maven clean package and unit tests..."
    & .\mvnw.cmd -B clean package
    if ($LASTEXITCODE -ne 0) {
        throw "Maven build failed with exit code $LASTEXITCODE"
    }

    $InputDir = Join-Path $ProjectRoot "target\app"
    $DistDir = Join-Path $ProjectRoot "target\dist"
    $IconPath = Join-Path $ProjectRoot "packaging\assets\typiq.ico"
    $LicensePath = Join-Path $ProjectRoot "packaging\LICENSE-BUNDLE.txt"
    $MainJar = "typiq-$AppVersion.jar"

    if (-not (Test-Path (Join-Path $InputDir $MainJar))) {
        $fallbackJar = Get-ChildItem -Path $InputDir -Filter "typiq-*.jar" | Select-Object -First 1
        if ($fallbackJar) {
            $MainJar = $fallbackJar.Name
        } else {
            throw "Expected packaged JAR not found under $InputDir"
        }
    }

    if (Test-Path $DistDir) {
        Remove-Item -Recurse -Force $DistDir
    }
    New-Item -ItemType Directory -Force -Path $DistDir | Out-Null

    $CommonArgs = @(
        "--input", $InputDir,
        "--dest", $DistDir,
        "--name", "Typiq",
        "--app-version", $AppVersion,
        "--vendor", "Typiq",
        "--description", "Privacy-preserving live typing speed widget",
        "--main-jar", $MainJar,
        "--main-class", "com.typiq.Main",
        "--add-modules", "java.base,java.desktop,java.logging,java.net.http,jdk.crypto.ec,jdk.crypto.mscapi"
    )
    if (Test-Path $IconPath) {
        $CommonArgs += @("--icon", $IconPath)
    }

    Write-Host "Building jpackage app-image..."
    & jpackage --type app-image @CommonArgs
    if ($LASTEXITCODE -ne 0) {
        throw "jpackage app-image failed with exit code $LASTEXITCODE"
    }

    $AppImageDir = Join-Path $DistDir "Typiq"
    Copy-Item (Join-Path $ProjectRoot "THIRD-PARTY-NOTICES.md") -Destination $AppImageDir
    Copy-Item (Join-Path $ProjectRoot "README.md") -Destination $AppImageDir
    if (Test-Path $LicensePath) {
        Copy-Item $LicensePath -Destination $AppImageDir
    }

    $PortableZip = Join-Path $DistDir "Typiq-$AppVersion-windows-portable.zip"
    Compress-Archive -Path $AppImageDir -DestinationPath $PortableZip -Force
    Write-Host "Created portable bundle: $PortableZip"

    $wantsInstaller = $PackageType -in @("exe", "msi", "all")
    $wixAvailable = Resolve-WixToolset -AllowBootstrap:($BootstrapWix -or $wantsInstaller)

    $installerTargets = @()
    if ($PackageType -eq "all") {
        $installerTargets = @("exe", "msi")
    } elseif ($PackageType -in @("exe", "msi")) {
        $installerTargets = @($PackageType)
    } elseif ($PackageType -eq "auto" -and $wixAvailable) {
        $installerTargets = @("exe", "msi")
    }

    if ($installerTargets.Count -gt 0 -and -not $wixAvailable) {
        throw "WiX Toolset v3 (candle.exe and light.exe) is required for JDK 21 jpackage installers."
    }

    foreach ($installerType in $installerTargets) {
        Write-Host "Building Windows .$installerType installer via jpackage..."
        $InstallerArgs = @(
            "--type", $installerType,
            "--app-image", $AppImageDir,
            "--dest", $DistDir,
            "--name", "Typiq",
            "--app-version", $AppVersion,
            "--vendor", "Typiq",
            "--description", "Privacy-preserving live typing speed widget",
            "--win-upgrade-uuid", $UpgradeUuid,
            "--win-dir-chooser",
            "--win-menu",
            "--win-menu-group", "Typiq",
            "--win-shortcut",
            "--win-per-user-install",
            "--win-help-url", "https://github.com/Manohar-P-C/typiq"
        )
        if ($installerType -eq "exe") {
            $InstallerArgs += "--win-shortcut-prompt"
        }
        if (Test-Path $LicensePath) {
            $InstallerArgs += @("--license-file", $LicensePath)
        }
        if (Test-Path $IconPath) {
            $InstallerArgs += @("--icon", $IconPath)
        }
        & jpackage @InstallerArgs
        if ($LASTEXITCODE -ne 0) {
            throw "jpackage $installerType installer failed with exit code $LASTEXITCODE"
        }
    }

    if ($PackageType -eq "auto" -and -not $wixAvailable) {
        Write-Host "WiX Toolset v3 not found; built app-image + portable zip only. Pass -BootstrapWix or -PackageType all to build .exe/.msi installers."
    }

    $distArtifacts = Get-ChildItem -Path $DistDir -File | Where-Object { $_.Extension -in @(".exe", ".msi", ".zip") } | Sort-Object Name
    if ($distArtifacts.Count -gt 0) {
        $checksumLines = foreach ($file in $distArtifacts) {
            $hash = (Get-FileHash -Path $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
            "$hash  $($file.Name)"
        }
        $checksumPath = Join-Path $DistDir "SHA256SUMS.txt"
        $checksumLines | Set-Content -Path $checksumPath -Encoding ascii
        Write-Host "Created checksums: $checksumPath"
    }
}
finally {
    Pop-Location
}
