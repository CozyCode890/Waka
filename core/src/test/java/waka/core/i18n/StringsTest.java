package waka.core.i18n;

import java.util.MissingResourceException;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StringsTest {

    @Test
    void loadsBundleWithStarterCommandsAndShellRegions() {
        assertNotNull(Strings.bundle());
        Set<String> keys = Strings.keys();
        assertTrue(keys.contains("command.view.toggleSidePanel"));
        assertTrue(keys.contains("command.view.toggleBottomPanel"));
        assertTrue(keys.contains("command.view.commandPalette"));
        assertTrue(keys.contains("command.view.toggleRailSide"));
        assertTrue(keys.contains("command.app.settings"));
        assertTrue(keys.contains("shell.rail"));
        assertTrue(keys.contains("shell.sidePanel"));
        assertTrue(keys.contains("shell.bottomPanel"));
        assertTrue(keys.contains("shell.statusBar"));

        for (String key : keys) {
            assertFalse(Strings.get(key).isBlank(), "Blank value for key: " + key);
        }
        assertEquals("Toggle Side Panel", Strings.get("command.view.toggleSidePanel"));
    }

    @Test
    void formatsMessageArguments() {
        assertEquals(
                "View: Toggle Side Panel",
                Strings.format("command.qualified", "View", "Toggle Side Panel"));
    }

    @Test
    void throwsOnMissingOrNullKey() {
        assertThrows(MissingResourceException.class, () -> Strings.get("nonexistent.key"));
        assertThrows(
                MissingResourceException.class,
                () -> Strings.format("nonexistent.key", "value"));
        assertThrows(NullPointerException.class, () -> Strings.get(null));
    }
}
