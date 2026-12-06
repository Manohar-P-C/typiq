package com.typiq.hook;

import com.github.kwhat.jnativehook.NativeInputEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import com.typiq.model.KeyEventKind;

import java.util.Set;

/**
 * Classifies {@link NativeKeyEvent} virtual key codes and modifiers into a
 * privacy-preserving {@link KeyEventKind}. Never reads or forwards key characters.
 */
public final class KeyFilter {
    private static final Set<Integer> PRINTABLE_KEY_CODES = Set.of(
            NativeKeyEvent.VC_A, NativeKeyEvent.VC_B, NativeKeyEvent.VC_C, NativeKeyEvent.VC_D,
            NativeKeyEvent.VC_E, NativeKeyEvent.VC_F, NativeKeyEvent.VC_G, NativeKeyEvent.VC_H,
            NativeKeyEvent.VC_I, NativeKeyEvent.VC_J, NativeKeyEvent.VC_K, NativeKeyEvent.VC_L,
            NativeKeyEvent.VC_M, NativeKeyEvent.VC_N, NativeKeyEvent.VC_O, NativeKeyEvent.VC_P,
            NativeKeyEvent.VC_Q, NativeKeyEvent.VC_R, NativeKeyEvent.VC_S, NativeKeyEvent.VC_T,
            NativeKeyEvent.VC_U, NativeKeyEvent.VC_V, NativeKeyEvent.VC_W, NativeKeyEvent.VC_X,
            NativeKeyEvent.VC_Y, NativeKeyEvent.VC_Z,
            NativeKeyEvent.VC_0, NativeKeyEvent.VC_1, NativeKeyEvent.VC_2, NativeKeyEvent.VC_3,
            NativeKeyEvent.VC_4, NativeKeyEvent.VC_5, NativeKeyEvent.VC_6, NativeKeyEvent.VC_7,
            NativeKeyEvent.VC_8, NativeKeyEvent.VC_9,
            NativeKeyEvent.VC_SPACE,
            NativeKeyEvent.VC_BACKQUOTE,
            NativeKeyEvent.VC_MINUS,
            NativeKeyEvent.VC_EQUALS,
            NativeKeyEvent.VC_OPEN_BRACKET,
            NativeKeyEvent.VC_CLOSE_BRACKET,
            NativeKeyEvent.VC_BACK_SLASH,
            NativeKeyEvent.VC_SEMICOLON,
            NativeKeyEvent.VC_QUOTE,
            NativeKeyEvent.VC_COMMA,
            NativeKeyEvent.VC_PERIOD,
            NativeKeyEvent.VC_SLASH,
            NativeKeyEvent.VC_UNDERSCORE,
            NativeKeyEvent.VC_YEN,
            NativeKeyEvent.VC_SEPARATOR
    );

    private static final Set<Integer> EDITING_NON_PRINTABLE_KEY_CODES = Set.of(
            NativeKeyEvent.VC_BACKSPACE,
            NativeKeyEvent.VC_DELETE,
            NativeKeyEvent.VC_ENTER,
            NativeKeyEvent.VC_TAB
    );

    private KeyFilter() {
    }

    public static KeyEventKind classify(NativeKeyEvent event) {
        if (event == null) {
            return KeyEventKind.IGNORED;
        }
        return classify(event.getKeyCode(), event.getModifiers());
    }

    public static KeyEventKind classify(int keyCode, int modifiers) {
        if (EDITING_NON_PRINTABLE_KEY_CODES.contains(keyCode)) {
            if (hasAnyCommandModifier(modifiers)) {
                return KeyEventKind.IGNORED;
            }
            return KeyEventKind.EDITING_NON_PRINTABLE;
        }

        if (!PRINTABLE_KEY_CODES.contains(keyCode)) {
            return KeyEventKind.IGNORED;
        }

        if (hasDisqualifyingShortcutModifiers(modifiers)) {
            return KeyEventKind.IGNORED;
        }

        return KeyEventKind.PRINTABLE_CHAR;
    }

    private static boolean hasAnyCommandModifier(int modifiers) {
        return (modifiers & (NativeInputEvent.CTRL_MASK | NativeInputEvent.ALT_MASK | NativeInputEvent.META_MASK)) != 0;
    }

    private static boolean hasDisqualifyingShortcutModifiers(int modifiers) {
        boolean hasMeta = (modifiers & NativeInputEvent.META_MASK) != 0;
        boolean hasLeftAlt = (modifiers & NativeInputEvent.ALT_L_MASK) != 0;
        boolean hasRightCtrl = (modifiers & NativeInputEvent.CTRL_R_MASK) != 0;
        boolean hasLeftCtrl = (modifiers & NativeInputEvent.CTRL_L_MASK) != 0;
        boolean hasRightAlt = (modifiers & NativeInputEvent.ALT_R_MASK) != 0;

        if (hasMeta || hasLeftAlt || hasRightCtrl) {
            return true;
        }
        // Windows AltGr generates ALT_R_MASK (often paired with CTRL_L_MASK).
        return hasLeftCtrl && !hasRightAlt;
    }
}
