package com.typiq.model;

/**
 * Minimal keyboard activity tick passed from the hook filter into the WPM and
 * idle engines. Intentionally omits key codes, characters, and target window titles.
 */
public record ActivityEvent(long timestampNanos, KeyEventKind kind) {
}
