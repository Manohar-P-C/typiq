package com.typiq.update;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal strict JSON parser for GitHub Releases API payloads so Typiq keeps
 * zero third-party serialization dependencies.
 */
final class MiniJsonParser {
    private static final int MAX_DEPTH = 32;

    private final String input;
    private int index;

    private MiniJsonParser(String input) {
        this.input = input == null ? "" : input;
    }

    static Object parse(String json) {
        MiniJsonParser parser = new MiniJsonParser(json);
        parser.skipWhitespace();
        Object value = parser.readValue(0);
        parser.skipWhitespace();
        if (parser.index != parser.input.length()) {
            throw new IllegalArgumentException("Unexpected trailing JSON content at index " + parser.index);
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> asObject(Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    static List<Object> asArray(Object value) {
        if (value instanceof List<?> list) {
            return (List<Object>) list;
        }
        return null;
    }

    static String asString(Object value) {
        return value instanceof String s ? s : null;
    }

    static boolean asBoolean(Object value, boolean fallback) {
        return value instanceof Boolean b ? b : fallback;
    }

    private Object readValue(int depth) {
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("JSON nesting depth exceeded.");
        }
        skipWhitespace();
        if (index >= input.length()) {
            throw new IllegalArgumentException("Unexpected end of JSON input.");
        }
        char ch = input.charAt(index);
        return switch (ch) {
            case '{' -> readObject(depth + 1);
            case '[' -> readArray(depth + 1);
            case '"' -> readString();
            case 't', 'f' -> readBoolean();
            case 'n' -> readNull();
            default -> {
                if (ch == '-' || Character.isDigit(ch)) {
                    yield readNumber();
                }
                throw new IllegalArgumentException("Unexpected JSON character '" + ch + "' at index " + index);
            }
        };
    }

    private Map<String, Object> readObject(int depth) {
        expect('{');
        Map<String, Object> map = new LinkedHashMap<>();
        skipWhitespace();
        if (peek('}')) {
            index++;
            return map;
        }
        while (true) {
            skipWhitespace();
            String key = readString();
            skipWhitespace();
            expect(':');
            Object value = readValue(depth);
            map.put(key, value);
            skipWhitespace();
            if (peek('}')) {
                index++;
                return map;
            }
            expect(',');
        }
    }

    private List<Object> readArray(int depth) {
        expect('[');
        List<Object> list = new ArrayList<>();
        skipWhitespace();
        if (peek(']')) {
            index++;
            return list;
        }
        while (true) {
            list.add(readValue(depth));
            skipWhitespace();
            if (peek(']')) {
                index++;
                return list;
            }
            expect(',');
        }
    }

    private String readString() {
        expect('"');
        StringBuilder sb = new StringBuilder();
        while (index < input.length()) {
            char ch = input.charAt(index++);
            if (ch == '"') {
                return sb.toString();
            }
            if (ch == '\\') {
                if (index >= input.length()) {
                    throw new IllegalArgumentException("Unterminated JSON escape sequence.");
                }
                char esc = input.charAt(index++);
                switch (esc) {
                    case '"', '\\', '/' -> sb.append(esc);
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> sb.append(readUnicodeEscape());
                    default -> throw new IllegalArgumentException("Invalid JSON escape '\\" + esc + "'.");
                }
            } else {
                sb.append(ch);
            }
        }
        throw new IllegalArgumentException("Unterminated JSON string.");
    }

    private char readUnicodeEscape() {
        if (index + 4 > input.length()) {
            throw new IllegalArgumentException("Incomplete unicode escape.");
        }
        String hex = input.substring(index, index + 4);
        index += 4;
        try {
            return (char) Integer.parseInt(hex, 16);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid unicode escape: \\u" + hex, ex);
        }
    }

    private Boolean readBoolean() {
        if (input.startsWith("true", index)) {
            index += 4;
            return Boolean.TRUE;
        }
        if (input.startsWith("false", index)) {
            index += 5;
            return Boolean.FALSE;
        }
        throw new IllegalArgumentException("Invalid boolean literal at index " + index);
    }

    private Object readNull() {
        if (input.startsWith("null", index)) {
            index += 4;
            return null;
        }
        throw new IllegalArgumentException("Invalid null literal at index " + index);
    }

    private Number readNumber() {
        int start = index;
        if (peek('-')) {
            index++;
        }
        boolean hasDigits = false;
        while (index < input.length() && Character.isDigit(input.charAt(index))) {
            index++;
            hasDigits = true;
        }
        if (!hasDigits) {
            throw new IllegalArgumentException("Invalid JSON number at index " + start);
        }
        boolean isFloat = false;
        if (peek('.')) {
            isFloat = true;
            index++;
            while (index < input.length() && Character.isDigit(input.charAt(index))) {
                index++;
            }
        }
        if (peek('e') || peek('E')) {
            isFloat = true;
            index++;
            if (peek('+') || peek('-')) {
                index++;
            }
            while (index < input.length() && Character.isDigit(input.charAt(index))) {
                index++;
            }
        }
        String raw = input.substring(start, index);
        return isFloat ? Double.parseDouble(raw) : Long.parseLong(raw);
    }

    private void skipWhitespace() {
        while (index < input.length()) {
            char ch = input.charAt(index);
            if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r') {
                index++;
            } else {
                break;
            }
        }
    }

    private boolean peek(char expected) {
        return index < input.length() && input.charAt(index) == expected;
    }

    private void expect(char expected) {
        if (index >= input.length() || input.charAt(index) != expected) {
            throw new IllegalArgumentException("Expected '" + expected + "' at index " + index);
        }
        index++;
    }
}
