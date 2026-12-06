package waka.core.keymap;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeymapTest {

    @Test
    void parsesNormalizesAndFormatsKeyChords() {
        KeyChord fromLower = KeyChord.parse("ctrl+shift+p");
        KeyChord fromMixed = KeyChord.parse("Shift + Control + P");
        assertEquals(fromLower, fromMixed);
        assertEquals("ctrl+shift+p", fromLower.toSpec());
        assertEquals("Ctrl+Shift+P", fromLower.displayLabel());

        KeyChord plusChord = KeyChord.parse("ctrl++");
        assertEquals(new KeyChord(true, false, false, "+"), plusChord);
        assertEquals("ctrl++", plusChord.toSpec());
        assertEquals("Ctrl++", plusChord.displayLabel());

        KeyChord escChord = KeyChord.parse("esc");
        assertEquals("escape", escChord.key());
        assertEquals("Esc", escChord.displayLabel());

        assertThrows(IllegalArgumentException.class, () -> KeyChord.parse(""));
        assertThrows(IllegalArgumentException.class, () -> KeyChord.parse("ctrl+"));
        assertThrows(IllegalArgumentException.class, () -> KeyChord.parse("ctrl+ctrl+b"));
        assertThrows(IllegalArgumentException.class, () -> KeyChord.parse("ctrl"));
        assertThrows(IllegalArgumentException.class, () -> KeyChord.parse("meta+b"));
    }

    @Test
    void loadsBundledDefaultsWhenUserFileDoesNotExist(@TempDir Path configDir) {
        Keymap keymap = Keymap.load(configDir);

        assertFalse(keymap.hasErrors());
        assertEquals(
                Optional.of("view.toggleSidePanel"),
                keymap.resolveCommand(KeyChord.parse("ctrl+b")));
        assertEquals(
                Optional.of("view.toggleBottomPanel"),
                keymap.resolveCommand(KeyChord.parse("ctrl+j")));
        assertEquals(
                Optional.of("view.commandPalette"),
                keymap.resolveCommand(KeyChord.parse("ctrl+shift+p")));
        assertEquals(
                Optional.of("app.settings"),
                keymap.resolveCommand(KeyChord.parse("ctrl+,")));
        assertEquals(
                Optional.of(KeyChord.parse("ctrl+b")),
                keymap.bindingFor("view.toggleSidePanel"));
    }

    @Test
    void unbindsDefaultBindingWithMinusPrefixAndAddsNewBindings(@TempDir Path configDir)
            throws IOException {
        String userJson = """
                [
                  { "key": "ctrl+b", "command": "-view.toggleSidePanel" },
                  { "key": "ctrl+alt+r", "command": "view.toggleRailSide" }
                ]
                """;
        Files.writeString(configDir.resolve("keymap.json"), userJson, StandardCharsets.UTF_8);

        Keymap keymap = Keymap.load(configDir);

        assertFalse(keymap.hasErrors());
        assertTrue(keymap.resolveCommand(KeyChord.parse("ctrl+b")).isEmpty());
        assertTrue(keymap.bindingFor("view.toggleSidePanel").isEmpty());

        assertEquals(
                Optional.of("view.toggleRailSide"),
                keymap.resolveCommand(KeyChord.parse("ctrl+alt+r")));
        assertEquals(
                Optional.of(KeyChord.parse("ctrl+alt+r")),
                keymap.bindingFor("view.toggleRailSide"));

        assertEquals(
                Optional.of("view.toggleBottomPanel"),
                keymap.resolveCommand(KeyChord.parse("ctrl+j")));
        assertTrue(keymap.effectiveBindings().stream()
                .noneMatch(b -> b.command().contains("view.toggleSidePanel")));
    }

    @Test
    void overridesExistingChordAndRebindsCommand(@TempDir Path configDir) throws IOException {
        String userJson = """
                [
                  { "key": "ctrl+b", "command": "-view.toggleSidePanel" },
                  { "key": "ctrl+k", "command": "view.toggleSidePanel" },
                  { "key": "ctrl+j", "command": "view.toggleRailSide" }
                ]
                """;
        Files.writeString(configDir.resolve("keymap.json"), userJson, StandardCharsets.UTF_8);

        Keymap keymap = Keymap.load(configDir);

        assertFalse(keymap.hasErrors());
        assertTrue(keymap.resolveCommand(KeyChord.parse("ctrl+b")).isEmpty());
        assertEquals(
                Optional.of("view.toggleSidePanel"),
                keymap.resolveCommand(KeyChord.parse("ctrl+k")));
        assertEquals(
                Optional.of(KeyChord.parse("ctrl+k")),
                keymap.bindingFor("view.toggleSidePanel"));
        assertEquals(
                Optional.of("view.toggleRailSide"),
                keymap.resolveCommand(KeyChord.parse("ctrl+j")));
        assertTrue(keymap.bindingFor("view.toggleBottomPanel").isEmpty());
    }

    @Test
    void malformedJsonReturnsLineColumnErrorAndPreservesDefaults(@TempDir Path configDir)
            throws IOException {
        String brokenJson = """
                [
                  { "key": "ctrl+b", "command": "-view.toggleSidePanel" },
                  { "key": "f1", "command": }
                ]
                """;
        Files.writeString(configDir.resolve("keymap.json"), brokenJson, StandardCharsets.UTF_8);

        Keymap keymap = Keymap.load(configDir);

        assertTrue(keymap.hasErrors());
        assertEquals(1, keymap.errors().size());
        Keymap.LoadError error = keymap.errors().getFirst();
        assertEquals(3, error.line());
        assertEquals(29, error.column());

        // Syntax error keeps the bundled defaults active without partial unbinding.
        assertEquals(
                Optional.of("view.toggleSidePanel"),
                keymap.resolveCommand(KeyChord.parse("ctrl+b")));
        assertEquals(
                Optional.of("view.toggleBottomPanel"),
                keymap.resolveCommand(KeyChord.parse("ctrl+j")));
    }

    @Test
    void invalidEntryReportsLineAndColumnWithoutDroppingValidEntries(@TempDir Path configDir)
            throws IOException {
        String invalidEntryJson = """
                [
                  { "key": "ctrl+alt+r", "command": "view.toggleRailSide" },
                  { "key": "ctrl+", "command": "view.commandPalette" }
                ]
                """;
        Files.writeString(configDir.resolve("keymap.json"), invalidEntryJson, StandardCharsets.UTF_8);

        Keymap keymap = Keymap.load(configDir);

        assertTrue(keymap.hasErrors());
        assertEquals(1, keymap.errors().size());
        Keymap.LoadError error = keymap.errors().getFirst();
        assertEquals(3, error.line());
        assertEquals(3, error.column());

        assertEquals(
                Optional.of("view.toggleRailSide"),
                keymap.resolveCommand(KeyChord.parse("ctrl+alt+r")));
        assertEquals(
                Optional.of("view.commandPalette"),
                keymap.resolveCommand(KeyChord.parse("ctrl+shift+p")));
    }

    @Test
    void nonArrayRootReportsLineAndColumnAndPreservesDefaults(@TempDir Path configDir)
            throws IOException {
        Files.writeString(
                configDir.resolve("keymap.json"),
                "\n  { \"key\": \"ctrl+b\" }",
                StandardCharsets.UTF_8);

        Keymap keymap = Keymap.load(configDir);

        assertTrue(keymap.hasErrors());
        Keymap.LoadError error = keymap.errors().getFirst();
        assertEquals(2, error.line());
        assertEquals(3, error.column());
        assertEquals(
                Optional.of("view.toggleSidePanel"),
                keymap.resolveCommand(KeyChord.parse("ctrl+b")));
    }
}
