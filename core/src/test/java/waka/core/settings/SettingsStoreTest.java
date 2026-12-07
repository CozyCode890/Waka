package waka.core.settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsStoreTest {

    @Test
    void returnsDefaultsWhenSettingsFileDoesNotExist(@TempDir Path configDir) {
        SettingsStore store = new SettingsStore(configDir);

        AppSettings loaded = store.load();

        assertEquals(AppSettings.defaults(), loaded);
        assertTrue(store.lastErrors().isEmpty());
        assertFalse(Files.exists(store.file()));
    }

    @Test
    void savesAndReloadsAllFieldsAtomicallyWithoutLeavingTempFiles(@TempDir Path configDir)
            throws IOException {
        SettingsStore store = new SettingsStore(configDir);
        AppSettings custom = new AppSettings(
                "DARK",
                "#005FB8",
                "LEFT",
                false,
                false,
                true,
                312.5,
                280.0,
                false);

        store.save(custom);
        assertTrue(Files.exists(store.file()));

        try (var files = Files.list(configDir)) {
            List<Path> entries = files.toList();
            assertEquals(List.of(configDir.resolve("settings.json")), entries);
        }

        AppSettings reloaded = store.load();
        assertEquals(custom, reloaded);
        assertTrue(store.lastErrors().isEmpty());

        AppSettings updated = new AppSettings(
                "LIGHT",
                "#4CC2FF",
                "RIGHT",
                true,
                true,
                false,
                260.0,
                190.0,
                true);
        store.save(updated);
        assertEquals(updated, store.load());
    }

    @Test
    void fallsBackToDefaultsOnMalformedJsonAndRecordsLineColumnError(@TempDir Path configDir)
            throws IOException {
        SettingsStore store = new SettingsStore(configDir);
        String brokenJson = """
                {
                  "theme": "DARK",
                  "micaEnabled": tru
                }
                """;
        Files.writeString(store.file(), brokenJson, StandardCharsets.UTF_8);

        AppSettings loaded = store.load();

        assertEquals(AppSettings.defaults(), loaded);
        assertEquals(1, store.lastErrors().size());
        SettingsStore.LoadError error = store.lastErrors().getFirst();
        assertEquals(3, error.line());
        assertEquals(21, error.column());
    }

    @Test
    void keepsValidFieldsAndFallsBackForMissingOrInvalidFields(@TempDir Path configDir)
            throws IOException {
        SettingsStore store = new SettingsStore(configDir);
        String partialJson = """
                {
                  "theme": "DARK",
                  "micaEnabled": "not-a-bool",
                  "bottomPanelHeight": -10
                }
                """;
        Files.writeString(store.file(), partialJson, StandardCharsets.UTF_8);

        AppSettings loaded = store.load();
        AppSettings defaults = AppSettings.defaults();

        assertEquals("DARK", loaded.theme());
        assertEquals(defaults.accent(), loaded.accent());
        assertEquals(defaults.railSide(), loaded.railSide());
        assertEquals(defaults.micaEnabled(), loaded.micaEnabled());
        assertEquals(defaults.sidePanelOpen(), loaded.sidePanelOpen());
        assertEquals(defaults.bottomPanelOpen(), loaded.bottomPanelOpen());
        assertEquals(defaults.sidePanelWidth(), loaded.sidePanelWidth());
        assertEquals(defaults.bottomPanelHeight(), loaded.bottomPanelHeight());
        assertEquals(defaults.checkForUpdates(), loaded.checkForUpdates());
        assertEquals(2, store.lastErrors().size());
    }

    @Test
    void defaultsCheckForUpdatesToTrueWithoutErrorWhenLegacyJsonOmitsKey(@TempDir Path configDir)
            throws IOException {
        SettingsStore store = new SettingsStore(configDir);
        String legacyJson = """
                {
                  "theme": "DARK",
                  "accent": "#4CC2FF",
                  "railSide": "RIGHT",
                  "micaEnabled": true,
                  "sidePanelOpen": true,
                  "bottomPanelOpen": false,
                  "sidePanelWidth": 260,
                  "bottomPanelHeight": 224
                }
                """;
        Files.writeString(store.file(), legacyJson, StandardCharsets.UTF_8);

        AppSettings loaded = store.load();

        assertTrue(loaded.checkForUpdates());
        assertTrue(store.lastErrors().isEmpty());
    }
}
