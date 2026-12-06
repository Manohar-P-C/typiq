# Typiq — Product Requirements

**Document:** `requirements.md`  
**Version:** 0.1 — Initial project baseline  
**Target OS:** Windows 10 and Windows 11

## 1. Overview

Typiq is a Windows desktop application that estimates typing speed while the user types in other applications. It presents a compact always-on-top floating widget only during active typing and hides it after inactivity.

The product consists of:
1. A desktop application that performs keyboard activity monitoring and displays the widget.
2. An optional landing page used only to explain the product and provide the desktop installer download.

There is no browser-based typing test in the product scope.

## 2. Goals

- Estimate and display live typing speed across supported desktop applications.
- Keep the widget small, unobtrusive, and visible only during typing.
- Allow users to control monitoring and widget visibility.
- Protect privacy by never capturing or storing typed text.
- Package the application for installation on Windows 10 and Windows 11.

## 3. Out of scope for the first release

- Web-based typing tests.
- Reading typed text or clipboard contents.
- Exact spelling or typing accuracy measurement during arbitrary application use.
- Cloud accounts, synchronisation, leaderboards, or telemetry.
- Keystroke biometrics or user identity verification.
- macOS and Linux support.
- Automatic detection of every secure/password field unless a reliable supported mechanism is implemented.

## 4. Functional requirements

### FR-01 — First launch and consent
The application shall explain that global keyboard activity monitoring is required to estimate typing speed. Monitoring shall not begin until the user explicitly enables it.

### FR-02 — Global activity detection
When enabled, the application shall detect eligible keyboard activity across supported Windows desktop applications, subject to operating-system permissions and the capabilities of the selected hook library.

### FR-03 — Privacy-preserving event processing
The application shall process only the minimum metadata needed to estimate typing speed. It shall not store or transmit actual key values or typed text.

### FR-04 — Eligible key filtering
The application shall exclude modifier-only, function, and other non-printable events from the printable-keystroke estimate. Behaviour for backspace, delete, IME, dead keys, and non-Latin layouts shall be documented and tested.

### FR-05 — Live WPM estimate
The application shall calculate an estimated WPM from eligible printable keystroke events using a documented approximation (five keystrokes per word) and a rolling time window.

### FR-06 — Widget visibility
The floating widget shall appear when eligible typing activity is detected and shall hide automatically after the configured idle timeout. The initial default idle timeout is 2 seconds.

### FR-07 — Always-on-top behaviour
While visible, the widget shall remain above ordinary application windows without taking focus away from the application the user is typing in.

### FR-08 — Widget controls
The user shall be able to move the widget and access pause, settings, and quit actions. The widget shall not be permanently forced onto the screen.

### FR-09 — System tray
The application shall provide a system-tray entry, where supported, to show/hide the widget, pause/resume monitoring, open settings, and quit.

### FR-10 — Settings persistence
The application shall persist user settings such as monitoring state, idle timeout, theme, and widget position locally.

### FR-11 — Startup behaviour
Launching at Windows startup shall be optional and disabled by default until the user enables it.

### FR-12 — Error handling
If global hook registration fails, the application shall show a clear explanation and remain safely disabled rather than pretending that monitoring is active.

## 5. Non-functional requirements

### NFR-01 — Platform
The first release shall target Windows 10 and Windows 11.

### NFR-02 — Performance
The background monitor and widget shall use modest CPU and memory resources and shall not noticeably interrupt normal typing.

### NFR-03 — Responsiveness
The WPM display shall update frequently enough to feel live. Target UI refresh interval: approximately 250 ms.

### NFR-04 — Reliability
The application shall handle repeated idle/typing transitions, window movement, display scaling, and multiple monitors without crashing.

### NFR-05 — Privacy
Typed text shall not be persisted, logged, or transmitted. Monitoring shall be user-controlled and clearly disclosed.

### NFR-06 — Maintainability
The code shall separate keyboard monitoring, speed calculation, idle/session management, UI, and settings.

### NFR-07 — Packaging
The project shall produce a Windows installer or installable package with a clear application name and version.

## 6. Measurement definitions and limitations

- **Estimated WPM:** An estimate derived from eligible printable keystroke events, divided by five to approximate words, over a rolling time interval.
- **Keystroke count:** Count of eligible printable key events in the active measurement window or session, depending on the displayed metric.
- **Typing session:** A period of activity separated from the next session by the configured idle boundary.

Because Typiq does not inspect text, it cannot accurately know how many words were completed, whether characters were correct, or whether backspaces corrected errors. Therefore, live accuracy must not be shown as a factual metric in the global tracker. Accuracy may be considered later in a separate, explicit typing-test mode where the expected text is known and processing can remain local.

## 7. Proposed technical approach

- Language: Java.
- Initial runtime target: JDK 17 for conservative compatibility with the selected global-hook library.
- UI: Java Swing.
- Global keyboard hook: JNativeHook, subject to validation on supported Windows versions and architectures.
- Background scheduling: `ScheduledExecutorService` or Swing timers for UI refresh.
- Settings: local properties or JSON file.
- Build: Maven.
- Packaging: `jpackage` with a compatible JDK.
- Landing page: HTML, CSS, and JavaScript (download and product information only).

Dependency versions and licensing must be verified before distribution.

## 8. Success criteria

The first usable release is successful when:
1. A user can install and launch Typiq on Windows 10 and Windows 11 test systems.
2. The user can explicitly enable and disable monitoring.
3. Typing in supported external applications causes the widget to appear.
4. The WPM estimate updates during typing.
5. The widget hides after the idle timeout and reappears when typing resumes.
6. The widget does not steal focus.
7. The user can move the widget and quit the application.
8. No actual typed text is stored or transmitted.
9. Hook failures and permission limitations are reported clearly.
