# Typiq — Design Specification

**Document:** `design.md`  
**Product:** Typiq  
**Platform:** Windows 10 and Windows 11  
**Application type:** Floating desktop utility  
**Primary implementation:** Java desktop application

## 1. Product vision

Typiq is a lightweight desktop utility that estimates a user's live typing speed while they work in other desktop applications. It displays the result in a small floating widget that stays above other windows while typing is active and hides automatically after a short period of inactivity.

Typiq is not a typing-test website. The website, if built, is only a product landing page and download page. Typing activity is measured by the installed desktop application.

## 2. Experience principles

- **Quiet:** Do not interrupt the user's work or steal keyboard focus.
- **Glanceable:** Make the current WPM the most prominent element.
- **Transient:** Show the widget during typing and hide it after inactivity.
- **Private by default:** Do not capture, store, transmit, or display the actual text typed.
- **Controllable:** Let the user pause monitoring, hide the widget, change settings, or exit.
- **Lightweight:** Keep CPU and memory use low.

## 3. Main user journey

1. User downloads and installs Typiq from its landing page.
2. User launches Typiq and sees a brief first-run explanation of global keyboard monitoring.
3. User explicitly enables monitoring.
4. User types in another application, such as an editor, browser, or document application.
5. Typiq detects eligible keyboard activity and displays its floating widget.
6. The WPM estimate updates while typing continues.
7. After the configured idle timeout, the widget hides automatically.
8. When typing resumes, the widget reappears.
9. User can pause, hide, open settings, or quit using the widget or system-tray menu.

## 4. Floating widget

### 4.1 Default state

- Hidden when the application starts, until typing activity is detected.
- Appears near the selected screen corner when typing begins.
- Uses an always-on-top, undecorated window.
- Does not take focus away from the application the user is typing in.
- Supports dragging to reposition.
- Remembers the last position between launches, if the user enables this setting.

### 4.2 Visible state

Recommended content:
- Typiq name or compact app mark.
- Large live WPM value.
- Small status label such as `Typing`.
- Optional subtle activity indicator.
- Optional compact session duration and keystroke count.
- A clear control to open settings or pause monitoring.

Avoid presenting accuracy as a measured live metric in the global-monitoring mode. Without reading the text being typed or knowing the intended text, the application cannot reliably determine correct characters or typing accuracy.

### 4.3 Hidden state

- Widget disappears after the idle timeout (initial target: 2 seconds; configurable).
- The background monitor may continue to listen for eligible activity while monitoring is enabled.
- The app remains accessible through the system tray.
- The user can fully quit or pause monitoring from the tray.

### 4.4 Visual direction

Use a professional Apple-inspired glassmorphism style adapted to Windows:
- Translucent dark or light surface depending on theme.
- Rounded corners and restrained shadow.
- Subtle border/highlight to separate the widget from varied desktop backgrounds.
- Strong contrast for the WPM number.
- Restrained accent colour (teal or blue).
- Minimal icons and typography.
- No large dashboard in the floating widget.

Native Java Swing does not provide true modern backdrop blur consistently on Windows. The first implementation may use a translucent panel, gradient, border, and shadow-like styling. Native Windows blur or a different UI technology can be evaluated later if true acrylic/mica blur is essential.

## 5. WPM measurement design

### 5.1 Meaning

The global tracker estimates typing speed from eligible printable key events. It does not know the text content and therefore cannot calculate exact word count, corrected text, or accuracy.

### 5.2 Initial calculation

Use the conventional approximation:

`estimated WPM = (eligible printable keystrokes / 5) / elapsed minutes`

Use a rolling time window (initial target: 10 seconds) to make the displayed value responsive. Smooth sudden changes if needed to avoid a distracting display.

### 5.3 Idle and reset behaviour

- Start a typing activity session on the first eligible key event after idle.
- Show the widget immediately or within a short UI refresh interval.
- Update the last-activity timestamp for every eligible event.
- Hide after the configured idle timeout.
- Clear the rolling WPM window after a longer idle period or session boundary, according to the final product decision.
- Do not count modifier keys, function keys, navigation keys, or shortcut-only events as printable characters.
- Define how backspace, delete, IME input, dead keys, and non-Latin keyboard layouts are handled; do not claim exact character accuracy.

## 6. Privacy and trust

- Never retain actual key values or typed strings.
- Process only the minimum event metadata needed for speed estimation.
- Do not log key values, typed text, or sensitive application content.
- Explain why a global keyboard hook is needed and obtain explicit user consent before enabling it.
- Provide a visible pause/disable control.
- Do not collect or transmit usage data by default.
- Investigate excluding password and secure input contexts where the operating system and chosen hook technology make this possible. Do not claim reliable password-field detection unless implemented and tested.
- Document any limitations of global keyboard monitoring.

## 7. Interaction and settings

Initial settings:
- Enable/disable global monitoring.
- Show/hide widget.
- Idle timeout.
- Widget position.
- Launch at Windows startup (off by default until explicitly enabled).
- Theme: system / dark / light (if supported).
- Reset current session.
- Quit Typiq.

## 8. Accessibility and usability

- Keep text readable at common Windows display scaling settings.
- Provide sufficient contrast and avoid relying on colour alone for status.
- Ensure controls have tooltips or accessible names.
- Make the widget draggable without requiring precise small targets.
- Avoid flicker when showing and hiding.
- Respect multi-monitor layouts and screen work areas.

## 9. Design acceptance criteria

- Widget appears while eligible typing activity is detected.
- Widget hides after the configured idle timeout.
- Widget does not steal focus from the active application.
- WPM is legible at normal desktop scale.
- Widget can be moved and does not obscure important work by default.
- User can pause monitoring and quit the application.
- No actual typed text is stored or transmitted.
- UI remains usable across Windows 10 and Windows 11 test machines.
