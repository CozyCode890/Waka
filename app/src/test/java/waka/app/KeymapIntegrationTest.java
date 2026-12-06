package waka.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import waka.app.shell.RailMode;
import waka.app.shell.RailSide;
import waka.app.shell.ShellFrame;
import waka.core.WakaPaths;
import waka.core.keymap.KeyChord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end integration of {@link waka.core.keymap.Keymap}, {@link KeymapDispatcher},
 * {@link waka.core.commands.CommandRegistry}, and {@link waka.app.shell.CommandPalette} against
 * an isolated temporary {@code keymap.json}.
 */
class KeymapIntegrationTest extends OffScreenApplicationTest {

    @Test
    @DisplayName("default shortcuts dispatch the real shell commands on the Scene")
    void defaultShortcutsDispatchCommandsOnScene() throws Exception {
        assertEquals(configDir(), WakaPaths.configDir());

        assertTrue(onFxThread(() -> shell().sidePanel().isOpen()));
        fireSceneKey(KeyCode.B, true, false, false);
        assertFalse(onFxThread(() -> shell().sidePanel().isOpen()),
                "Ctrl+B must toggle the side panel");

        assertTrue(onFxThread(() -> shell().bottomPanel().isOpen()));
        fireSceneKey(KeyCode.J, true, false, false);
        assertFalse(onFxThread(() -> shell().bottomPanel().isOpen()),
                "Ctrl+J must toggle the bottom panel");

        fireSceneKey(KeyCode.COMMA, true, false, false);
        assertEquals(RailMode.SETTINGS, onFxThread(() -> shell().rail().activeMode()),
                "Ctrl+, must select the Settings mode on the rail");
        assertTrue(onFxThread(() -> shell().sidePanel().isOpen()));

        fireSceneKey(KeyCode.P, true, true, false);
        assertTrue(onFxThread(() -> shell().commandPalette().isOpen()),
                "Ctrl+Shift+P must open the command palette");
        onFxThread(() -> shell().commandPalette().close());
    }

    @Test
    @DisplayName("unbinding ctrl+b in a temporary keymap.json disables it on the Scene and removes the palette badge")
    void unbindingInTempKeymapDisablesShortcutAndBadge() throws Exception {
        String userKeymap = """
                [
                  { "key": "ctrl+b", "command": "-view.toggleSidePanel" }
                ]
                """;
        Files.writeString(WakaPaths.keymapFile(configDir()), userKeymap, StandardCharsets.UTF_8);

        onFxThread(() -> application.reloadKeymap(configDir()));

        assertTrue(onFxThread(() -> application.keymap()
                .resolveCommand(KeyChord.parse("ctrl+b")).isEmpty()));

        boolean sideOpenBefore = onFxThread(() -> shell().sidePanel().isOpen());
        fireSceneKey(KeyCode.B, true, false, false);
        assertEquals(sideOpenBefore, onFxThread(() -> shell().sidePanel().isOpen()),
                "unbound Ctrl+B must no longer toggle the side panel");

        onFxThread(() -> shell().commandPalette().open());
        assertNull(
                onFxThread(() -> shell().commandPalette().row("view.toggleSidePanel")
                        .lookup(".waka-kbd")),
                "unbound command must no longer show a Ctrl+B badge in the command palette");
        onFxThread(() -> shell().commandPalette().close());

        // Other default bindings remain active.
        boolean bottomOpenBefore = onFxThread(() -> shell().bottomPanel().isOpen());
        fireSceneKey(KeyCode.J, true, false, false);
        assertEquals(!bottomOpenBefore, onFxThread(() -> shell().bottomPanel().isOpen()));
    }

    @Test
    @DisplayName("custom keybinding in temporary keymap.json executes view.toggleRailSide and updates the badge")
    void customBindingExecutesCommandAndShowsBadge() throws Exception {
        String userKeymap = """
                [
                  { "key": "ctrl+alt+r", "command": "view.toggleRailSide" }
                ]
                """;
        Files.writeString(WakaPaths.keymapFile(configDir()), userKeymap, StandardCharsets.UTF_8);

        onFxThread(() -> application.reloadKeymap(configDir()));

        assertEquals(RailSide.RIGHT, onFxThread(() -> shell().railSide()));
        fireSceneKey(KeyCode.R, true, false, true);
        assertEquals(RailSide.LEFT, onFxThread(() -> shell().railSide()));

        onFxThread(() -> shell().commandPalette().open());
        Label badge = onFxThread(() -> (Label) shell().commandPalette()
                .row("view.toggleRailSide")
                .lookup(".waka-kbd"));
        assertEquals("Ctrl+Alt+R", onFxThread(() -> badge.getText()));
        onFxThread(() -> shell().commandPalette().close());
    }

    private void fireSceneKey(KeyCode code, boolean ctrl, boolean shift, boolean alt)
            throws Exception {
        onFxThread(() -> {
            Scene scene = stage().getScene();
            Node focusOwner = scene.getFocusOwner();
            KeyEvent event = new KeyEvent(
                    KeyEvent.KEY_PRESSED, "", "", code, shift, ctrl, alt, false);
            Event.fireEvent(focusOwner != null ? focusOwner : scene, event);
        });
    }

    private ShellFrame shell() {
        return application.shell();
    }
}
