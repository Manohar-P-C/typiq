param(
    [ValidateSet("auto", "app-image", "exe", "msi")]
    [string]$PackageType = "auto",
    [string]$AppVersion = "0.1.0"
)

$ErrorActionPreference = "Stop"
$ProjectRoot = Split-Path -Parent $PSScriptRoot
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
    $MainJar = "typiq-0.1.0.jar"

    if (-not (Test-Path (Join-Path $InputDir $MainJar))) {
        throw "Expected packaged JAR not found at $InputDir\$MainJar"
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
        "--add-modules", "java.base,java.desktop,java.logging"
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

    $PortableZip = Join-Path $DistDir "Typiq-$AppVersion-windows-portable.zip"
    Compress-Archive -Path $AppImageDir -DestinationPath $PortableZip -Force
    Write-Host "Created portable bundle: $PortableZip"

    # Locate WiX v3 tools (required by JDK 21 jpackage for .exe/.msi installers)
    $candle = Get-Command candle.exe -ErrorAction SilentlyContinue
    $light = Get-Command light.exe -ErrorAction SilentlyContinue
    if (-not ($candle -and $light)) {
        $wixBin = Get-ChildItem "C:\Program Files (x86)\WiX Toolset v3*\bin" -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($wixBin) {
            $env:PATH = "$($wixBin.FullName);$env:PATH"
            $candle = Get-Command candle.exe -ErrorAction SilentlyContinue
            $light = Get-Command light.exe -ErrorAction SilentlyContinue
        }
    }

    if ($PackageType -eq "exe" -or $PackageType -eq "msi" -or ($PackageType -eq "auto" -and $candle -and $light)) {
        if (-not ($candle -and $light)) {
            throw "WiX Toolset v3 (candle.exe and light.exe) is required on PATH for JDK 21 jpackage --type $PackageType."
        }
        $installerType = if ($PackageType -eq "auto") { "exe" } else { $PackageType }
        Write-Host "Building Windows .$installerType installer via jpackage..."
        $InstallerArgs = @(
            "--type", $installerType,
            "--app-image", $AppImageDir,
            "--dest", $DistDir,
            "--name", "Typiq",
            "--app-version", $AppVersion,
            "--vendor", "Typiq",
            "--win-dir-chooser",
            "--win-menu",
            "--win-menu-group", "Typiq",
            "--win-shortcut",
            "--win-per-user-install"
        )
        if ($installerType -eq "exe") {
            $InstallerArgs += "--win-shortcut-prompt"
        }
        if (Test-Path $IconPath) {
            $InstallerArgs += @("--icon", $IconPath)
        }
        & jpackage @InstallerArgs
        if ($LASTEXITCODE -ne 0) {
            throw "jpackage $installerType installer failed with exit code $LASTEXITCODE"
        }
    } elseif ($PackageType -eq "auto") {
        Write-Host "WiX Toolset v3 (candle.exe/light.exe) not found; skipping .exe/.msi installer and keeping app-image + portable zip."
    }
}
finally {
    Pop-Location
}
