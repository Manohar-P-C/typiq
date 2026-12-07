# Typiq

Typiq is a lightweight, privacy-preserving Windows 10 and Windows 11 desktop utility that estimates your live typing speed (WPM) while you work in other applications. A compact always-on-top floating widget appears during active typing and hides automatically after inactivity (2 seconds by default).

## Privacy Guarantees

- **Explicit consent first:** Global keyboard monitoring never begins until you enable it on the first-launch consent screen.
- **No typed text captured:** Typed characters, passwords, key history, and clipboard contents are never logged, persisted, or transmitted. Only transient timing timestamps and coarse keystroke categories (`PRINTABLE_CHAR` vs `EDITING_NON_PRINTABLE`) are processed in memory.
- **Aggregate-only all-time stats:** Persistent all-time average WPM (`%APPDATA%\Typiq\stats.properties`) stores only cumulative printable key count, cumulative active typing milliseconds, and install timestamp — never typed content or per-keystroke history.
- **Verified in-app updates:** Optional GitHub Releases update checks (`Check for Updates...` in the tray/Settings, toggleable in Settings) download `Typiq-<ver>.msi`, verify its SHA-256 checksum against `SHA256SUMS.txt`, upgrade in-place via `msiexec /passive`, and relaunch automatically without losing settings or all-time WPM stats.
- **No accuracy claim:** Because Typiq never reads the text you type, live spelling/character accuracy is intentionally omitted.

## Keyboard & Platform Behavior

- **Rolling WPM & all-time average:** Uses the standard 5-keystrokes-per-word approximation over a 10-second rolling window with display smoothing and a 2-second warm-up floor, alongside a cumulative active-typing all-time average WPM (excluding idle pauses) and themes including **System**, **Dark**, **Light**, and **Liquid Glass**.
- **Eligible keys:** Counts printable alphanumeric, punctuation, and `Space` keys; ignores modifier-only keys, function keys, navigation keys, held-key auto-repeats, and `Ctrl`/`Alt`/`Meta` shortcuts (while preserving Windows `AltGr` international input).
- **Editing keys:** `Backspace`, `Delete`, `Enter`, and `Tab` refresh the idle timer so the widget stays visible while editing without inflating printable WPM.
- **IME, dead keys & non-Latin layouts:** Physical key events continue to trigger timing estimates, though composed characters from IME candidates or dead keys reflect raw key presses rather than committed character count.
- **Windows UIPI / Admin apps:** Standard unprivileged Windows applications cannot intercept global keyboard activity inside elevated ("Run as Administrator") windows such as Task Manager or an admin terminal.

## Prerequisites

- **OS:** Windows 10 or Windows 11 (64-bit)
- **JDK:** JDK 17 or newer (tested on Microsoft OpenJDK 21.0.13.1 LTS)
- **Build tool:** Included Maven Wrapper (`.\mvnw.cmd`) — no global Maven install required
- **Installer packaging (optional):** WiX Toolset v3.14 (`candle.exe` and `light.exe` on `PATH`) for `.exe` / `.msi` installers; `jpackage --type app-image` works without WiX.

## Build, Test, and Run

Run unit tests:

```powershell
.\mvnw.cmd test
```

Package JAR and stage runtime dependencies into `target\app`:

```powershell
.\mvnw.cmd clean package
```

Run the desktop application directly:

```powershell
java -jar target\app\typiq-0.4.0.jar
```

Run with privacy-safe pipeline diagnostic logging (`--debug` logs integer key codes, modifier bitmasks, filter outcomes, WPM updates, and EDT UI state transitions — never typed characters or document text):

```powershell
java -jar target\app\typiq-0.4.0.jar --debug
```

Build the Windows installers (`.exe` and `.msi`), portable ZIP, and SHA-256 checksums (`-BootstrapWix` automatically fetches portable WiX Toolset v3.14.1 into `tools\wix3\` if not already installed):

```powershell
powershell -ExecutionPolicy Bypass -File .\packaging\build-package.ps1 -PackageType all -BootstrapWix
```

Outputs under `target\dist\`:
- `Typiq-0.4.0.exe` (per-user setup wizard, Start Menu & Desktop shortcuts, no Admin UAC prompt)
- `Typiq-0.4.0.msi` (Windows Installer package for interactive or silent `msiexec /i` deployment)
- `Typiq-0.4.0-windows-portable.zip` (portable self-contained app-image bundle)
- `SHA256SUMS.txt`

> **Windows SmartScreen note:** Unsigned releases may trigger a SmartScreen prompt on first download (`More info` → `Run anyway`). Verify file integrity against `SHA256SUMS.txt` published alongside each release.

## Windows 11 Verification Checklist

1. Launch `target\dist\Typiq\Typiq.exe` (or `java -jar target\app\typiq-0.4.0.jar --debug`) on an unlocked Windows 11 desktop and click **Enable Monitoring** on the consent prompt.
2. Test typing sentences, numbers, spaces, punctuation, and Backspace inside **Notepad**, **Microsoft Word**, **Visual Studio Code**, and a **web browser text field**.
3. Confirm in each application:
   - Status switches from `Ready` to `Typing` and the floating widget appears without stealing focus.
   - `Keys` count increments and `WPM` updates above zero during sustained typing.
   - Stopping typing for 2 seconds hides the widget automatically.
   - Resuming typing makes the widget reappear.
4. Test switching keyboard layouts (e.g., US / India / `AltGr` layouts) and toggling **Pause / Resume** from the system tray.

## Project Layout

```text
Typiq/
├── .github/workflows/
│   ├── ci.yml
│   ├── release.yml
│   └── pages.yml
├── pom.xml
├── mvnw.cmd / mvnw
├── docs/
│   ├── design.md
│   ├── requirements.md
│   └── task.md
├── landing/
│   ├── index.html
│   ├── styles.css
│   └── app.js
├── packaging/
│   ├── LICENSE-BUNDLE.txt
│   ├── assets/
│   │   └── typiq.ico
│   └── build-package.ps1
└── src/
    ├── main/java/com/typiq/...
    └── test/java/com/typiq/...
```

## License & Third-Party Notices

See [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) for JNativeHook (`com.github.kwhat:jnativehook:2.2.2`, LGPL-3.0) licensing information.
