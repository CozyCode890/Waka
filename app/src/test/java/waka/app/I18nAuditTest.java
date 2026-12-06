package waka.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import waka.core.i18n.Strings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S01-T26 i18n audit:
 * <ul>
 *   <li>No duplicate keys and no blank values in {@code strings.properties}.</li>
 *   <li>Every key referenced in {@code app} and {@code core} exists in {@code strings.properties}.</li>
 *   <li>Every key defined in {@code strings.properties} is referenced in code (no dead keys).</li>
 *   <li>No hardcoded UI string literals remain in {@code app/src/main/java}.</li>
 * </ul>
 */
class I18nAuditTest {

    private static final Pattern STRINGS_CALL =
            Pattern.compile("Strings\\.(?:get|format)\\(\\s*\"([^\"]+)\"");
    private static final Pattern COMMAND_DESCRIPTOR =
            Pattern.compile("new\\s+CommandDescriptor\\(\\s*\"[^\"]+\"\\s*,\\s*\"([^\"]+)\"\\s*,\\s*\"([^\"]+)\"\\s*\\)");
    private static final Pattern ENUM_WITH_KEY =
            Pattern.compile("[A-Z_]+\\([^)]*\"([a-zA-Z0-9_.-]+\\.[a-zA-Z0-9_.-]+)\"\\s*\\)");
    private static final Pattern SETTING_CARD =
            Pattern.compile("createSettingCard\\(\\s*\"([^\"]+)\"\\s*,\\s*\"([^\"]+)\"");
    private static final Pattern EMPTY_STATE =
            Pattern.compile("createEmptyState\\([^,]+,\\s*\"([^\"]+)\"\\s*,\\s*\"([^\"]+)\"");
    private static final Pattern HARDCODED_UI_CTOR = Pattern.compile(
            "new\\s+(?:Label|Button|ToggleButton|CheckBox|RadioButton|Tooltip|TextField|TextArea|MenuItem|Tab)"
                    + "\\s*\\(\\s*\"([^\"]+)\"");
    private static final Pattern HARDCODED_UI_SETTER = Pattern.compile(
            "\\.(?:setText|setPromptText|setAccessibleText)\\s*\\(\\s*\"([^\"]+)\"");
    private static final Pattern HARDCODED_HOSTED_PANEL = Pattern.compile(
            "new\\s+HostedPanel\\s*\\(\\s*\"[^\"]+\"\\s*,\\s*\"([^\"]+)\"");

    @Test
    @DisplayName("strings.properties has zero duplicate keys and zero blank values")
    void bundleHasNoDuplicateOrBlankKeys() throws IOException {
        Path bundlePath = resolveRepoRoot()
                .resolve("core/src/main/resources/waka/core/i18n/strings.properties");
        assertTrue(Files.isRegularFile(bundlePath), "Missing bundle file: " + bundlePath);

        List<String> lines = Files.readAllLines(bundlePath, StandardCharsets.UTF_8);
        Map<String, List<Integer>> seenLines = new LinkedHashMap<>();
        List<String> duplicates = new ArrayList<>();

        boolean continued = false;
        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            if (continued) {
                continued = endsWithUnescapedBackslash(raw);
                continue;
            }
            String trimmed = stripLeadingWhitespace(raw);
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) {
                continue;
            }
            String key = extractPropertyKey(trimmed);
            assertFalse(key.isEmpty(), "Empty property key at line " + (i + 1));

            seenLines.computeIfAbsent(key, ignored -> new ArrayList<>()).add(i + 1);
            if (seenLines.get(key).size() > 1) {
                duplicates.add(key + " (lines " + seenLines.get(key) + ")");
            }
            continued = endsWithUnescapedBackslash(raw);
        }

        assertTrue(duplicates.isEmpty(), "Duplicate keys in strings.properties: " + duplicates);
        assertEquals(seenLines.keySet(), Strings.keys(),
                "Strings.keys() must match keys parsed from strings.properties");

        for (String key : Strings.keys()) {
            assertFalse(Strings.get(key).isBlank(), "Blank value for key: " + key);
        }
    }

    @Test
    @DisplayName("every key referenced in code exists in strings.properties and no key is unused")
    void allReferencedKeysExistAndNoUnusedKeysRemain() throws IOException {
        Path repoRoot = resolveRepoRoot();
        Set<String> referenced = new LinkedHashSet<>();

        for (Path sourceDir : List.of(
                repoRoot.resolve("app/src/main/java"),
                repoRoot.resolve("core/src/main/java"))) {
            for (Path javaFile : listJavaFiles(sourceDir)) {
                String source = stripComments(Files.readString(javaFile, StandardCharsets.UTF_8));
                collectPattern(STRINGS_CALL, source, 1, referenced);
                collectPattern(COMMAND_DESCRIPTOR, source, 1, referenced);
                collectPattern(COMMAND_DESCRIPTOR, source, 2, referenced);
                collectPattern(ENUM_WITH_KEY, source, 1, referenced);
                collectPattern(SETTING_CARD, source, 1, referenced);
                collectPattern(SETTING_CARD, source, 2, referenced);
                collectPattern(EMPTY_STATE, source, 1, referenced);
                collectPattern(EMPTY_STATE, source, 2, referenced);
            }
        }

        // SidePanel dynamically composes "<prefix>.{title,emptyTitle,emptyBody}" per RailMode.
        for (String prefix : List.of(
                "sidePanel.datasets",
                "sidePanel.search",
                "sidePanel.runs",
                "sidePanel.packages",
                "sidePanel.settings")) {
            referenced.add(prefix + ".title");
            referenced.add(prefix + ".emptyTitle");
            referenced.add(prefix + ".emptyBody");
        }

        // SettingsView toggles between settings.mica.on and settings.mica.off dynamically.
        referenced.add("settings.mica.on");
        referenced.add("settings.mica.off");

        Set<String> bundleKeys = Strings.keys();

        Set<String> missing = new LinkedHashSet<>(referenced);
        missing.removeAll(bundleKeys);
        assertTrue(missing.isEmpty(), "Keys used in code but missing from strings.properties: " + missing);

        Set<String> unused = new LinkedHashSet<>(bundleKeys);
        unused.removeAll(referenced);
        assertTrue(unused.isEmpty(), "Unused keys in strings.properties: " + unused);
    }

    @Test
    @DisplayName("app/src/main/java contains no hardcoded UI string literals")
    void appSourceHasNoHardcodedUiStrings() throws IOException {
        Path appMain = resolveRepoRoot().resolve("app/src/main/java");
        List<String> violations = new ArrayList<>();

        for (Path javaFile : listJavaFiles(appMain)) {
            String source = stripComments(Files.readString(javaFile, StandardCharsets.UTF_8));
            String relative = appMain.relativize(javaFile).toString().replace('\\', '/');
            checkHardcoded(HARDCODED_UI_CTOR, source, relative, violations);
            checkHardcoded(HARDCODED_UI_SETTER, source, relative, violations);
            checkHardcoded(HARDCODED_HOSTED_PANEL, source, relative, violations);
        }

        assertTrue(violations.isEmpty(),
                "Hardcoded UI strings found in app/src/main/java: " + violations);
    }

    private static void checkHardcoded(
            Pattern pattern, String source, String relativePath, List<String> violations) {
        Matcher matcher = pattern.matcher(source);
        while (matcher.find()) {
            String literal = matcher.group(1);
            if (!literal.isBlank()) {
                violations.add(relativePath + ": \"" + literal + "\"");
            }
        }
    }

    private static void collectPattern(
            Pattern pattern, String source, int group, Set<String> target) {
        Matcher matcher = pattern.matcher(source);
        while (matcher.find()) {
            target.add(matcher.group(group));
        }
    }

    private static List<Path> listJavaFiles(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".java"))
                    .sorted()
                    .toList();
        }
    }

    private static Path resolveRepoRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.isDirectory(cwd.resolve("core/src/main/resources"))) {
            return cwd;
        }
        Path parent = cwd.getParent();
        if (parent != null && Files.isDirectory(parent.resolve("core/src/main/resources"))) {
            return parent;
        }
        throw new IllegalStateException("Could not locate repository root from " + cwd);
    }

    private static String stripLeadingWhitespace(String s) {
        int i = 0;
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return s.substring(i);
    }

    private static boolean endsWithUnescapedBackslash(String line) {
        int backslashes = 0;
        for (int i = line.length() - 1; i >= 0 && line.charAt(i) == '\\'; i--) {
            backslashes++;
        }
        return (backslashes % 2) == 1;
    }

    private static String extractPropertyKey(String trimmedLine) {
        StringBuilder key = new StringBuilder();
        boolean escaped = false;
        for (int i = 0; i < trimmedLine.length(); i++) {
            char c = trimmedLine.charAt(i);
            if (escaped) {
                key.append(c);
                escaped = false;
                continue;
            }
            if (c == '\\') {
                escaped = true;
                continue;
            }
            if (c == '=' || c == ':' || Character.isWhitespace(c)) {
                break;
            }
            key.append(c);
        }
        return key.toString();
    }

    private static String stripComments(String javaSource) {
        StringBuilder out = new StringBuilder(javaSource.length());
        int len = javaSource.length();
        boolean inString = false;
        boolean inChar = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;

        for (int i = 0; i < len; i++) {
            char c = javaSource.charAt(i);
            char next = i + 1 < len ? javaSource.charAt(i + 1) : '\0';

            if (inLineComment) {
                if (c == '\n') {
                    inLineComment = false;
                    out.append(c);
                }
                continue;
            }
            if (inBlockComment) {
                if (c == '*' && next == '/') {
                    inBlockComment = false;
                    i++;
                } else if (c == '\n') {
                    out.append(c);
                }
                continue;
            }
            if (inString) {
                out.append(c);
                if (c == '\\' && i + 1 < len) {
                    out.append(next);
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (inChar) {
                out.append(c);
                if (c == '\\' && i + 1 < len) {
                    out.append(next);
                    i++;
                } else if (c == '\'') {
                    inChar = false;
                }
                continue;
            }
            if (c == '/' && next == '/') {
                inLineComment = true;
                i++;
                continue;
            }
            if (c == '/' && next == '*') {
                inBlockComment = true;
                i++;
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '\'') {
                inChar = true;
            }
            out.append(c);
        }
        return out.toString();
    }
}
