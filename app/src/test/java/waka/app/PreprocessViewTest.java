package waka.app;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javafx.event.Event;
import javafx.event.EventType;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.TableColumn;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import waka.app.shell.DocumentTabs;
import waka.app.shell.ExplorerTask;
import waka.app.shell.StatusBar;
import waka.app.shell.Toolbar;
import waka.app.shell.UndoToast;
import waka.app.tasks.HistogramCanvas;
import waka.app.tasks.PreprocessView;
import waka.app.workspace.DatasetSession;
import waka.core.data.AttributeSummary;
import waka.core.i18n.Strings;
import waka.core.options.OptionCatalog;
import waka.core.options.SchemeCategory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Off-screen integration tests for async dataset loading, {@link DatasetSession} multi-tab
 * switching, {@link PreprocessView} 26px attribute rows, stats, stacked {@link HistogramCanvas}
 * rendering with {@code -waka-cls1..3}, filter/remove with {@link UndoToast}, and wide-table
 * Data Preview scrollbar throttling.
 */
class PreprocessViewTest extends OffScreenApplicationTest {

    private static final Color LIGHT_CLS1 = Color.web("#3a6fd8");
    private static final Color LIGHT_CLS2 = Color.web("#c9502f");
    private static final Color LIGHT_CLS3 = Color.web("#2e9e74");

    private static final Color DARK_CLS1 = Color.web("#5b8ff9");
    private static final Color DARK_CLS2 = Color.web("#e8684a");
    private static final Color DARK_CLS3 = Color.web("#5ad8a6");

    @Test
    @DisplayName("opens iris.arff async, renders 26px attribute rows, updates stats, and paints --cls1..3 histogram")
    void loadsIrisAsyncUpdatesStatsAndDrawsClassHistogram(@TempDir Path tempDir) throws Exception {
        assertTrue(onFxThread(() -> tabs().tabs().isEmpty()),
                "workspace must start with no placeholder tabs");
        assertTrue(onFxThread(() -> treeVisible(application.shell().welcomeOpenButton())),
                "welcome open button must show when no dataset is open");
        assertEquals(Strings.get("statusBar.noDataset"),
                onFxThread(() -> statusBar().datasetTextProperty().get()));

        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        DatasetSession session = application.openDataset(irisPath).get(15, TimeUnit.SECONDS);

        assertEquals(1, onFxThread(() -> tabs().tabs().size()));
        assertEquals("iris.arff", onFxThread(() -> tabs().activeTab().title()));
        assertEquals("iris.arff (150 \u00D7 5)",
                onFxThread(() -> statusBar().datasetTextProperty().get()));
        assertFalse(onFxThread(() -> treeVisible(application.shell().welcomeOpenButton())));

        PreprocessView preprocess = preprocessView();
        assertEquals(5, onFxThread(() -> preprocess.attributeTable().getItems().size()));
        assertTrue(onFxThread(() -> preprocess.attributeTable().getColumns().size()) <= 6,
                "attribute table must remain row-based with <= 6 columns");
        assertEquals(26.0, onFxThread(() -> preprocess.attributeTable().getFixedCellSize()), FLOAT_NOISE);
        assertEquals(6, onFxThread(() -> preprocess.classAttributeCombo().getItems().size()));
        assertEquals("class", onFxThread(() -> preprocess.classAttributeCombo().getValue()));

        // Select each attribute and verify stats + class-colored histogram pixels in both themes
        for (int attrIndex = 0; attrIndex < 5; attrIndex++) {
            final int index = attrIndex;
            onFxThread(() -> preprocess.attributeTable().getSelectionModel().clearAndSelect(index));
            AttributeSummary selected = onFxThread(() ->
                    preprocess.attributeTable().getSelectionModel().getSelectedItem());
            assertNotNull(selected);
            assertEquals(index, selected.index());
            assertEquals(selected.name(), onFxThread(() ->
                    ((Label) preprocess.region().lookup(".waka-selected-attr-name")).getText()));
            assertNotNull(onFxThread(() -> preprocess.histogramCanvas().histogram()));
            assertFalse(onFxThread(() -> preprocess.histogramCanvas().histogram().bins().isEmpty()));
        }

        onFxThread(() -> preprocess.attributeTable().getSelectionModel().clearAndSelect(0));
        assertEquals("4.3", onFxThread(() ->
                ((Label) preprocess.region().lookup(".waka-stat-min")).getText()));
        assertEquals("7.9", onFxThread(() ->
                ((Label) preprocess.region().lookup(".waka-stat-max")).getText()));

        HistogramCanvas hist = preprocess.histogramCanvas();
        onFxThread(() -> {
            application.themeService().setMode(ThemeService.Mode.LIGHT);
            application.micaEnabledProperty().set(false);
            layOut();
        });
        Image lightHist = onFxThread(() -> hist.canvas().snapshot(null, null));
        assertContainsColor(lightHist, LIGHT_CLS1, "light -waka-cls1");
        assertContainsColor(lightHist, LIGHT_CLS2, "light -waka-cls2");
        assertContainsColor(lightHist, LIGHT_CLS3, "light -waka-cls3");

        onFxThread(() -> {
            application.themeService().setMode(ThemeService.Mode.DARK);
            layOut();
        });
        Image darkHist = onFxThread(() -> hist.canvas().snapshot(null, null));
        assertContainsColor(darkHist, DARK_CLS1, "dark -waka-cls1");
        assertContainsColor(darkHist, DARK_CLS2, "dark -waka-cls2");
        assertContainsColor(darkHist, DARK_CLS3, "dark -waka-cls3");

        // Changing class attribute combo updates dataset summary cleanly
        onFxThread(() -> preprocess.classAttributeCombo().getSelectionModel().select(0));
        assertEquals(-1, session.summary().classIndex());
        onFxThread(() -> preprocess.classAttributeCombo().getSelectionModel().select(5));
        assertEquals(4, session.summary().classIndex());
    }

    @Test
    @DisplayName("runs Remove filter via Toolbar Apply, enables unsaved dot, and undoes via UndoToast")
    void appliesRemoveFilterViaToolbarAndUndoesViaUndoToast(@TempDir Path tempDir) throws Exception {
        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        DatasetSession session = application.openDataset(irisPath).get(15, TimeUnit.SECONDS);
        PreprocessView preprocess = preprocessView();

        assertEquals(
                OptionCatalog.schemesFor(SchemeCategory.FILTER).stream()
                        .map(s -> s.className())
                        .toList(),
                onFxThread(() -> toolbar().schemePicker().schemes().stream()
                        .map(s -> s.className())
                        .toList()));

        onFxThread(() -> {
            toolbar().schemeProperty().set(
                    OptionCatalog.describe("weka.filters.unsupervised.attribute.Remove"));
            toolbar().optionField().setText("-R 1");
            toolbar().applyButton().fire();
        });

        waitUntil(10_000, () -> onFxThread(() ->
                !toolbar().isRunning() && preprocess.attributeTable().getItems().size() == 4));

        assertEquals(4, session.summary().numAttributes());
        assertTrue(onFxThread(() -> session.tab().unsavedProperty().get()),
                "filtering must mark the document tab unsaved");
        assertTrue(onFxThread(() -> session.tab().unsavedDot().isVisible()),
                "unsaved dot must show when the tab is not hovered");
        assertTrue(onFxThread(() -> undoToast().isShowing()),
                "UndoToast must appear after applying a filter");
        assertEquals("iris.arff (150 \u00D7 4)",
                onFxThread(() -> statusBar().datasetTextProperty().get()));
        assertFalse(onFxThread(PreprocessViewTest::hasModalDialog));

        onFxThread(() -> undoToast().undoButton().fire());

        assertFalse(onFxThread(() -> undoToast().isShowing()));
        assertEquals(5, onFxThread(() -> preprocess.attributeTable().getItems().size()));
        assertEquals(5, session.summary().numAttributes());
        assertFalse(onFxThread(() -> session.tab().unsavedProperty().get()));
        assertEquals("iris.arff (150 \u00D7 5)",
                onFxThread(() -> statusBar().datasetTextProperty().get()));
    }

    @Test
    @DisplayName("removeSelectedButton deletes selected attributes without confirmation dialog and undoes via UndoToast")
    void removesSelectedAttributesWithoutDialogAndUndoes(@TempDir Path tempDir) throws Exception {
        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        DatasetSession session = application.openDataset(irisPath).get(15, TimeUnit.SECONDS);
        PreprocessView preprocess = preprocessView();

        onFxThread(() -> preprocess.selectAttributeIndices(0));
        assertFalse(onFxThread(() -> preprocess.removeSelectedButton().isDisabled()));

        onFxThread(() -> preprocess.removeSelectedButton().fire());
        assertFalse(onFxThread(PreprocessViewTest::hasModalDialog),
                "removing attributes must never open a confirmation dialog");

        waitUntil(10_000, () -> onFxThread(() ->
                !toolbar().isRunning() && preprocess.attributeTable().getItems().size() == 4));

        assertEquals(4, session.summary().numAttributes());
        assertTrue(onFxThread(() -> session.tab().unsavedProperty().get()));
        assertTrue(onFxThread(() -> undoToast().isShowing()));

        onFxThread(() -> undoToast().undoButton().fire());

        assertEquals(5, onFxThread(() -> preprocess.attributeTable().getItems().size()));
        assertEquals(5, session.summary().numAttributes());
        assertFalse(onFxThread(() -> session.tab().unsavedProperty().get()));
    }

    @Test
    @DisplayName("displays 200x2000 synthetic ARFF as 2000 attribute rows with <= 6 columns and 26px fixed height")
    void displaysTwoThousandAttributesAsRows(@TempDir Path tempDir) throws Exception {
        Path wideAttrsFile = tempDir.resolve("wide_200x2000.arff");
        writeSyntheticNumericArff(wideAttrsFile, "wide_attrs", 200, 2_000);

        DatasetSession session = application.openDataset(wideAttrsFile).get(30, TimeUnit.SECONDS);
        assertEquals(200, session.summary().numInstances());
        assertEquals(2_000, session.summary().numAttributes());

        PreprocessView preprocess = preprocessView();
        onFxThread(this::layOut);

        assertEquals(2_000, onFxThread(() -> preprocess.attributeTable().getItems().size()));
        assertTrue(onFxThread(() -> preprocess.attributeTable().getColumns().size()) <= 6);
        assertEquals(26.0, onFxThread(() -> preprocess.attributeTable().getFixedCellSize()), FLOAT_NOISE);
    }

    @Test
    @DisplayName("throttles rapid vertical ScrollBar drag events in Data Preview when columnCount > 200")
    void throttlesDataPreviewScrollBarDragOver200Columns(@TempDir Path tempDir) throws Exception {
        Path widePreviewFile = tempDir.resolve("preview_500x250.arff");
        writeSyntheticNumericArff(widePreviewFile, "wide_preview", 500, 250);

        application.openDataset(widePreviewFile).get(30, TimeUnit.SECONDS);
        PreprocessView preprocess = preprocessView();

        onFxThread(() -> {
            preprocess.dataPreviewToggle().fire();
            layOut();
        });

        assertTrue(onFxThread(() -> preprocess.dataPreviewToggle().isSelected()));
        assertEquals(250, onFxThread(() -> preprocess.dataPreviewTable().getColumns().size()));
        assertEquals(500, onFxThread(() -> preprocess.dataPreviewTable().getItems().size()));
        assertEquals(26.0, onFxThread(() -> preprocess.dataPreviewTable().getFixedCellSize()), FLOAT_NOISE);
        assertTrue(onFxThread(() -> preprocess.dataPreviewTable().getColumns().stream()
                .noneMatch(TableColumn::isSortable)),
                "Data Preview columns must be non-sortable");

        ScrollBar vbar = onFxThread(() -> findVerticalScrollBar(preprocess.dataPreviewTable()));
        assertNotNull(vbar, "Data Preview must expose a vertical ScrollBar for 500 rows");

        int dragEvents = 30;
        onFxThread(() -> {
            Event.fireEvent(vbar, scrollBarMouseEvent(MouseEvent.MOUSE_PRESSED));
            for (int i = 1; i <= dragEvents; i++) {
                double ratio = (double) i / dragEvents;
                vbar.setValue(vbar.getMin() + ratio * (vbar.getMax() - vbar.getMin()));
            }
            Event.fireEvent(vbar, scrollBarMouseEvent(MouseEvent.MOUSE_RELEASED));
        });

        long throttledRefreshes = onFxThread(preprocess::previewThrottleRefreshCount);
        assertTrue(throttledRefreshes > 0,
                "throttled refresh must flush at least once after dragging");
        assertTrue(throttledRefreshes < dragEvents,
                "expected throttled refresh count (" + throttledRefreshes
                        + ") < drag events (" + dragEvents + ")");

        // Second drag: let the throttle timer flush mid-drag, keep dragging, and only then
        // release. The visible cells must show real values again, not throttled blanks.
        onFxThread(() -> {
            Event.fireEvent(vbar, scrollBarMouseEvent(MouseEvent.MOUSE_PRESSED));
            vbar.setValue(vbar.getMin());
        });
        Thread.sleep(400);
        onFxThread(() -> vbar.setValue((vbar.getMin() + vbar.getMax()) / 2));
        Thread.sleep(400);
        onFxThread(() -> {
            preprocess.dataPreviewTable().layout();
            Event.fireEvent(vbar, scrollBarMouseEvent(MouseEvent.MOUSE_RELEASED));
        });
        waitUntil(5_000, () -> onFxThread(() -> {
            preprocess.dataPreviewTable().layout();
            return preprocess.dataPreviewTable().lookupAll(".table-cell").stream()
                    .filter(node -> node instanceof javafx.scene.control.TableCell<?, ?>)
                    .map(node -> ((javafx.scene.control.TableCell<?, ?>) node).getText())
                    .anyMatch(text -> text != null && !text.isBlank());
        }));
    }

    @Test
    @DisplayName("switches between two concurrent open datasets and writes light/dark review snapshots")
    void switchesBetweenTwoDatasetsAndWritesSnapshots(@TempDir Path tempDir) throws Exception {
        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        Path secondPath = tempDir.resolve("mini.arff");
        writeSyntheticNumericArff(secondPath, "mini", 20, 3);

        DatasetSession first = application.openDataset(irisPath).get(15, TimeUnit.SECONDS);
        DatasetSession second = application.openDataset(secondPath).get(15, TimeUnit.SECONDS);
        PreprocessView preprocess = preprocessView();

        assertEquals(2, onFxThread(() -> tabs().tabs().size()));
        assertEquals(2, onFxThread(() -> application.workspace().sessions().size()));
        assertSame(second.tab(), onFxThread(() -> tabs().activeTab()));
        assertEquals(3, onFxThread(() -> preprocess.attributeTable().getItems().size()));
        assertEquals("mini.arff (20 \u00D7 3)",
                onFxThread(() -> statusBar().datasetTextProperty().get()));

        onFxThread(() -> tabs().activeTabProperty().set(first.tab()));
        assertSame(first.tab(), onFxThread(() -> tabs().activeTab()));
        assertEquals(5, onFxThread(() -> preprocess.attributeTable().getItems().size()));
        assertEquals("iris.arff (150 \u00D7 5)",
                onFxThread(() -> statusBar().datasetTextProperty().get()));

        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
                layOut();
            });
            Image shot = onFxThread(() -> stage().getScene().snapshot(null));
            Path out = ShellSnapshot.write(
                    shot, "s03-t03-preprocess-" + mode.name().toLowerCase(Locale.ROOT));
            assertTrue(Files.exists(out) && Files.size(out) > 0,
                    "Preprocess snapshot came out empty for " + mode);
        }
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
        throw new AssertionError("Expected pixel matching " + label + " (" + target + ") in histogram");
    }

    private static ScrollBar findVerticalScrollBar(Node table) {
        for (Node node : table.lookupAll(".scroll-bar")) {
            if (node instanceof ScrollBar bar && bar.getOrientation() == Orientation.VERTICAL) {
                return bar;
            }
        }
        return null;
    }

    private static MouseEvent scrollBarMouseEvent(EventType<MouseEvent> type) {
        return new MouseEvent(
                type,
                0, 0, 0, 0,
                MouseButton.PRIMARY, 1,
                false, false, false, false,
                type == MouseEvent.MOUSE_PRESSED, false, false,
                true, false, false,
                null);
    }

    private static boolean hasModalDialog() {
        return Window.getWindows().stream()
                .filter(Window::isShowing)
                .anyMatch(w -> w instanceof Stage s && s.getModality() != Modality.NONE);
    }

    @FunctionalInterface
    private interface Condition {
        boolean check() throws Exception;
    }

    private static void waitUntil(long timeoutMillis, Condition condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        while (System.nanoTime() < deadline) {
            if (condition.check()) {
                return;
            }
            Thread.sleep(25);
        }
        assertTrue(condition.check(), "Timed out after " + timeoutMillis + "ms");
    }

    private static Path copyIrisTo(Path tempDir, String fileName) throws IOException {
        Path target = tempDir.resolve(fileName);
        try (InputStream in = PreprocessViewTest.class.getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }

    private static void writeSyntheticNumericArff(Path file, String relation, int rows, int cols)
            throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write("@RELATION ");
            writer.write(relation);
            writer.newLine();
            for (int c = 0; c < cols; c++) {
                writer.write("@ATTRIBUTE a");
                writer.write(Integer.toString(c));
                writer.write(" NUMERIC");
                writer.newLine();
            }
            writer.write("@DATA");
            writer.newLine();
            StringBuilder line = new StringBuilder(cols * 6);
            for (int r = 0; r < rows; r++) {
                line.setLength(0);
                for (int c = 0; c < cols; c++) {
                    if (c > 0) {
                        line.append(',');
                    }
                    line.append(r + c);
                }
                writer.write(line.toString());
                writer.newLine();
            }
        }
    }

    private DocumentTabs tabs() {
        return application.shell().documentTabs();
    }

    private StatusBar statusBar() {
        return application.shell().statusBar();
    }

    private Toolbar toolbar() {
        return application.shell().toolbar();
    }

    private UndoToast undoToast() {
        return application.shell().undoToast();
    }

    private PreprocessView preprocessView() {
        return (PreprocessView) application.workspace()
                .taskView(ExplorerTask.PREPROCESS)
                .orElseThrow();
    }

    /** A node is on screen only if it and every ancestor are visible. */
    private static boolean treeVisible(javafx.scene.Node node) {
        for (javafx.scene.Node n = node; n != null; n = n.getParent()) {
            if (!n.isVisible()) {
                return false;
            }
        }
        return true;
    }
}
