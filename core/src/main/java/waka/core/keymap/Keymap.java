package waka.core.keymap;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import waka.core.WakaPaths;
import waka.core.json.Json;

/**
 * Resolves keyboard shortcuts from the bundled default keymap overlaid with user overrides in
 * {@code keymap.json}.
 *
 * <p>Supports VS Code-style unbinding via a leading {@code "-"} on the command name (for example
 * {@code {"key": "ctrl+b", "command": "-view.toggleSidePanel"}}). Malformed user keymap files
 * never crash the application: defaults remain active and syntax or structural errors are reported
 * with 1-based line and column coordinates.
 */
public final class Keymap {

    private static final String DEFAULT_RESOURCE = "/waka/core/keymap/default-keymap.json";

    /**
     * Error encountered while reading or validating a user keymap file.
     *
     * @param line 1-based line number
     * @param column 1-based column number
     * @param message human-readable description of the problem
     */
    public record LoadError(int line, int column, String message) {

        public LoadError {
            if (line < 1) {
                throw new IllegalArgumentException("line must be >= 1: " + line);
            }
            if (column < 1) {
                throw new IllegalArgumentException("column must be >= 1: " + column);
            }
            Objects.requireNonNull(message, "message");
        }

        @Override
        public String toString() {
            return "line " + line + ", column " + column + ": " + message;
        }
    }

    private record Position(int line, int column) {
    }

    private final List<KeyBinding> bindings;
    private final Map<KeyChord, String> byChord;
    private final List<LoadError> errors;

    private Keymap(Map<KeyChord, String> bindingsByChord, List<LoadError> errors) {
        List<KeyBinding> list = new ArrayList<>(bindingsByChord.size());
        for (Map.Entry<KeyChord, String> entry : bindingsByChord.entrySet()) {
            list.add(new KeyBinding(entry.getKey(), entry.getValue()));
        }
        this.bindings = List.copyOf(list);
        this.byChord = Map.copyOf(bindingsByChord);
        this.errors = List.copyOf(errors);
    }

    /** Loads only the bundled default keymap with no user overrides. */
    public static Keymap loadDefaults() {
        Map<KeyChord, String> bindings = loadDefaultBindings();
        return new Keymap(bindings, List.of());
    }

    /**
     * Loads the bundled default keymap and overlays {@code keymap.json} from {@code configDir} if
     * present.
     *
     * <p>Never throws on malformed user JSON; instead keeps defaults intact and records the
     * failures in {@link #errors()}.
     */
    public static Keymap load(Path configDir) {
        Objects.requireNonNull(configDir, "configDir");
        Map<KeyChord, String> effective = loadDefaultBindings();
        List<LoadError> errors = new ArrayList<>();

        Path userFile = WakaPaths.keymapFile(configDir);
        if (Files.exists(userFile)) {
            try {
                String content = Files.readString(userFile, StandardCharsets.UTF_8);
                applyUserOverlay(content, effective, errors);
            } catch (IOException ex) {
                errors.add(new LoadError(1, 1, "Failed to read keymap file: " + ex.getMessage()));
            }
        }
        return new Keymap(effective, errors);
    }

    /** Looks up the command bound to {@code chord}, if any. */
    public Optional<String> resolveCommand(KeyChord chord) {
        Objects.requireNonNull(chord, "chord");
        return Optional.ofNullable(byChord.get(chord));
    }

    /**
     * Looks up a chord bound to {@code commandId}, preferring the most recent user binding when a
     * command has multiple chords.
     */
    public Optional<KeyChord> bindingFor(String commandId) {
        Objects.requireNonNull(commandId, "commandId");
        for (int i = bindings.size() - 1; i >= 0; i--) {
            KeyBinding binding = bindings.get(i);
            if (binding.command().equals(commandId)) {
                return Optional.of(binding.chord());
            }
        }
        return Optional.empty();
    }

    /** Returns an unmodifiable snapshot of all effective bindings after overlay and unbinding. */
    public List<KeyBinding> effectiveBindings() {
        return bindings;
    }

    /** Returns any syntax or validation errors found in the user's {@code keymap.json}. */
    public List<LoadError> errors() {
        return errors;
    }

    /** Returns {@code true} if loading the user keymap produced one or more errors. */
    public boolean hasErrors() {
        return !errors.isEmpty();
    }

    private static Map<KeyChord, String> loadDefaultBindings() {
        String resourceText = readDefaultResource();
        Json.Value parsed = Json.parse(resourceText);
        if (!(parsed instanceof Json.Arr array)) {
            throw new IllegalStateException("Default keymap resource must be a JSON array");
        }
        Map<KeyChord, String> defaults = new LinkedHashMap<>();
        for (int i = 0; i < array.size(); i++) {
            int index = i; // lambdas below need an effectively final copy of the loop counter
            Json.Value element = array.get(index);
            if (!(element instanceof Json.Obj obj)) {
                throw new IllegalStateException("Default keymap entry " + index + " must be an object");
            }
            String keySpec = obj.getString("key").orElseThrow(
                    () -> new IllegalStateException("Default keymap entry " + index + " missing 'key'"));
            String command = obj.getString("command").orElseThrow(
                    () -> new IllegalStateException("Default keymap entry " + index + " missing 'command'"));
            KeyBinding binding = new KeyBinding(KeyChord.parse(keySpec), command);
            if (binding.isUnbind()) {
                throw new IllegalStateException("Default keymap must not contain unbind entries");
            }
            defaults.put(binding.chord(), binding.command());
        }
        return defaults;
    }

    private static String readDefaultResource() {
        try (InputStream stream = Keymap.class.getResourceAsStream(DEFAULT_RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("Missing resource: " + DEFAULT_RESOURCE);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read default keymap resource", ex);
        }
    }

    private static void applyUserOverlay(
            String content, Map<KeyChord, String> effective, List<LoadError> errors) {
        Json.Value root;
        try {
            root = Json.parse(content);
        } catch (Json.JsonException ex) {
            errors.add(new LoadError(ex.line(), ex.column(), ex.getMessage()));
            return;
        }

        if (!(root instanceof Json.Arr array)) {
            Position rootPos = findFirstNonWhitespace(content);
            errors.add(new LoadError(
                    rootPos.line(),
                    rootPos.column(),
                    "Expected a JSON array of key bindings in keymap.json"));
            return;
        }

        List<Position> elementPositions = findArrayElementPositions(content, array.size());
        for (int i = 0; i < array.size(); i++) {
            Position pos = i < elementPositions.size() ? elementPositions.get(i) : new Position(1, 1);
            if (!(array.get(i) instanceof Json.Obj obj)) {
                errors.add(new LoadError(
                        pos.line(), pos.column(), "Keymap entry at index " + i + " must be a JSON object"));
                continue;
            }
            Optional<String> keyOpt = obj.getString("key");
            if (keyOpt.isEmpty()) {
                errors.add(new LoadError(
                        pos.line(), pos.column(), "Keymap entry at index " + i + " must have a string 'key'"));
                continue;
            }
            Optional<String> commandOpt = obj.getString("command");
            if (commandOpt.isEmpty()) {
                errors.add(new LoadError(
                        pos.line(),
                        pos.column(),
                        "Keymap entry at index " + i + " must have a string 'command'"));
                continue;
            }

            KeyChord chord;
            try {
                chord = KeyChord.parse(keyOpt.get());
            } catch (IllegalArgumentException ex) {
                errors.add(new LoadError(pos.line(), pos.column(), ex.getMessage()));
                continue;
            }

            KeyBinding binding;
            try {
                binding = new KeyBinding(chord, commandOpt.get());
            } catch (IllegalArgumentException ex) {
                errors.add(new LoadError(pos.line(), pos.column(), ex.getMessage()));
                continue;
            }

            if (binding.isUnbind()) {
                String current = effective.get(binding.chord());
                if (binding.targetCommand().equals(current)) {
                    effective.remove(binding.chord());
                }
            } else {
                // Re-insert so overridden or newly added bindings sit at the end in recency order.
                effective.remove(binding.chord());
                effective.put(binding.chord(), binding.command());
            }
        }
    }

    private static Position findFirstNonWhitespace(String text) {
        int line = 1;
        int col = 1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                return new Position(line, col);
            }
            if (c == '\r') {
                if (i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                line++;
                col = 1;
            } else if (c == '\n') {
                line++;
                col = 1;
            } else {
                col++;
            }
        }
        return new Position(1, 1);
    }

    private static List<Position> findArrayElementPositions(String text, int expectedCount) {
        List<Position> positions = new ArrayList<>(expectedCount);
        int line = 1;
        int col = 1;
        boolean inString = false;
        boolean escaped = false;
        int depth = 0;
        boolean expectingElement = false;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                // Whitespace advances position tracking below without changing parser state.
            } else {
                if (depth == 1 && expectingElement && c != ']') {
                    positions.add(new Position(line, col));
                    expectingElement = false;
                }
                if (c == '"') {
                    inString = true;
                } else if (c == '[' || c == '{') {
                    depth++;
                    if (depth == 1 && c == '[') {
                        expectingElement = true;
                    }
                } else if (c == ']' || c == '}') {
                    depth--;
                    if (depth == 0) {
                        break;
                    }
                } else if (c == ',' && depth == 1) {
                    expectingElement = true;
                }
            }

            if (c == '\r') {
                if (i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                line++;
                col = 1;
            } else if (c == '\n') {
                line++;
                col = 1;
            } else {
                col++;
            }
        }
        return positions;
    }
}
