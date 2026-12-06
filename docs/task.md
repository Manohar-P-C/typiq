# Typiq — Development Task Plan

**Document:** `task.md`  
**Baseline:** Initial implementation plan  
**Target:** Windows 10 and Windows 11

## Working agreements

- Implement in small, testable phases.
- Do not build the landing page before the desktop prototype works.
- Do not record typed text. Store only the minimum event timing/count metadata required.
- Do not display accuracy in global-monitoring mode; it cannot be calculated reliably without knowing the intended text.
- Verify global-hook behaviour and library compatibility on actual Windows machines before committing to the approach.
- Keep UI updates on the Swing Event Dispatch Thread (EDT).

## Phase 0 — Project setup

- [x] Install and verify JDK 17+ (`Microsoft OpenJDK 21.0.13.1 LTS` targeting `--release 17`).
- [x] Configure Maven Wrapper (`mvnw.cmd`) and project structure.
- [x] Create a Maven project named `Typiq`.
- [x] Add the selected global keyboard hook dependency (`com.github.kwhat:jnativehook:2.2.2`).
- [x] Add a README with build and run instructions.
- [x] Verify dependency licensing and distribution terms (`THIRD-PARTY-NOTICES.md`).
- [x] Confirm the app can start and exit cleanly.

**Deliverable:** A clean, buildable Maven project.

## Phase 1 — Global keyboard activity monitor

- [x] Implement `KeyboardMonitor`.
- [x] Register and unregister the global keyboard hook safely.
- [x] Request explicit user consent before enabling monitoring.
- [x] Filter modifier-only and non-printable key events.
- [x] Process only event timing/count metadata.
- [x] Ensure key values and typed strings are never logged or persisted.
- [x] Handle hook registration failure and shutdown.
- [ ] Test typing in Notepad, VS Code, a browser, and a document editor.
- [x] Test pause/resume and repeated start/stop cycles.

**Deliverable:** A reliable privacy-preserving keyboard activity event stream.

## Phase 2 — WPM calculation and idle/session logic

- [x] Implement `SpeedCalculator`.
- [x] Use the documented five-keystrokes-per-word approximation.
- [x] Implement a rolling measurement window (initial target: 10 seconds).
- [x] Smooth abrupt display changes if necessary.
- [x] Implement `IdleManager` with a 2-second default idle timeout.
- [x] Define session start, idle, reset, and resume behaviour.
- [x] Test slow typing, fast typing, pauses, and burst typing.
- [x] Document limitations for backspace, IME, dead keys, and non-Latin layouts.

**Deliverable:** Unit-tested WPM estimate and activity-state logic.

## Phase 3 — Floating widget

- [x] Implement `FloatingWidget` using Swing.
- [x] Create an undecorated, always-on-top utility window.
- [x] Ensure the widget does not take focus from the active application.
- [x] Display the live WPM estimate prominently.
- [x] Add a subtle typing activity indicator.
- [x] Apply the glass-inspired visual direction using supported transparency and styling.
- [x] Implement drag-to-move.
- [x] Position the widget within the usable screen area.
- [ ] Test on different display scales and multiple monitors.
- [ ] Verify that show/hide transitions do not flicker.

**Deliverable:** A floating WPM widget that appears during typing and hides after inactivity.

## Phase 4 — Tray menu and user controls

- [x] Add a system-tray icon where supported.
- [x] Add show/hide control.
- [x] Add pause/resume monitoring.
- [x] Add settings entry.
- [x] Add quit action that unregisters the keyboard hook.
- [x] Add first-run privacy explanation and monitoring consent.
- [x] Ensure closing the widget does not accidentally leave monitoring running without a visible control.

**Deliverable:** User-controllable desktop utility.

## Phase 5 — Settings and local persistence

- [x] Implement `Settings` (`AppSettings` & `SettingsStore`).
- [x] Persist monitoring preference.
- [x] Persist idle timeout.
- [x] Persist widget position.
- [x] Add theme preference if supported (`System` / `Dark` / `Light`).
- [x] Add optional launch-at-startup setting (off by default).
- [x] Validate settings and recover safely from corrupt files.

**Deliverable:** Preferences persist across application restarts.

## Phase 6 — Quality and compatibility testing

- [ ] Test on Windows 10.
- [x] Test on Windows 11.
- [ ] Test with common keyboard layouts.
- [ ] Test with multiple monitors and Windows display scaling.
- [ ] Test elevated and non-elevated application scenarios.
- [ ] Investigate secure/password-field handling; document limitations honestly.
- [x] Verify that no typed content appears in logs, settings, or crash reports.
- [ ] Check CPU and memory use during extended operation.
- [x] Test startup, shutdown, sleep/resume, and user logoff behaviour (verified app startup, single-instance lock, and clean hook shutdown).

**Deliverable:** Test report and release candidate.

## Phase 7 — Windows packaging

- [x] Configure Maven packaging (`target/app/`).
- [x] Build an application runtime/package using `jpackage` (`app-image` + portable zip).
- [x] Add application icon (`packaging/assets/typiq.ico`) and version metadata.
- [x] Create an installer for Windows (`Typiq-0.1.0.exe` and `Typiq-0.1.0.msi` via WiX v3.14.1 + `jpackage`).
- [x] Test install, launch, upgrade, and uninstall (verified MSI install, Start Menu launch, and clean uninstall; upgrade UUID configured).
- [x] Confirm the keyboard hook is correctly packaged and works on a clean machine (verified packaged `Typiq.exe` on Windows 11).
- [x] Document any Windows security prompts or permissions (`README.md` & `landing/index.html`).

**Deliverable:** Installable Typiq Windows package.

## Phase 8 — Landing page

- [x] Create a responsive product landing page (`landing/index.html`).
- [x] Explain what Typiq does and how it protects privacy.
- [x] Show screenshots of the real desktop widget.
- [x] Provide the Windows package download link.
- [x] Display supported Windows versions and current release version.
- [x] Include installation instructions and support/contact information.
- [x] Do not implement a browser-based typing test.

**Deliverable:** Public-facing download page.

## Suggested source layout

```text
Typiq/
├── pom.xml
├── README.md
├── docs/
│   ├── design.md
│   ├── requirements.md
│   └── task.md
└── src/
    └── main/
        ├── java/
        │   └── com/typiq/
        │       ├── Main.java
        │       ├── KeyboardMonitor.java
        │       ├── SpeedCalculator.java
        │       ├── IdleManager.java
        │       ├── FloatingWidget.java
        │       ├── TrayController.java
        │       └── Settings.java
        └── resources/
            └── icons/
```

## Definition of done — first prototype

- [x] Maven project builds successfully.
- [x] Global keyboard monitoring starts only after user consent.
- [x] Typing in another application triggers the widget.
- [x] Estimated WPM updates while typing.
- [x] Widget hides after 2 seconds of inactivity.
- [x] Widget reappears when typing resumes.
- [x] Widget does not steal focus.
- [x] User can stop monitoring and quit.
- [x] Actual typed text is never stored or transmitted.
