package waka.app;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;

import waka.app.shell.ExplorerTask;
import waka.app.tasks.ScatterPlotCanvas;
import waka.app.tasks.VisualizeView;
import waka.core.data.ScatterPlotData;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Off-screen integration tests for {@link VisualizeView} and {@link ScatterPlotCanvas}:
 * X/Y/Color selection, {@code -waka-cls1..3} rendering in Light and Dark themes, deterministic
 * jitter, hover tooltip, and monospace verbatim summary.
 */
class VisualizeViewTest extends OffScreenApplicationTest {

    private static final Color LIGHT_CLS1 = Color.web("#3a6fd8");
    private static final Color LIGHT_CLS2 = Color.web("#c9502f");
    private static final Color LIGHT_CLS3 = Color.web("#2e9e74");

    private static final Color DARK_CLS1 = Color.web("#5b8ff9");
    private static final Color DARK_CLS2 = Color.web("#e8684a");
    private static final Color DARK_CLS3 = Color.web("#5ad8a6");

    private static final List<String> MONO_FAMILIES = List.of("Cascadia Mono", "Consolas");
    private static final String SILENT_FALLBACK_FAMILY = "System";

    @Test
    @DisplayName("renders iris scatter plot in Light/Dark with -waka-cls1..3, responds to jitter, and shows mono summary")
    void rendersIrisScatterPlotWithClassPaletteJitterHoverAndMonoSummary(@TempDir Path tempDir)
            throws Exception {
        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        application.openDataset(irisPath).get(15, TimeUnit.SECONDS);

        assertTrue(onFxThread(() -> application.shell().isToolbarShown()));
        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.VISUALIZE));
        assertFalse(onFxThread(() -> application.shell().isToolbarShown()),
                "Visualize runs no scheme, so the scheme toolbar and Apply must be hidden");
        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.CLASSIFY));
        assertTrue(onFxThread(() -> application.shell().isToolbarShown()));
        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.VISUALIZE));

        VisualizeView view = visualizeView();
        onFxThread(() -> {
            view.xAxisCombo().getSelectionModel().select("petallength");
            view.yAxisCombo().getSelectionModel().select("petalwidth");
            view.colorAxisCombo().getSelectionModel().select("class");
            layOut();
        });

        assertEquals("petallength", onFxThread(() -> view.xAxisCombo().getValue()));
        assertEquals("petalwidth", onFxThread(() -> view.yAxisCombo().getValue()));
        assertEquals("class", onFxThread(() -> view.colorAxisCombo().getValue()));

        ScatterPlotCanvas plot = view.plotCanvas();
        ScatterPlotData data = onFxThread(() -> plot.data());
        assertNotNull(data);
        assertEquals(150, data.xs().length);
        assertEquals(3, data.classLabels().size());

        // Light theme (Mica off) snapshot and color verification
        onFxThread(() -> {
            application.themeService().setMode(ThemeService.Mode.LIGHT);
            application.micaEnabledProperty().set(false);
            layOut();
        });
        Image lightShot = onFxThread(() -> plot.canvas().snapshot(null, null));
        assertHasDrawnPixels(lightShot, "light scatter plot");
        assertContainsColor(lightShot, LIGHT_CLS1, "light -waka-cls1");
        assertContainsColor(lightShot, LIGHT_CLS2, "light -waka-cls2");
        assertContainsColor(lightShot, LIGHT_CLS3, "light -waka-cls3");

        // Dark theme (Mica off) snapshot and color verification
        onFxThread(() -> {
            application.themeService().setMode(ThemeService.Mode.DARK);
            application.micaEnabledProperty().set(false);
            layOut();
        });
        Image darkShot = onFxThread(() -> plot.canvas().snapshot(null, null));
        assertHasDrawnPixels(darkShot, "dark scatter plot");
        assertContainsColor(darkShot, DARK_CLS1, "dark -waka-cls1");
        assertContainsColor(darkShot, DARK_CLS2, "dark -waka-cls2");
        assertContainsColor(darkShot, DARK_CLS3, "dark -waka-cls3");

        // Hover over a plotted point shows in-scene tooltip without leaving the scene
        int[] pointPixel = findPointPixel(darkShot, DARK_CLS1);
        assertNotNull(pointPixel, "Expected at least one DARK_CLS1 point pixel in plot area");
        Node hostNode = onFxThread(() -> plot.region().lookup(".waka-scatter-canvas-host"));
        assertNotNull(hostNode);
        // Event dispatch recomputes local x/y from scene x/y, so pass real scene coordinates.
        javafx.geometry.Point2D scenePoint = onFxThread(() ->
                plot.canvas().localToScene(pointPixel[0] + 0.5, pointPixel[1] + 0.5));
        onFxThread(() -> Event.fireEvent(hostNode, new MouseEvent(
                MouseEvent.MOUSE_MOVED,
                scenePoint.getX(), scenePoint.getY(), scenePoint.getX(), scenePoint.getY(),
                MouseButton.NONE, 0,
                false, false, false, false,
                false, false, false,
                true, false, false,
                null)));
        Label tooltip = onFxThread(() -> (Label) plot.region().lookup(".waka-scatter-tooltip"));
        assertNotNull(tooltip);
        assertTrue(onFxThread(() -> visibleWithin(tooltip, view.region())),
                "Hovering a plotted point must show the in-scene scatter tooltip");
        String tooltipText = onFxThread(() -> tooltip.getText());
        assertTrue(tooltipText.startsWith("#"),
                "Expected tooltip to identify instance number, got: " + tooltipText);

        // Changing jitterSlider changes rendered canvas pixels
        Image beforeJitter = onFxThread(() -> plot.canvas().snapshot(null, null));
        onFxThread(() -> {
            view.jitterSlider().setValue(0.15);
            layOut();
        });
        assertEquals(0.15, onFxThread(() -> plot.jitter()), 0.001);
        Image afterJitter = onFxThread(() -> plot.canvas().snapshot(null, null));
        assertTrue(imagesDiffer(beforeJitter, afterJitter),
                "Changing jitterSlider() must change the rendered scatter plot pixels");

        // Verbatim summary area uses .waka-mono (Consolas) and displays non-empty stats
        TextArea summaryArea = view.verbatimSummaryArea();
        String summaryText = onFxThread(() -> summaryArea.getText());
        assertFalse(summaryText.isBlank(), "verbatimSummaryArea() must have non-empty statistics");
        assertTrue(summaryText.contains("petallength"), "Summary must mention X attribute");
        assertTrue(summaryText.contains("petalwidth"), "Summary must mention Y attribute");
        assertTrue(summaryText.contains("class"), "Summary must mention Color attribute");
        assertTrue(summaryText.contains("150"), "Summary must mention point count");
        assertMonoFont(summaryArea);
    }

    private void assertMonoFont(TextArea area) throws Exception {
        assertTrue(onFxThread(() -> area.getStyleClass().contains("waka-mono")));
        String family = onFxThread(() -> {
            layOut();
            return area.getFont().getFamily();
        });
        List<String> loadable = onFxThread(() -> Font.getFamilies());
        assertNotEquals(SILENT_FALLBACK_FAMILY, family);
        assertTrue(loadable.contains(family));
        assertTrue(MONO_FAMILIES.contains(family));
    }

    private static void assertHasDrawnPixels(Image image, String label) {
        PixelReader reader = image.getPixelReader();
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        int nonTransparent = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (reader.getColor(x, y).getOpacity() > 0.1) {
                    nonTransparent++;
                }
            }
        }
        assertTrue(nonTransparent > 50,
                "Expected drawn pixels in " + label + ", found " + nonTransparent);
    }

    private static void assertContainsColor(Image image, Color target, String label) {
        PixelReader reader = image.getPixelReader();
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                Color pixel = reader.getColor(x, y);
                if (pixel.getOpacity() > 0.9
                        && Math.abs(pixel.getRed() - target.getRed()) < 0.02
                        && Math.abs(pixel.getGreen() - target.getGreen()) < 0.02
                        && Math.abs(pixel.getBlue() - target.getBlue()) < 0.02) {
                    return;
                }
            }
        }
        throw new AssertionError("Expected pixel matching " + label + " (" + target + ") in scatter plot");
    }

    private static int[] findPointPixel(Image image, Color target) {
        PixelReader reader = image.getPixelReader();
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        // Start below the legend band (y >= 32) so we hit an actual plotted point.
        for (int y = 32; y < height - 40; y++) {
            for (int x = 56; x < width - 16; x++) {
                Color pixel = reader.getColor(x, y);
                if (pixel.getOpacity() > 0.9
                        && Math.abs(pixel.getRed() - target.getRed()) < 0.02
                        && Math.abs(pixel.getGreen() - target.getGreen()) < 0.02
                        && Math.abs(pixel.getBlue() - target.getBlue()) < 0.02) {
                    return new int[] {x, y};
                }
            }
        }
        return null;
    }

    private static boolean imagesDiffer(Image a, Image b) {
        int width = Math.min((int) a.getWidth(), (int) b.getWidth());
        int height = Math.min((int) a.getHeight(), (int) b.getHeight());
        PixelReader ra = a.getPixelReader();
        PixelReader rb = b.getPixelReader();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (ra.getArgb(x, y) != rb.getArgb(x, y)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean visibleWithin(Node node, Node root) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (!current.isVisible()) {
                return false;
            }
            if (current == root) {
                return true;
            }
        }
        return false;
    }

    private static Path copyIrisTo(Path tempDir, String fileName) throws IOException {
        Path target = tempDir.resolve(fileName);
        try (InputStream in = VisualizeViewTest.class.getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }

    private VisualizeView visualizeView() {
        return (VisualizeView) application.workspace()
                .taskView(ExplorerTask.VISUALIZE)
                .orElseThrow();
    }
}
