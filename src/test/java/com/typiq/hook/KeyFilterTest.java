package com.typiq.hook;

import com.github.kwhat.jnativehook.NativeInputEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import com.typiq.model.KeyEventKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KeyFilterTest {

    @Test
    void classifiesPrintableKeysAndSpace() {
        assertEquals(KeyEventKind.PRINTABLE_CHAR, KeyFilter.classify(NativeKeyEvent.VC_A, 0));
        assertEquals(KeyEventKind.PRINTABLE_CHAR, KeyFilter.classify(NativeKeyEvent.VC_Z, NativeInputEvent.SHIFT_L_MASK));
        assertEquals(KeyEventKind.PRINTABLE_CHAR, KeyFilter.classify(NativeKeyEvent.VC_5, 0));
        assertEquals(KeyEventKind.PRINTABLE_CHAR, KeyFilter.classify(NativeKeyEvent.VC_SPACE, 0));
        assertEquals(KeyEventKind.PRINTABLE_CHAR, KeyFilter.classify(NativeKeyEvent.VC_COMMA, 0));
        assertEquals(KeyEventKind.PRINTABLE_CHAR, KeyFilter.classify(NativeKeyEvent.VC_SEMICOLON, NativeInputEvent.SHIFT_R_MASK));
    }

    @Test
    void allowsAltGrInternationalCharactersWhileBlockingShortcuts() {
        int windowsAltGr = NativeInputEvent.CTRL_L_MASK | NativeInputEvent.ALT_R_MASK;
        assertEquals(KeyEventKind.PRINTABLE_CHAR, KeyFilter.classify(NativeKeyEvent.VC_E, windowsAltGr));
        assertEquals(KeyEventKind.PRINTABLE_CHAR, KeyFilter.classify(NativeKeyEvent.VC_Q, NativeInputEvent.ALT_R_MASK));

        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_C, NativeInputEvent.CTRL_L_MASK));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_V, NativeInputEvent.CTRL_R_MASK));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_C, NativeInputEvent.CTRL_MASK));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_F4, NativeInputEvent.ALT_L_MASK));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_R, NativeInputEvent.META_L_MASK));
    }

    @Test
    void classifiesEditingKeysWithoutCommandModifiers() {
        assertEquals(KeyEventKind.EDITING_NON_PRINTABLE, KeyFilter.classify(NativeKeyEvent.VC_BACKSPACE, 0));
        assertEquals(KeyEventKind.EDITING_NON_PRINTABLE, KeyFilter.classify(NativeKeyEvent.VC_DELETE, 0));
        assertEquals(KeyEventKind.EDITING_NON_PRINTABLE, KeyFilter.classify(NativeKeyEvent.VC_ENTER, 0));
        assertEquals(KeyEventKind.EDITING_NON_PRINTABLE, KeyFilter.classify(NativeKeyEvent.VC_TAB, 0));

        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_TAB, NativeInputEvent.ALT_L_MASK));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_BACKSPACE, NativeInputEvent.CTRL_L_MASK));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_DELETE, NativeInputEvent.CTRL_L_MASK | NativeInputEvent.ALT_L_MASK));
    }

    @Test
    void excludesModifiersFunctionNavigationAndUndefinedKeys() {
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_SHIFT, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_CONTROL, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_ALT, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_META, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_CAPS_LOCK, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_F1, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_F12, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_ESCAPE, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_UP, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_HOME, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_PRINTSCREEN, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_VOLUME_UP, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_KATAKANA, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(NativeKeyEvent.VC_UNDEFINED, 0));
        assertEquals(KeyEventKind.IGNORED, KeyFilter.classify(null));
    }
}
