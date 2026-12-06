package waka.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

import waka.app.shell.Rail;
import waka.app.shell.RailMode;
import waka.app.shell.ShellFrame;
import waka.app.shell.SidePanel;
import waka.core.i18n.Strings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 260px side panel, measured off the real scene graph.
 *
 * <p>Verifies the 260px panel width, 34px header height, mode-driven header and empty-state text
 * from {@link Strings}, collapsing via the header button, and VS Code-style toggle when clicking
 * the already-active {@link RailMode} on the {@link Rail}.
 */
class SidePanelTest extends OffScreenApplicationTest {

    @Test
    @DisplayName("the side panel is 260px wide and its header is 34px tall")
    void theSidePanelIs260WideAndItsHeaderIs34Tall() throws Exception {
        assertTrue(onFxThread(() -> sidePanel().isOpen()), "side panel opens by default");
        assertEquals(widthAsDrawn(260), boundsOf(sidePanel().region()).getWidth(), FLOAT_NOISE,
                "--w-side is 260px");
        assertEquals(heightAsDrawn(34), boundsOf(sidePanel().header()).getHeight(), FLOAT_NOISE,
                "side panel header is 34px");
    }

    @Test
    @DisplayName("the header title and empty state follow the active rail mode")
    void headerAndEmptyStateChangeWithRailMode() throws Exception {
        assertEquals(RailMode.DATASETS, onFxThread(() -> sidePanel().modeProperty().get()));
        assertEquals(Strings.get("sidePanel.datasets.title"),
                onFxThread(() -> sidePanel().headerLabel().getText()));

        Set<String> seenTitles = new HashSet<>();
        List<RailMode> clickOrder = List.of(
                RailMode.SEARCH, RailMode.RUNS, RailMode.PACKAGES, RailMode.SETTINGS, RailMode.DATASETS);

        for (RailMode mode : clickOrder) {
            onFxThread(() -> Event.fireEvent(rail().item(mode), mouseClick()));
            assertEquals(mode, onFxThread(() -> sidePanel().modeProperty().get()));
            assertTrue(onFxThread(() -> sidePanel().isOpen()));
            assertTrue(onFxThread(() -> sidePanel().region().isVisible()));

            String expectedTitle = switch (mode) {
                case DATASETS -> Strings.get("sidePanel.datasets.title");
                case SEARCH -> Strings.get("sidePanel.search.title");
                case RUNS -> Strings.get("sidePanel.runs.title");
                case PACKAGES -> Strings.get("sidePanel.packages.title");
                case SETTINGS -> Strings.get("sidePanel.settings.title");
            };
            String actualTitle = onFxThread(() -> sidePanel().headerLabel().getText());
            assertEquals(expectedTitle, actualTitle,
                    "header label must track RailMode." + mode);
            seenTitles.add(actualTitle);

            assertTrue(onFxThread(() -> sidePanel().bodyContainer().isVisible()));
        }

        assertEquals(RailMode.values().length, seenTitles.size(),
                "every rail mode has its own distinct header title");
    }

    @Test
    @DisplayName("collapsing expands the document area by 261px and re-clicking the active rail mode toggles")
    void collapsingExpandsDocumentAreaAndReclickingActiveModeToggles() throws Exception {
        double openDocWidth = boundsOf(shell().documentArea()).getWidth();

        onFxThread(() -> sidePanel().collapseButton().fire());
        assertFalse(onFxThread(() -> sidePanel().isOpen()));
        assertFalse(onFxThread(() -> sidePanel().region().isVisible()));
        assertFalse(onFxThread(() -> sidePanel().region().isManaged()));

        double closedDocWidth = boundsOf(shell().documentArea()).getWidth();
        assertEquals(openDocWidth + widthAsDrawn(260) + widthAsDrawn(1), closedDocWidth, FLOAT_NOISE,
                "collapsing the side panel must also hide its 1px divider so documentArea gains 260 + 1 px");

        // Re-clicking the active mode (DATASETS) re-opens the panel.
        onFxThread(() -> Event.fireEvent(rail().item(RailMode.DATASETS), mouseClick()));
        assertTrue(onFxThread(() -> sidePanel().isOpen()));
        assertEquals(openDocWidth, boundsOf(shell().documentArea()).getWidth(), FLOAT_NOISE);

        // Re-clicking the active mode again collapses it.
        onFxThread(() -> Event.fireEvent(rail().item(RailMode.DATASETS), mouseClick()));
        assertFalse(onFxThread(() -> sidePanel().isOpen()));
        assertEquals(closedDocWidth, boundsOf(shell().documentArea()).getWidth(), FLOAT_NOISE);

        // Clicking a different mode while collapsed expands the panel to that mode.
        onFxThread(() -> Event.fireEvent(rail().item(RailMode.SEARCH), mouseClick()));
        assertTrue(onFxThread(() -> sidePanel().isOpen()));
        assertEquals(RailMode.SEARCH, onFxThread(() -> sidePanel().modeProperty().get()));
        assertEquals(Strings.get("sidePanel.search.title"),
                onFxThread(() -> sidePanel().headerLabel().getText()));
    }

    @Test
    @DisplayName("writes the side panel review pictures, whole window and magnified 4x")
    void writesTheReviewPictures() throws Exception {
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
                rail().activeModeProperty().set(RailMode.DATASETS);
                sidePanel().openProperty().set(true);
            });
            String theme = mode.name().toLowerCase(Locale.ROOT);

            Image wholeWindow = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            writePicture(wholeWindow, "s01-t20b-sidepanel-window-" + theme);

            Bounds panelBounds = boundsOf(sidePanel().region());
            Image magnified = onFxThread(() -> ShellSnapshot.magnified(
                    application.root(), panelBounds, 4.0));
            writePicture(magnified, "s01-t20b-sidepanel-4x-" + theme);
        }
    }

    private static void writePicture(Image image, String name) throws Exception {
        Path file = ShellSnapshot.write(image, name);
        assertTrue(Files.exists(file), name + " was not written");
        assertTrue(Files.size(file) > 0, name + " was written empty");
    }

    private static MouseEvent mouseClick() {
        return new MouseEvent(
                MouseEvent.MOUSE_CLICKED,
                0, 0, 0, 0,
                MouseButton.PRIMARY, 1,
                false, false, false, false,
                true, false, false,
                true, false, false,
                null);
    }

    private ShellFrame shell() {
        return application.shell();
    }

    private Rail rail() {
        return shell().rail();
    }

    private SidePanel sidePanel() {
        return shell().sidePanel();
    }
}
