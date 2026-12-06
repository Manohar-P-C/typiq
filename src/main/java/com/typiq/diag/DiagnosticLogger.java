package com.typiq.diag;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Privacy-preserving structured diagnostic logger for the keyboard-event pipeline.
 * Disabled by default; enabled via {@code -Dtypiq.debug=true} or {@code --debug}.
 * Never logs characters, key text, typed strings, or window titles.
 */
public final class DiagnosticLogger {
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault());
    private static final AtomicBoolean ENABLED =
            new AtomicBoolean(Boolean.parseBoolean(System.getProperty("typiq.debug", "false")));

    private DiagnosticLogger() {
    }

    public static void setEnabled(boolean enabled) {
        ENABLED.set(enabled);
    }

    public static boolean isEnabled() {
        return ENABLED.get();
    }

    public static void log(String eventName, String fields) {
        if (!ENABLED.get()) {
            return;
        }
        String ts = TIME_FMT.format(Instant.now());
        System.err.println("[TYPIQ_DIAG " + ts + "][" + Thread.currentThread().getName() + "] "
                + eventName + ": " + fields);
    }
}
