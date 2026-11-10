package waka.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.geometry.Bounds;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;

import waka.app.shell.ExplorerTask;
import waka.app.shell.SegmentedBar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S01-T16: the segmented bar, measured off the real scene graph.
 *
 * <p>The bar is 32px tall (DESIGN.md §Geometry, LOCKED), carries the six Explorer tasks in exact
 * order with exact words (G-007), and scrolls horizontally when narrow rather than shortening or
 * wrapping any label.
 */
class SegmentedBarTest extends OffScreenApplicationTest {

    @Test
    @DisplayName("the segmented bar is the 32px §Geometry locks")
    void theBarIsTheGradedHeight() throws Exception {
        assertEquals(heightAsDrawn(32), boundsOf(bar().bar()).getHeight(), FLOAT_NOISE,
                "DESIGN §Geometry locks --h-segbar at 32px");
    }

    @Test
    @DisplayName("G-007: the six Explorer words in full, in exact Weka order")
    void theSixExplorerWordsInOrder() throws Exception {
        assertEquals(List.of(
                ExplorerTask.PREPROCESS,
                ExplorerTask.CLASSIFY,
                ExplorerTask.CLUSTER,
                ExplorerTask.ASSOCIATE,
                ExplorerTask.SELECT_ATTRIBUTES,
                ExplorerTask.VISUALIZE),
                List.of(ExplorerTask.values()),
                "G-007 locks Explorer's six tasks in their exact order");

        assertEquals(List.of(
                "Preprocess",
                "Classify",
                "Cluster",
                "Associate",
                "Select attributes",
                "Visualize"),
                List.of(ExplorerTask.values()).stream().map(ExplorerTask::label).toList(),
                "Explorer's words are untouchable - never shortened and never translated in v1 (D-024)");

        for (ExplorerTask task : ExplorerTask.values()) {
            Label label = bar().segment(task);
            assertEquals(task.label(), onFxThread(label::getText),
                    "each segment displays its task's full label");
        }
    }

    @Test
    @DisplayName("switching the active task updates styling and selection")
    void activeTaskUpdatesSelection() throws Exception {
        assertSame(ExplorerTask.PREPROCESS, bar().activeTask(),
                "Preprocess is the default active task");

        assertTrue(onFxThread(() -> bar().segment(ExplorerTask.PREPROCESS).getStyleClass()
                        .contains("waka-segment-active")),
                "the active segment has the active style class");

        assertFalse(onFxThread(() -> bar().segment(ExplorerTask.CLASSIFY).getStyleClass()
                        .contains("waka-segment-active")),
                "an inactive segment does not have the active style class");

        onFxThread(() -> bar().activeTaskProperty().set(ExplorerTask.CLASSIFY));

        assertSame(ExplorerTask.CLASSIFY, bar().activeTask());
        assertTrue(onFxThread(() -> bar().segment(ExplorerTask.CLASSIFY).getStyleClass()
                        .contains("waka-segment-active")),
                "Classify is now marked active");
        assertFalse(onFxThread(() -> bar().segment(ExplorerTask.PREPROCESS).getStyleClass()
                        .contains("waka-segment-active")),
                "Preprocess is no longer marked active");
    }

    @Test
    @DisplayName("G-007: the bar scrolls horizontally when narrow rather than truncating words")
    void scrollsWhenNarrow() throws Exception {
        ScrollPane scrollPane = bar().scrollPane();

        assertEquals(ScrollPane.ScrollBarPolicy.AS_NEEDED, onFxThread(scrollPane::getHbarPolicy),
                "horizontal scrolling is available as needed when space is constrained");
        assertEquals(ScrollPane.ScrollBarPolicy.NEVER, onFxThread(scrollPane::getVbarPolicy),
                "vertical scrolling is never used for a 32px segmented bar");
        assertTrue(onFxThread(scrollPane::isFitToHeight),
                "the content fits the height of the bar");
    }

    @Test
    @DisplayName("writes the segmented bar review pictures, magnified 4x")
    void writesTheReviewPictures() throws Exception {
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
            });
            String theme = mode.name().toLowerCase(Locale.ROOT);

            Image wholeWindow = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            Path windowFile = ShellSnapshot.write(wholeWindow, "s01-t16-segbar-window-" + theme);
            assertTrue(Files.exists(windowFile));
            assertTrue(Files.size(windowFile) > 0);

            Bounds barBounds = boundsOf(bar().bar());
            Image magnified = onFxThread(() -> ShellSnapshot.magnified(
                    stage().getScene().getRoot(), barBounds, 4.0));
            Path magnifiedFile = ShellSnapshot.write(magnified, "s01-t16-segbar-4x-" + theme);
            assertTrue(Files.exists(magnifiedFile));
            assertTrue(Files.size(magnifiedFile) > 0);
        }
    }

    private SegmentedBar bar() {
        return application.shell().segmentedBar();
    }
}
