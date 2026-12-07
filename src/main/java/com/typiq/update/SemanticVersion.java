package com.typiq.update;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Comparable semantic version parser supporting tags such as {@code v0.2.0}
 * and pre-release suffixes such as {@code 0.3.0-rc.1}.
 */
public record SemanticVersion(
        int major,
        int minor,
        int patch,
        String preRelease
) implements Comparable<SemanticVersion> {

    private static final Pattern VERSION_PATTERN = Pattern.compile(
            "^[vV]?(\\d+)\\.(\\d+)(?:\\.(\\d+))?(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?$"
    );

    public SemanticVersion {
        if (major < 0 || minor < 0 || patch < 0) {
            throw new IllegalArgumentException("Version numbers must be non-negative.");
        }
        preRelease = preRelease == null ? "" : preRelease.trim();
    }

    public static Optional<SemanticVersion> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }
        Matcher matcher = VERSION_PATTERN.matcher(trimmed);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        try {
            int major = Integer.parseInt(matcher.group(1));
            int minor = Integer.parseInt(matcher.group(2));
            int patch = matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3));
            String pre = matcher.group(4) == null ? "" : matcher.group(4);
            return Optional.of(new SemanticVersion(major, minor, patch, pre));
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
    }

    public boolean isNewerThan(SemanticVersion other) {
        Objects.requireNonNull(other, "other");
        return compareTo(other) > 0;
    }

    public String normalized() {
        String base = major + "." + minor + "." + patch;
        return preRelease.isEmpty() ? base : base + "-" + preRelease;
    }

    @Override
    public int compareTo(SemanticVersion other) {
        int cmp = Integer.compare(major, other.major);
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(minor, other.minor);
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(patch, other.patch);
        if (cmp != 0) {
            return cmp;
        }
        if (preRelease.isEmpty() && other.preRelease.isEmpty()) {
            return 0;
        }
        if (preRelease.isEmpty()) {
            return 1;
        }
        if (other.preRelease.isEmpty()) {
            return -1;
        }
        return comparePreRelease(preRelease, other.preRelease);
    }

    private static int comparePreRelease(String left, String right) {
        String[] leftParts = left.split("\\.");
        String[] rightParts = right.split("\\.");
        int len = Math.max(leftParts.length, rightParts.length);
        for (int i = 0; i < len; i++) {
            if (i >= leftParts.length) {
                return -1;
            }
            if (i >= rightParts.length) {
                return 1;
            }
            String a = leftParts[i];
            String b = rightParts[i];
            boolean aNum = isDigits(a);
            boolean bNum = isDigits(b);
            int cmp;
            if (aNum && bNum) {
                cmp = compareNumericIdentifiers(a, b);
            } else if (aNum) {
                cmp = -1;
            } else if (bNum) {
                cmp = 1;
            } else {
                cmp = a.compareTo(b);
            }
            if (cmp != 0) {
                return cmp;
            }
        }
        return 0;
    }

    private static int compareNumericIdentifiers(String a, String b) {
        try {
            return Long.compare(Long.parseLong(a), Long.parseLong(b));
        } catch (NumberFormatException ex) {
            return a.compareTo(b);
        }
    }

    private static boolean isDigits(String value) {
        if (value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
