package waka.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import waka.app.shell.CommandPalette;
import waka.app.shell.RailSide;
import waka.app.shell.ShellFrame;
import waka.core.commands.CommandDescriptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Floating {@link CommandPalette} overlay: 600px geometry, 76px top inset, fuzzy filtering,
 * shortcut display, and keyboard interaction.
 */
class CommandPaletteTest extends OffScreenApplicationTest {

    @Test
    @DisplayName("the palette is 600px wide, 76px from top, and lists commands with shortcuts")
    void paletteGeometryAndCommandList() throws Exception {
        onFxThread(() -> palette().open());

        assertTrue(onFxThread(() -> palette().isOpen()));
        Bounds panelBounds = boundsOf(palette().panel());
        assertEquals(widthAsDrawn(600), panelBounds.getWidth(), FLOAT_NOISE,
                "command palette width must be 600px");
        assertEquals(heightAsDrawn(76), panelBounds.getMinY(), FLOAT_NOISE,
                "command palette top inset must be 76px");

        List<String> commandIds = onFxThread(() -> palette().filteredCommands().stream()
                .map(CommandDescriptor::id)
                .toList());
        assertEquals(List.of(
                "view.toggleSidePanel",
                "view.toggleBottomPanel",
                "view.commandPalette",
                "view.toggleRailSide",
                "app.settings",
                "app.packages",
                "app.about",
                "app.checkUpdates"),
                commandIds);

        assertEquals("Ctrl+B", shortcutBadgeText("view.toggleSidePanel"));
        assertEquals("Ctrl+J", shortcutBadgeText("view.toggleBottomPanel"));
        assertEquals("Ctrl+Shift+P", shortcutBadgeText("view.commandPalette"));
        assertEquals("Ctrl+,", shortcutBadgeText("app.settings"));
        assertNull(onFxThread(() -> palette().row("view.toggleRailSide").lookup(".waka-kbd")),
                "unbound command should not display a shortcut badge");
    }

    @Test
    @DisplayName("typing into the palette fuzzy-filters matching commands")
    void fuzzySearchFiltersCommands() throws Exception {
        onFxThread(() -> palette().open());

        onFxThread(() -> palette().searchField().setText("tsp"));
        List<String> tspMatches = onFxThread(() -> palette().filteredCommands().stream()
                .map(CommandDescriptor::id)
                .toList());
        assertTrue(tspMatches.contains("view.toggleSidePanel"),
                "fuzzy query 'tsp' must match 'View: Toggle Side Panel'");
        assertFalse(tspMatches.contains("view.toggleBottomPanel"),
                "fuzzy query 'tsp' must not match 'View: Toggle Bottom Panel'");

        onFxThread(() -> palette().searchField().setText("rail"));
        assertEquals(List.of("view.toggleRailSide"), onFxThread(() -> palette().filteredCommands()
                .stream().map(CommandDescriptor::id).toList()));

        onFxThread(() -> palette().searchField().setText("bottom"));
        assertEquals(List.of("view.toggleBottomPanel"), onFxThread(() -> palette().filteredCommands()
                .stream().map(CommandDescriptor::id).toList()));

        onFxThread(() -> palette().searchField().setText("settings"));
        assertEquals(List.of("app.settings"), onFxThread(() -> palette().filteredCommands()
                .stream().map(CommandDescriptor::id).toList()));

        onFxThread(() -> palette().searchField().setText("packages"));
        assertEquals(List.of("app.packages"), onFxThread(() -> palette().filteredCommands()
                .stream().map(CommandDescriptor::id).toList()));

        onFxThread(() -> palette().searchField().setText("about"));
        assertEquals(List.of("app.about"), onFxThread(() -> palette().filteredCommands()
                .stream().map(CommandDescriptor::id).toList()));

        onFxThread(() -> palette().searchField().setText("updates"));
        assertEquals(List.of("app.checkUpdates"), onFxThread(() -> palette().filteredCommands()
                .stream().map(CommandDescriptor::id).toList()));

        onFxThread(() -> palette().searchField().setText("zzzzmissing"));
        assertTrue(onFxThread(() -> palette().filteredCommands().isEmpty()));
        assertNotNull(onFxThread(() -> palette().panel().lookup(".waka-palette-empty")));
    }

    @Test
    @DisplayName("Ctrl+Shift+P opens the palette, Enter runs the filtered command, and Esc closes it")
    void defaultShortcutOpensAndEnterExecutesAndEscCloses() throws Exception {
        assertFalse(onFxThread(() -> palette().isOpen()));

        fireSceneKey(KeyCode.P, true, true, false);

        assertTrue(onFxThread(() -> palette().isOpen()),
                "Ctrl+Shift+P must open the command palette");
        // Scene focus owner, not isFocused(): isFocused() also needs Windows to give the
        // off-screen test window OS focus, which another app on the desktop can take away.
        assertTrue(onFxThread(() -> stage().getScene().getFocusOwner() == palette().searchField()),
                "opening the palette must focus the search field");

        assertEquals(RailSide.RIGHT, onFxThread(() -> shell().railSide()));
        onFxThread(() -> palette().searchField().setText("rail"));
        fireKeyOn(palette().searchField(), KeyCode.ENTER, false, false, false);

        assertFalse(onFxThread(() -> palette().isOpen()),
                "pressing Enter must close the palette");
        assertEquals(RailSide.LEFT, onFxThread(() -> shell().railSide()),
                "pressing Enter must execute the selected command");

        fireSceneKey(KeyCode.P, true, true, false);
        assertTrue(onFxThread(() -> palette().isOpen()));

        fireKeyOn(palette().searchField(), KeyCode.ESCAPE, false, false, false);
        assertFalse(onFxThread(() -> palette().isOpen()),
                "pressing Esc must close the palette");
    }

    @Test
    @DisplayName("arrow keys move the selection before Enter executes the command")
    void arrowKeysNavigateSelectionBeforeEnter() throws Exception {
        onFxThread(() -> palette().open());
        assertEquals(0, onFxThread(() -> palette().selectedIndex()));

        boolean sideWasOpen = onFxThread(() -> shell().sidePanel().isOpen());
        boolean bottomWasOpen = onFxThread(() -> shell().bottomPanel().isOpen());

        fireKeyOn(palette().searchField(), KeyCode.DOWN, false, false, false);
        assertEquals(1, onFxThread(() -> palette().selectedIndex()));
        assertEquals("view.toggleBottomPanel",
                onFxThread(() -> palette().selectedCommand().id()));

        fireKeyOn(palette().searchField(), KeyCode.ENTER, false, false, false);

        assertFalse(onFxThread(() -> palette().isOpen()));
        assertEquals(!bottomWasOpen, onFxThread(() -> shell().bottomPanel().isOpen()));
        assertEquals(sideWasOpen, onFxThread(() -> shell().sidePanel().isOpen()));
    }

    @Test
    @DisplayName("writes the command palette review pictures, whole window and magnified 4x")
    void writesTheReviewPictures() throws Exception {
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
                palette().open();
            });
            String theme = mode.name().toLowerCase(Locale.ROOT);

            Image wholeWindow = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            writePicture(wholeWindow, "s01-t22-palette-window-" + theme);

            Bounds panelBounds = boundsOf(palette().panel());
            Image magnified = onFxThread(() -> ShellSnapshot.magnified(
                    application.root(), panelBounds, 4.0));
            writePicture(magnified, "s01-t22-palette-4x-" + theme);

            onFxThread(() -> palette().close());
        }
    }

    private String shortcutBadgeText(String commandId) throws Exception {
        return onFxThread(() -> {
            Label badge = (Label) palette().row(commandId).lookup(".waka-kbd");
            assertNotNull(badge, "expected shortcut badge for " + commandId);
            return badge.getText();
        });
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

    private void fireKeyOn(Node target, KeyCode code, boolean ctrl, boolean shift, boolean alt)
            throws Exception {
        onFxThread(() -> {
            KeyEvent event = new KeyEvent(
                    KeyEvent.KEY_PRESSED, "", "", code, shift, ctrl, alt, false);
            Event.fireEvent(target, event);
        });
    }

    private static void writePicture(Image image, String name) throws Exception {
        Path file = ShellSnapshot.write(image, name);
        assertTrue(Files.exists(file), name + " was not written");
        assertTrue(Files.size(file) > 0, name + " was written empty");
    }

    private ShellFrame shell() {
        return application.shell();
    }

    private CommandPalette palette() {
        return shell().commandPalette();
    }
}
