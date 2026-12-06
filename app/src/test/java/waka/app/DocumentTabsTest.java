package waka.app;

import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

import waka.app.shell.DocumentTab;
import waka.app.shell.DocumentTabs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The document tabs.
 *
 * <p>Half of this is geometry off the real scene graph, as in {@link ShellFrameTest}; the other
 * half is the open/close behaviour, which has no picture and no graded number but is the part a
 * user would notice breaking. Hovering is driven through {@code DocumentTab}'s own state rather
 * than a robot, because moving a real pointer would need the window on the screen.
 */
class DocumentTabsTest extends OffScreenApplicationTest {

    @BeforeEach
    void openSampleTabs() throws Exception {
        onFxThread(() -> {
            DocumentTabs documentTabs = tabs();
            DocumentTab first = documentTabs.open("iris.arff");
            DocumentTab second = documentTabs.open("diabetes.arff");
            second.unsavedProperty().set(true);
            documentTabs.activeTabProperty().set(first);
        });
    }

    @Test
    @DisplayName("the tab is 35px tall, and its accent bar is 2px")
    void theTabIsTheGradedHeight() throws Exception {
        DocumentTab first = tabs().tabs().getFirst();

        assertEquals(heightAsDrawn(35), boundsOf(first.region()).getHeight(), FLOAT_NOISE,
                "--h-doctab is 35px");
        assertEquals(heightAsDrawn(2), boundsOf(first.accentBar()).getHeight(), FLOAT_NOISE,
                "the active tab's bar is 2px");
    }

    @Test
    @DisplayName("the accent bar is on the TOP edge, and only on the active tab")
    void theAccentBarIsOnTopOfTheActiveTabOnly() throws Exception {
        DocumentTab active = tabs().activeTab();
        DocumentTab other = tabs().tabs().get(1);

        Bounds tab = boundsOf(active.region());
        Bounds bar = boundsOf(active.accentBar());

        assertEquals(tab.getMinY(), bar.getMinY(), FLOAT_NOISE,
                "the bar sits ON the tab's top edge rather than beside the "
                + "label, which is what tells a document tab apart from the rail's indicator.");
        assertEquals(tab.getWidth(), bar.getWidth(), FLOAT_NOISE,
                "and it runs the tab's full width");

        assertTrue(onFxThread(() -> active.accentBar().isVisible()), "the active tab is marked");
        assertFalse(onFxThread(() -> other.accentBar().isVisible()),
                "an inactive tab is not. Two bars at once reads as two open datasets.");
    }

    @Test
    @DisplayName("the bar keeps its row when hidden, so switching tabs does not shift the label")
    void theHiddenBarStillReservesItsSpace() throws Exception {
        DocumentTab active = tabs().activeTab();
        DocumentTab other = tabs().tabs().get(1);

        assertEquals(boundsOf(active.region()).getHeight(), boundsOf(other.region()).getHeight(),
                FLOAT_NOISE,
                "an inactive tab is exactly as tall as the active one. If the bar were dropped "
                + "from the layout rather than merely hidden, every label would jump 2px on each "
                + "switch.");
    }

    @Test
    @DisplayName("the unsaved dot becomes the close X under the pointer")
    void theDotBecomesTheCloseCross() throws Exception {
        DocumentTab unsavedTab = tabs().tabs().get(1);
        assertTrue(onFxThread(() -> unsavedTab.unsavedProperty().get()),
                "the second S01 placeholder tab is the one with unsaved work");

        assertTrue(onFxThread(() -> unsavedTab.unsavedDot().isVisible()),
                "with the pointer elsewhere, unsaved work shows as a dot");
        assertFalse(onFxThread(() -> unsavedTab.closeIcon().isVisible()),
                "and the X is not drawn at the same time - they are ONE mark that "
                + "changes, not two marks side by side");

        Bounds dot = boundsOf(unsavedTab.unsavedDot());
        Bounds cross = boundsOf(unsavedTab.closeIcon());

        // One device pixel, not FLOAT_NOISE. The dot is a 7px box and the X is a glyph of its
        // own width, and a StackPane centres each of them independently and then snaps the result
        // to the pixel grid - so two differently sized children cannot land on the same centre to
        // better than half a grid step. 0.6px measured here. What matters is that the
        // two marks occupy one cell, and a layout that put them side by side would miss by 14px.
        double oneDevicePixel = 1 / onFxThread(() -> stage().getOutputScaleX());
        assertEquals(dot.getMinX() + dot.getWidth() / 2, cross.getMinX() + cross.getWidth() / 2,
                oneDevicePixel,
                "they share one cell, so the label cannot shift when one replaces the other");
    }

    @Test
    @DisplayName("a saved tab shows nothing until it is pointed at")
    void aSavedTabShowsNoMark() throws Exception {
        DocumentTab savedTab = tabs().tabs().getFirst();

        assertFalse(onFxThread(() -> savedTab.unsavedProperty().get()));
        assertFalse(onFxThread(() -> savedTab.unsavedDot().isVisible()),
                "nothing is pending, so there is no dot");
        assertFalse(onFxThread(() -> savedTab.closeIcon().isVisible()),
                "and the pointer is elsewhere, so there is no X either");
    }

    @Test
    @DisplayName("closing the active tab hands over to its left neighbour")
    void closingHandsOverToTheLeft() throws Exception {
        DocumentTabs documentTabs = tabs();

        DocumentTab third = onFxThread(() -> documentTabs.open("soybean.arff"));
        assertSame(third, documentTabs.activeTab(), "opening a dataset makes it the active one");

        // Closing the LAST of three is the case a clever one-liner gets wrong.
        onFxThread(() -> documentTabs.close(third));
        assertSame(documentTabs.tabs().get(1), documentTabs.activeTab(),
                "the neighbour to the left takes over");

        onFxThread(() -> documentTabs.close(documentTabs.tabs().getFirst()));
        assertSame(documentTabs.tabs().getFirst(), documentTabs.activeTab(),
                "closing the FIRST tab hands over to the right instead, because there is no left");

        onFxThread(() -> documentTabs.close(documentTabs.tabs().getFirst()));
        assertTrue(documentTabs.tabs().isEmpty());
        assertNull(documentTabs.activeTab(),
                "with nothing open there is no active tab, and the document area says so");
    }

    @Test
    @DisplayName("clicking X closes the active tab without bubbling back to select it, while clicking the tab body still selects")
    void clickingCloseOnActiveTabClosesItWithoutReactivating() throws Exception {
        DocumentTabs documentTabs = tabs();
        DocumentTab first = documentTabs.tabs().get(0);
        DocumentTab second = documentTabs.tabs().get(1);

        onFxThread(() -> Event.fireEvent(second.region().lookup(".waka-document-tab-label"), mouseClick()));
        assertSame(second, documentTabs.activeTab(),
                "clicking the tab body outside the close target selects the tab");

        onFxThread(() -> Event.fireEvent(second.closeIcon(), mouseClick()));
        assertEquals(List.of(first), documentTabs.tabs(),
                "clicking the X icon closes the active tab");
        assertSame(first, documentTabs.activeTab(),
                "closing via X must consume the click so it does not re-activate the closed tab");

        onFxThread(() -> Event.fireEvent(first.closeHitTarget(), mouseClick()));
        assertTrue(documentTabs.tabs().isEmpty(),
                "clicking the close hit target closes the remaining tab");
        assertNull(documentTabs.activeTab());
    }

    @Test
    @DisplayName("clicking X on an inactive tab closes it and leaves the active tab untouched")
    void clickingCloseOnInactiveTabKeepsCurrentActiveTab() throws Exception {
        DocumentTabs documentTabs = tabs();
        DocumentTab first = documentTabs.tabs().get(0);
        DocumentTab second = documentTabs.tabs().get(1);
        assertSame(first, documentTabs.activeTab());

        onFxThread(() -> Event.fireEvent(second.closeHitTarget(), mouseClick()));

        assertEquals(List.of(first), documentTabs.tabs(),
                "only the inactive tab whose X was clicked should close");
        assertSame(first, documentTabs.activeTab(),
                "the click must not bubble to activate the closing inactive tab");
    }

    @Test
    @DisplayName("hovering switches the unsaved dot to X and shows X on a saved tab")
    void hoveringSwitchesDotToCrossAndRevealsCrossOnSavedTab() throws Exception {
        DocumentTab saved = tabs().tabs().get(0);
        DocumentTab unsaved = tabs().tabs().get(1);

        onFxThread(() -> unsaved.hoveredProperty().set(true));
        assertFalse(onFxThread(() -> unsaved.unsavedDot().isVisible()),
                "hovering an unsaved tab hides the dot");
        assertTrue(onFxThread(() -> unsaved.closeIcon().isVisible()),
                "and shows the close X in its place");

        onFxThread(() -> unsaved.hoveredProperty().set(false));
        assertTrue(onFxThread(() -> unsaved.unsavedDot().isVisible()),
                "leaving the unsaved tab restores the dot");
        assertFalse(onFxThread(() -> unsaved.closeIcon().isVisible()));

        onFxThread(() -> saved.hoveredProperty().set(true));
        assertFalse(onFxThread(() -> saved.unsavedDot().isVisible()));
        assertTrue(onFxThread(() -> saved.closeIcon().isVisible()),
                "hovering a saved tab shows the close X");
    }

    @Test
    @DisplayName("writes the tab strip's review pictures, magnified 4x")
    void writesTheReviewPictures() throws Exception {
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
                tabs().tabs().get(1).hoveredProperty().set(false);
            });
            String theme = mode.name().toLowerCase(Locale.ROOT);

            Image wholeWindow = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            assertWritten(wholeWindow, "s01-t15-tabs-" + theme);

            Image magnified = onFxThread(() -> {
                layOut();
                Bounds strip = tabs().region().localToScene(tabs().region().getLayoutBounds());
                return ShellSnapshot.magnified(application.root(), strip, 4);
            });
            assertWritten(magnified, "s01-t15-tabs-" + theme + "-4x");

            Image hoverMagnified = onFxThread(() -> {
                tabs().tabs().get(1).hoveredProperty().set(true);
                layOut();
                Bounds strip = tabs().region().localToScene(tabs().region().getLayoutBounds());
                Image image = ShellSnapshot.magnified(application.root(), strip, 4);
                tabs().tabs().get(1).hoveredProperty().set(false);
                return image;
            });
            assertWritten(hoverMagnified, "s01-t15b-tab-hover-4x-" + theme);
        }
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

    private void assertWritten(Image image, String name) throws Exception {
        assertTrue(Files.size(ShellSnapshot.write(image, name)) > 0, name + " came out empty");
    }

    private DocumentTabs tabs() {
        return application.shell().documentTabs();
    }
}
