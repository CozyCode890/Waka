package waka.core.keymap;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * UI-toolkit-independent keyboard shortcut chord such as {@code ctrl+shift+p}.
 *
 * <p>Normalizes the primary key to canonical lowercase form so chords parsed from JSON or created
 * programmatically compare equal regardless of casing or modifier ordering.
 *
 * @param ctrl whether the Ctrl modifier is held
 * @param shift whether the Shift modifier is held
 * @param alt whether the Alt modifier is held
 * @param key normalized primary key name (for example {@code "b"}, {@code ","}, {@code "f1"})
 */
public record KeyChord(boolean ctrl, boolean shift, boolean alt, String key) {

    private static final Map<String, String> KEY_ALIASES = Map.of(
            "esc", "escape",
            "return", "enter",
            "del", "delete",
            "comma", ",",
            "plus", "+",
            "minus", "-");

    private static final Map<String, String> DISPLAY_NAMES = Map.ofEntries(
            Map.entry("escape", "Esc"),
            Map.entry("enter", "Enter"),
            Map.entry("tab", "Tab"),
            Map.entry("space", "Space"),
            Map.entry("backspace", "Backspace"),
            Map.entry("delete", "Delete"),
            Map.entry("insert", "Insert"),
            Map.entry("home", "Home"),
            Map.entry("end", "End"),
            Map.entry("pageup", "PageUp"),
            Map.entry("pagedown", "PageDown"),
            Map.entry("up", "Up"),
            Map.entry("down", "Down"),
            Map.entry("left", "Left"),
            Map.entry("right", "Right"));

    public KeyChord {
        Objects.requireNonNull(key, "key");
        key = normalizeKey(key);
    }

    /**
     * Parses a chord specification such as {@code "ctrl+b"} or {@code "Ctrl+Shift+P"}.
     *
     * @throws NullPointerException if {@code spec} is null
     * @throws IllegalArgumentException if {@code spec} is blank, has unknown modifiers, or omits a key
     */
    public static KeyChord parse(String spec) {
        Objects.requireNonNull(spec, "spec");
        String trimmed = spec.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Key chord spec must not be blank");
        }
        if (trimmed.equals("+")) {
            return new KeyChord(false, false, false, "+");
        }

        boolean ctrl = false;
        boolean shift = false;
        boolean alt = false;

        int index = 0;
        String rawKey = null;
        while (index <= trimmed.length()) {
            int plus = trimmed.indexOf('+', index);
            if (plus < 0) {
                rawKey = trimmed.substring(index).trim();
                break;
            }
            if (plus == trimmed.length() - 1) {
                if (index == plus) {
                    // Handles specs ending with a literal '+' key such as "ctrl++".
                    rawKey = "+";
                    break;
                }
                throw new IllegalArgumentException("Trailing '+' in key chord: " + spec);
            }

            String modifier = trimmed.substring(index, plus).trim().toLowerCase(Locale.ROOT);
            if (modifier.isEmpty()) {
                throw new IllegalArgumentException("Empty modifier in key chord: " + spec);
            }
            switch (modifier) {
                case "ctrl", "control" -> {
                    if (ctrl) {
                        throw new IllegalArgumentException("Duplicate modifier 'ctrl' in key chord: " + spec);
                    }
                    ctrl = true;
                }
                case "shift" -> {
                    if (shift) {
                        throw new IllegalArgumentException("Duplicate modifier 'shift' in key chord: " + spec);
                    }
                    shift = true;
                }
                case "alt" -> {
                    if (alt) {
                        throw new IllegalArgumentException("Duplicate modifier 'alt' in key chord: " + spec);
                    }
                    alt = true;
                }
                default -> throw new IllegalArgumentException(
                        "Unsupported modifier '" + modifier + "' in key chord: " + spec);
            }
            index = plus + 1;
        }

        if (rawKey == null || rawKey.isEmpty()) {
            throw new IllegalArgumentException("Missing key in key chord: " + spec);
        }
        String lower = rawKey.toLowerCase(Locale.ROOT);
        if (lower.equals("ctrl") || lower.equals("control") || lower.equals("shift") || lower.equals("alt")) {
            throw new IllegalArgumentException("Missing key after modifier in key chord: " + spec);
        }
        return new KeyChord(ctrl, shift, alt, rawKey);
    }

    /** Returns the canonical lowercase specification string (for example {@code "ctrl+shift+p"}). */
    public String toSpec() {
        List<String> parts = new ArrayList<>(4);
        if (ctrl) {
            parts.add("ctrl");
        }
        if (shift) {
            parts.add("shift");
        }
        if (alt) {
            parts.add("alt");
        }
        parts.add(key);
        return String.join("+", parts);
    }

    /** Returns a human-friendly shortcut label for UI surfaces (for example {@code "Ctrl+Shift+P"}). */
    public String displayLabel() {
        List<String> parts = new ArrayList<>(4);
        if (ctrl) {
            parts.add("Ctrl");
        }
        if (shift) {
            parts.add("Shift");
        }
        if (alt) {
            parts.add("Alt");
        }
        parts.add(formatDisplayKey(key));
        return String.join("+", parts);
    }

    private static String normalizeKey(String rawKey) {
        String trimmed = rawKey.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Key must not be blank");
        }
        if (trimmed.length() > 1 && trimmed.indexOf('+') >= 0) {
            throw new IllegalArgumentException("Key name must not contain '+': " + rawKey);
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isWhitespace(trimmed.charAt(i))) {
                throw new IllegalArgumentException("Key name must not contain whitespace: " + rawKey);
            }
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        return KEY_ALIASES.getOrDefault(lower, lower);
    }

    private static String formatDisplayKey(String normalizedKey) {
        String known = DISPLAY_NAMES.get(normalizedKey);
        if (known != null) {
            return known;
        }
        if (normalizedKey.length() == 1) {
            char c = normalizedKey.charAt(0);
            if (c >= 'a' && c <= 'z') {
                return String.valueOf(Character.toUpperCase(c));
            }
            return normalizedKey;
        }
        if (normalizedKey.startsWith("f") && isAllDigits(normalizedKey.substring(1))) {
            return "F" + normalizedKey.substring(1);
        }
        char first = normalizedKey.charAt(0);
        if (Character.isLetter(first)) {
            return Character.toUpperCase(first) + normalizedKey.substring(1);
        }
        return normalizedKey;
    }

    private static boolean isAllDigits(String text) {
        if (text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }
}
