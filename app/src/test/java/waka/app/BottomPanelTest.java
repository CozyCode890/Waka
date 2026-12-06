package waka.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.text.Font;

import waka.app.shell.BottomPanel;
import waka.app.shell.BottomPanelProvider;
import waka.app.shell.RunBlockView;
import waka.app.shell.ShellFrame;
import waka.core.i18n.Strings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 224px bottom panel inside the document area, measured off the real scene graph.
 */
class BottomPanelTest extends OffScreenApplicationTest {

    private static final List<String> MONO_FAMILIES = List.of("Cascadia Mono", "Consolas");
    private static final String SILENT_FALLBACK_FAMILY = "System";

    @Test
    @DisplayName("the bottom panel is 224px tall and its tab strip is 34px tall")
    void thePanelIs224HighAndTabStripIs34High() throws Exception {
        assertTrue(onFxThread(() -> bottomPanel().isOpen()), "bottom panel opens by default");
        assertEquals(heightAsDrawn(224), boundsOf(bottomPanel().region()).getHeight(), FLOAT_NOISE,
                "--h-panel is 224px including its tab strip");
        assertEquals(heightAsDrawn(34), boundsOf(bottomPanel().tabStrip()).getHeight(), FLOAT_NOISE,
                "bottom panel tab strip is 34px");
    }

    @Test
    @DisplayName("all four provider tabs exist and clicking each switches the active view")
    void allFourProvidersExistAndSwitchContent() throws Exception {
        assertEquals(
                List.of(
                        BottomPanelProvider.WEKA_OUTPUT,
                        BottomPanelProvider.TERMINAL,
                        BottomPanelProvider.PACKAGE_LOG,
                        BottomPanelProvider.PROBLEMS),
                List.of(BottomPanelProvider.values()));

        assertSame(BottomPanelProvider.WEKA_OUTPUT,
                onFxThread(() -> bottomPanel().activeProvider()));

        for (BottomPanelProvider provider : BottomPanelProvider.values()) {
            onFxThread(() -> Event.fireEvent(bottomPanel().tab(provider), mouseClick()));

            assertSame(provider, onFxThread(() -> bottomPanel().activeProvider()),
                    "clicking tab must switch activeProvider to " + provider);
            assertTrue(onFxThread(() -> bottomPanel().tab(provider).getStyleClass()
                            .contains("waka-bottom-tab-active")),
                    provider + " tab should carry active style class");

            for (BottomPanelProvider candidate : BottomPanelProvider.values()) {
                boolean expectedVisible = candidate == provider;
                assertEquals(expectedVisible,
                        onFxThread(() -> bottomPanel().providerView(candidate).isVisible()),
                        candidate + " view visibility mismatch when " + provider + " is active");
                assertEquals(expectedVisible,
                        onFxThread(() -> bottomPanel().providerView(candidate).isManaged()),
                        candidate + " view managed mismatch when " + provider + " is active");
            }
        }

        assertSame(onFxThread(() -> bottomPanel().terminalView().region()),
                onFxThread(() -> bottomPanel().providerView(BottomPanelProvider.TERMINAL)),
                "TERMINAL tab must host the live TerminalView");
        assertTrue(onFxThread(() -> bottomPanel().terminalView().inputField().isVisible()));
        assertTrue(onFxThread(() -> bottomPanel().terminalView().outputArea().isVisible()));
    }

    @Test
    @DisplayName("Weka Output holds a run-block whose mono body expands and collapses")
    void sampleRunBlockExpandsAndCollapsesMonoBody() throws Exception {
        assertTrue(onFxThread(() -> bottomPanel().runBlocks().isEmpty()),
                "Weka Output starts empty with no sample placeholder block");

        onFxThread(() -> bottomPanel().addRunBlock(new RunBlockView(
                "iris.arff",
                "J48",
                "-C 0.25 -M 2",
                "09:42:10",
                "=== Run information ===\n\nJ48 pruned tree\n")));

        List<RunBlockView> blocks = onFxThread(() -> bottomPanel().runBlocks());
        assertEquals(1, blocks.size(), "Weka Output holds the added run block");

        RunBlockView sample = blocks.getFirst();
        String expectedHeader = Strings.format(
                "bottomPanel.runBlock.header",
                sample.dataset(),
                sample.scheme(),
                sample.optionString(),
                sample.startTime());
        assertEquals(expectedHeader, onFxThread(() -> sample.titleLabel().getText()));

        Label body = sample.bodyLabel();
        assertTrue(onFxThread(() -> body.getStyleClass().contains("waka-mono")),
                "run-block body uses the mono face");
        String family = onFxThread(() -> {
            layOut();
            return body.getFont().getFamily();
        });
        List<String> loadable = onFxThread(Font::getFamilies);
        assertNotEquals(SILENT_FALLBACK_FAMILY, family);
        assertTrue(loadable.contains(family));
        assertTrue(MONO_FAMILIES.contains(family));

        assertTrue(onFxThread(sample::isExpanded), "sample run-block starts expanded");
        assertTrue(onFxThread(body::isVisible));
        assertTrue(onFxThread(body::isManaged));

        onFxThread(() -> Event.fireEvent(sample.header(), mouseClick()));
        assertFalse(onFxThread(sample::isExpanded), "clicking header collapses the run-block");
        assertFalse(onFxThread(body::isVisible));
        assertFalse(onFxThread(body::isManaged));

        onFxThread(() -> Event.fireEvent(sample.header(), mouseClick()));
        assertTrue(onFxThread(sample::isExpanded), "clicking header again expands the run-block");
        assertTrue(onFxThread(body::isVisible));
        assertTrue(onFxThread(body::isManaged));
    }

    @Test
    @DisplayName("hiding the panel collapses it to 0px and restores documentContent height")
    void closingAndOpeningPanelTogglesBetweenZeroAnd224() throws Exception {
        double openPanelHeight = boundsOf(bottomPanel().region()).getHeight();
        double openContentHeight = boundsOf(shell().documentContent()).getHeight();
        assertEquals(heightAsDrawn(224), openPanelHeight, FLOAT_NOISE);

        onFxThread(() -> bottomPanel().collapseButton().fire());

        assertFalse(onFxThread(() -> bottomPanel().isOpen()));
        assertFalse(onFxThread(() -> bottomPanel().region().isVisible()));
        assertFalse(onFxThread(() -> bottomPanel().region().isManaged()));
        assertEquals(0, boundsOf(bottomPanel().region()).getHeight(), FLOAT_NOISE,
                "closing the bottom panel collapses its height to 0px");
        assertEquals(openContentHeight + heightAsDrawn(224) + heightAsDrawn(1),
                boundsOf(shell().documentContent()).getHeight(), FLOAT_NOISE,
                "documentContent must reclaim 224 + 1 px when the bottom panel closes");

        onFxThread(() -> bottomPanel().toggle());

        assertTrue(onFxThread(() -> bottomPanel().isOpen()));
        assertTrue(onFxThread(() -> bottomPanel().region().isVisible()));
        assertTrue(onFxThread(() -> bottomPanel().region().isManaged()));
        assertEquals(heightAsDrawn(224), boundsOf(bottomPanel().region()).getHeight(), FLOAT_NOISE);
        assertEquals(openContentHeight, boundsOf(shell().documentContent()).getHeight(), FLOAT_NOISE);
    }

    @Test
    @DisplayName("writes the bottom panel review pictures, whole window and magnified 4x")
    void writesTheReviewPictures() throws Exception {
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
                bottomPanel().openProperty().set(true);
                bottomPanel().activeProviderProperty().set(BottomPanelProvider.WEKA_OUTPUT);
            });
            String theme = mode.name().toLowerCase(Locale.ROOT);

            Image wholeWindow = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            writePicture(wholeWindow, "s01-t18-bottompanel-window-" + theme);

            Bounds panelBounds = boundsOf(bottomPanel().region());
            Image magnified = onFxThread(() -> ShellSnapshot.magnified(
                    application.root(), panelBounds, 4.0));
            writePicture(magnified, "s01-t18-bottompanel-4x-" + theme);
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

    private BottomPanel bottomPanel() {
        return shell().bottomPanel();
    }
}
