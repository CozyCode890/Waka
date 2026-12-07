package waka.core.settings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import waka.core.WakaPaths;
import waka.core.json.Json;

/**
 * Loads and atomically saves {@link AppSettings} to {@code settings.json} inside a configuration
 * directory.
 *
 * <p>Malformed JSON never crashes startup: {@link #load()} falls back to
 * {@link AppSettings#defaults()} and exposes any recorded errors with 1-based line and column
 * positions via {@link #lastErrors()}. Writes go through a sibling {@code .tmp} file and replace
 * the target file atomically where supported.
 */
public final class SettingsStore {

    /**
     * Error encountered while reading or validating {@code settings.json}.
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
    }

    private final Path configDir;
    private final Path settingsFile;
    private List<LoadError> lastErrors = List.of();

    public SettingsStore(Path configDir) {
        this.configDir = Objects.requireNonNull(configDir, "configDir");
        this.settingsFile = WakaPaths.settingsFile(configDir);
    }

    /** Returns the {@code settings.json} path managed by this store. */
    public Path file() {
        return settingsFile;
    }

    /**
     * Loads settings from {@code settings.json}, returning {@link AppSettings#defaults()} when the
     * file is missing or cannot be parsed.
     */
    public AppSettings load() {
        List<LoadError> errors = new ArrayList<>();
        if (!Files.exists(settingsFile)) {
            this.lastErrors = List.of();
            return AppSettings.defaults();
        }

        String content;
        try {
            content = Files.readString(settingsFile, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            errors.add(new LoadError(1, 1, "Failed to read settings file: " + ex.getMessage()));
            this.lastErrors = List.copyOf(errors);
            return AppSettings.defaults();
        }

        Json.Value root;
        try {
            root = Json.parse(content);
        } catch (Json.JsonException ex) {
            errors.add(new LoadError(ex.line(), ex.column(), ex.getMessage()));
            this.lastErrors = List.copyOf(errors);
            return AppSettings.defaults();
        }

        if (!(root instanceof Json.Obj obj)) {
            errors.add(new LoadError(1, 1, "Expected a JSON object in settings.json"));
            this.lastErrors = List.copyOf(errors);
            return AppSettings.defaults();
        }

        AppSettings defaults = AppSettings.defaults();
        String theme = readString(obj, "theme", defaults.theme(), errors);
        String accent = readString(obj, "accent", defaults.accent(), errors);
        String railSide = readString(obj, "railSide", defaults.railSide(), errors);
        boolean micaEnabled = readBool(obj, "micaEnabled", defaults.micaEnabled(), errors);
        boolean sidePanelOpen = readBool(obj, "sidePanelOpen", defaults.sidePanelOpen(), errors);
        boolean bottomPanelOpen = readBool(obj, "bottomPanelOpen", defaults.bottomPanelOpen(), errors);
        double sidePanelWidth = readPositiveDouble(
                obj, "sidePanelWidth", defaults.sidePanelWidth(), errors);
        double bottomPanelHeight = readPositiveDouble(
                obj, "bottomPanelHeight", defaults.bottomPanelHeight(), errors);
        boolean checkForUpdates = readBool(
                obj, "checkForUpdates", defaults.checkForUpdates(), errors);

        this.lastErrors = List.copyOf(errors);
        return new AppSettings(
                theme,
                accent,
                railSide,
                micaEnabled,
                sidePanelOpen,
                bottomPanelOpen,
                sidePanelWidth,
                bottomPanelHeight,
                checkForUpdates);
    }

    /** Returns any errors recorded during the most recent {@link #load()} call. */
    public List<LoadError> lastErrors() {
        return lastErrors;
    }

    /**
     * Atomically writes {@code settings} to {@code settings.json} via a temporary sibling file.
     *
     * @throws NullPointerException if {@code settings} is null
     * @throws UncheckedIOException if writing or moving the file fails
     */
    public void save(AppSettings settings) {
        Objects.requireNonNull(settings, "settings");
        Map<String, Json.Value> entries = new LinkedHashMap<>();
        entries.put("theme", new Json.Str(settings.theme()));
        entries.put("accent", new Json.Str(settings.accent()));
        entries.put("railSide", new Json.Str(settings.railSide()));
        entries.put("micaEnabled", new Json.Bool(settings.micaEnabled()));
        entries.put("sidePanelOpen", new Json.Bool(settings.sidePanelOpen()));
        entries.put("bottomPanelOpen", new Json.Bool(settings.bottomPanelOpen()));
        entries.put("sidePanelWidth", new Json.Num(settings.sidePanelWidth()));
        entries.put("bottomPanelHeight", new Json.Num(settings.bottomPanelHeight()));
        entries.put("checkForUpdates", new Json.Bool(settings.checkForUpdates()));

        String serialized = Json.stringify(new Json.Obj(entries), true) + "\n";

        Path tempFile = null;
        try {
            Files.createDirectories(configDir);
            tempFile = Files.createTempFile(configDir, "settings.", ".tmp");
            Files.writeString(tempFile, serialized, StandardCharsets.UTF_8);
            try {
                Files.move(
                        tempFile,
                        settingsFile,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(tempFile, settingsFile, StandardCopyOption.REPLACE_EXISTING);
            }
            this.lastErrors = List.of();
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to save settings to " + settingsFile, ex);
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                    // Best-effort cleanup of temp file after a failed write.
                }
            }
        }
    }

    private static String readString(
            Json.Obj obj, String key, String fallback, List<LoadError> errors) {
        Optional<Json.Value> raw = obj.find(key);
        if (raw.isEmpty()) {
            return fallback;
        }
        if (raw.get() instanceof Json.Str(var value) && !value.isBlank()) {
            return value.trim();
        }
        errors.add(new LoadError(1, 1, "Invalid string value for setting '" + key + "'"));
        return fallback;
    }

    private static boolean readBool(
            Json.Obj obj, String key, boolean fallback, List<LoadError> errors) {
        Optional<Json.Value> raw = obj.find(key);
        if (raw.isEmpty()) {
            return fallback;
        }
        if (raw.get() instanceof Json.Bool(var value)) {
            return value;
        }
        errors.add(new LoadError(1, 1, "Invalid boolean value for setting '" + key + "'"));
        return fallback;
    }

    private static double readPositiveDouble(
            Json.Obj obj, String key, double fallback, List<LoadError> errors) {
        Optional<Json.Value> raw = obj.find(key);
        if (raw.isEmpty()) {
            return fallback;
        }
        if (raw.get() instanceof Json.Num(var value) && Double.isFinite(value) && value > 0) {
            return value;
        }
        errors.add(new LoadError(1, 1, "Invalid positive number for setting '" + key + "'"));
        return fallback;
    }
}
