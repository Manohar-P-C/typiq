package com.typiq.model;

/**
 * Coarse privacy-preserving classification of a global keyboard event.
 * Never carries raw characters, virtual key codes, or typed text.
 */
public enum KeyEventKind {
    /**
     * Keystroke expected to produce a printable character (alphanumeric,
     * punctuation, symbol, or Space) without command modifiers.
     */
    PRINTABLE_CHAR,

    /**
     * Editing or commit key (Backspace, Delete, Enter) that indicates active
     * typing for idle tracking without inflating printable WPM.
     */
    EDITING_NON_PRINTABLE,

    /**
     * Modifier-only, navigation, function, shortcut, or auto-repeated key
     * event excluded from typing measurement.
     */
    IGNORED
}
