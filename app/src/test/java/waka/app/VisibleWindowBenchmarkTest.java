package waka.app;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import javafx.event.Event;
import javafx.event.EventType;
import javafx.geometry.Bounds;
import javafx.geometry.Orientation;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.TableView;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

import waka.app.shell.ExplorerTask;
import waka.app.tasks.PreprocessView;
import waka.app.workspace.DatasetSession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S03-T06 visible-window scroll benchmarks. Runs only when {@code -Dwaka.visible=true} is
 * explicitly passed, so standard off-screen builds skip it.
 */
@EnabledIfSystemProperty(named = WakaApplication.VISIBLE_PROPERTY, matches = "true")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class VisibleWindowBenchmarkTest extends OffScreenApplicationTest {

    private static final Duration SWEEP_DURATION = Duration.ofSeconds(4);
    private static final int WHEEL_ROWS_PER_PULSE = 3;
    private static final double WIDE_DRAG_FRACTION_PER_PULSE = 1.0 / 400.0;
    private static final long DATASET_TIMEOUT_SECONDS = 60;
    private static final long SWEEP_TIMEOUT_SECONDS = 30;

    private static final double AVG_LIMIT_100K_PREVIEW_MS = 18.0;
    private static final double AVG_LIMIT_2000_ATTRIBUTES_MS = 18.0; // 60fps budget; pulses here run at ~100Hz, so ~10ms is the floor of this meter
    private static final double AVG_LIMIT_WIDE_PREVIEW_MS = 18.0;

    private static final Map<Integer, FrameMeter.Measurement> RESULTS = new ConcurrentHashMap<>();

    @AfterAll
    static void writeBenchmarkReport() throws IOException {
        if (RESULTS.isEmpty()) {
            return;
        }
        StringBuilder report = new StringBuilder();
        report.append("Waka S03-T06 Visible Window Benchmark")
                .append(System.lineSeparator());
        report.append(String.format(
                Locale.ROOT,
                "%-44s %7s %9s %9s %9s %7s %9s%n",
                "Benchmark", "Frames", "Avg(ms)", "P95(ms)", "Max(ms)", ">25ms", "AvgFPS"));
        report.append("-".repeat(100)).append(System.lineSeparator());
        for (int order : List.of(1, 2, 3)) {
            FrameMeter.Measurement m = RESULTS.get(order);
            if (m == null) {
                continue;
            }
            report.append(String.format(
                    Locale.ROOT,
                    "%-44s %7d %9.2f %9.2f %9.2f %7d %9.1f%n",
                    m.label(),
                    m.frameCount(),
                    m.averageMillis(),
                    m.p95Millis(),
                    m.maxMillis(),
                    m.framesOver25Ms(),
                    m.averageFps()));
        }
        String text = report.toString();
        System.out.println(text);

        Path out = benchmarkReportPath();
        if (out.getParent() != null) {
            Files.createDirectories(out.getParent());
        }
        Files.writeString(out, text, StandardCharsets.UTF_8);
    }

    @Test
    @Order(1)
    @DisplayName("1. 100,000x10 ARFF Data Preview vertical scroll on visible window")
    void benchmarksDataPreview100kRows(@TempDir Path tempDir) throws Exception {
        assertTrue(WakaApplication.isVisibleRunAllowed());
        assertTrue(onFxThread(() -> stage().isShowing()));

        Path arff = tempDir.resolve("synthetic_100000x10.arff");
        writeSyntheticArff(arff, "synthetic_100k", 100_000, 9, true);

        DatasetSession session = application.openDataset(arff)
                .get(DATASET_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertEquals(100_000, session.summary().numInstances());
        assertEquals(10, session.summary().numAttributes());

        PreprocessView preprocess = preprocessView();
        onFxThread(() -> {
            application.shell().segmentedBar().activeTaskProperty().set(ExplorerTask.PREPROCESS);
            if (!preprocess.dataPreviewToggle().isSelected()) {
                preprocess.dataPreviewToggle().fire();
            }
            layOut();
        });

        assertTrue(onFxThread(() -> preprocess.dataPreviewToggle().isSelected()));
        assertEquals(100_000, onFxThread(() -> preprocess.dataPreviewTable().getItems().size()));
        assertEquals(10, onFxThread(() -> preprocess.dataPreviewTable().getColumns().size()));

        VirtualFlow<?> flow = onFxThread(() -> virtualFlow(preprocess.dataPreviewTable()));
        double[] movedPixels = { 0.0 };

        FrameMeter.Measurement measurement = runSweep(
                "1. DataPreview 100,000x10 (VirtualFlow)",
                (direction, progress) -> movedPixels[0] += Math.abs(
                        flow.scrollPixels(direction * WHEEL_ROWS_PER_PULSE * Geometry.ROW_HEIGHT)));

        RESULTS.put(1, measurement);
        System.out.println("[S03-T06] " + measurement);

        captureReviewSnapshot("s03-t06-preview-100k");

        assertTrue(movedPixels[0] > 0.0, "Data Preview must actually scroll during benchmark");
        assertTrue(measurement.averageMillis() <= AVG_LIMIT_100K_PREVIEW_MS,
                String.format(Locale.ROOT,
                        "100k Data Preview avg %.2fms exceeded %.1fms baseline",
                        measurement.averageMillis(), AVG_LIMIT_100K_PREVIEW_MS));
    }

    @Test
    @Order(2)
    @DisplayName("2. 200x2,000 ARFF Attribute Table vertical scroll on visible window")
    void benchmarksAttributeTable2000Rows(@TempDir Path tempDir) throws Exception {
        assertTrue(WakaApplication.isVisibleRunAllowed());
        assertTrue(onFxThread(() -> stage().isShowing()));

        Path arff = tempDir.resolve("synthetic_200x2000.arff");
        writeSyntheticArff(arff, "synthetic_200x2000", 200, 2_000, false);

        DatasetSession session = application.openDataset(arff)
                .get(DATASET_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertEquals(200, session.summary().numInstances());
        assertEquals(2_000, session.summary().numAttributes());

        PreprocessView preprocess = preprocessView();
        onFxThread(() -> {
            application.shell().segmentedBar().activeTaskProperty().set(ExplorerTask.PREPROCESS);
            if (preprocess.dataPreviewToggle().isSelected()) {
                preprocess.dataPreviewToggle().fire();
            }
            layOut();
        });

        assertFalse(onFxThread(() -> preprocess.dataPreviewToggle().isSelected()));
        assertEquals(2_000, onFxThread(() -> preprocess.attributeTable().getItems().size()));
        assertEquals(26.0, onFxThread(() -> preprocess.attributeTable().getFixedCellSize()),
                FLOAT_NOISE);

        VirtualFlow<?> flow = onFxThread(() -> virtualFlow(preprocess.attributeTable()));
        double[] movedPixels = { 0.0 };

        FrameMeter.Measurement measurement = runSweep(
                "2. AttributeTable 200x2,000 (26px rows)",
                (direction, progress) -> movedPixels[0] += Math.abs(
                        flow.scrollPixels(direction * WHEEL_ROWS_PER_PULSE * Geometry.ROW_HEIGHT)));

        RESULTS.put(2, measurement);
        System.out.println("[S03-T06] " + measurement);

        captureReviewSnapshot("s03-t06-attributes-2000");

        assertTrue(movedPixels[0] > 0.0, "Attribute table must actually scroll during benchmark");
        assertTrue(measurement.averageMillis() <= AVG_LIMIT_2000_ATTRIBUTES_MS,
                String.format(Locale.ROOT,
                        "2,000-attribute table avg %.2fms exceeded %.1fms baseline",
                        measurement.averageMillis(), AVG_LIMIT_2000_ATTRIBUTES_MS));
    }

    @Test
    @Order(3)
    @DisplayName("3. 300x300 wide Data Preview throttled ScrollBar drag on visible window")
    void benchmarksWideDataPreviewScrollBarDrag(@TempDir Path tempDir) throws Exception {
        assertTrue(WakaApplication.isVisibleRunAllowed());
        assertTrue(onFxThread(() -> stage().isShowing()));

        Path arff = tempDir.resolve("synthetic_300x300.arff");
        writeSyntheticArff(arff, "synthetic_300x300", 300, 300, false);

        DatasetSession session = application.openDataset(arff)
                .get(DATASET_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertEquals(300, session.summary().numInstances());
        assertEquals(300, session.summary().numAttributes());

        PreprocessView preprocess = preprocessView();
        onFxThread(() -> {
            application.shell().segmentedBar().activeTaskProperty().set(ExplorerTask.PREPROCESS);
            if (!preprocess.dataPreviewToggle().isSelected()) {
                preprocess.dataPreviewToggle().fire();
            }
            layOut();
        });

        assertTrue(onFxThread(() -> preprocess.dataPreviewToggle().isSelected()));
        assertEquals(300, onFxThread(() -> preprocess.dataPreviewTable().getItems().size()));
        assertEquals(300, onFxThread(() -> preprocess.dataPreviewTable().getColumns().size()));

        ScrollBar vbar = onFxThread(() -> findVerticalScrollBar(preprocess.dataPreviewTable()));
        assertNotNull(vbar, "Wide Data Preview must expose a vertical ScrollBar for 300 rows");

        double[] movedValue = { 0.0 };
        CompletableFuture<FrameMeter.Measurement> future = new CompletableFuture<>();
        onFxThread(() -> {
            double min = vbar.getMin();
            double max = vbar.getMax();
            double step = (max - min) * WIDE_DRAG_FRACTION_PER_PULSE;
            vbar.setValue(min);
            layOut();

            Node dragTarget = scrollBarDragTarget(vbar);
            Event.fireEvent(dragTarget, scrollBarMouseEvent(dragTarget, MouseEvent.MOUSE_PRESSED));

            FrameMeter.sweep(
                    "3. Wide DataPreview 300x300 (ScrollBar drag)",
                    SWEEP_DURATION,
                    (direction, progress) -> {
                        double before = vbar.getValue();
                        double next = Math.clamp(before + direction * step, min, max);
                        vbar.setValue(next);
                        movedValue[0] += Math.abs(vbar.getValue() - before);
                    },
                    measurement -> {
                        Event.fireEvent(dragTarget,
                                scrollBarMouseEvent(dragTarget, MouseEvent.MOUSE_RELEASED));
                        future.complete(measurement);
                    },
                    error -> {
                        Event.fireEvent(dragTarget,
                                scrollBarMouseEvent(dragTarget, MouseEvent.MOUSE_RELEASED));
                        future.completeExceptionally(error);
                    });
        });

        FrameMeter.Measurement measurement = future.get(SWEEP_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        RESULTS.put(3, measurement);
        System.out.println("[S03-T06] " + measurement);

        captureReviewSnapshot("s03-t06-wide-preview-300x300");

        assertTrue(movedValue[0] > 0.0, "Vertical ScrollBar value must move during drag benchmark");
        assertTrue(onFxThread(() -> preprocess.previewThrottleRefreshCount()) > 0,
                "Wide-table drag (>200 columns) must activate and flush throttle refreshes");
        assertTrue(measurement.averageMillis() <= AVG_LIMIT_WIDE_PREVIEW_MS,
                String.format(Locale.ROOT,
                        "300x300 wide Data Preview drag avg %.2fms exceeded %.1fms baseline",
                        measurement.averageMillis(), AVG_LIMIT_WIDE_PREVIEW_MS));
    }

    private FrameMeter.Measurement runSweep(String label, FrameMeter.FrameAction action)
            throws Exception {
        CompletableFuture<FrameMeter.Measurement> future = new CompletableFuture<>();
        onFxThread(() -> FrameMeter.sweep(
                label,
                SWEEP_DURATION,
                action,
                measurement -> future.complete(measurement),
                error -> future.completeExceptionally(error)));
        return future.get(SWEEP_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private void captureReviewSnapshot(String name) throws Exception {
        Image shot = onFxThread(() -> {
            application.micaEnabledProperty().set(false);
            layOut();
            return stage().getScene().snapshot(null);
        });
        Path file = ShellSnapshot.write(shot, name);
        assertTrue(Files.exists(file), "Expected snapshot file " + file);
        assertTrue(Files.size(file) > 0, "Expected non-empty snapshot file " + file);
    }

    private PreprocessView preprocessView() {
        return (PreprocessView) application.workspace()
                .taskView(ExplorerTask.PREPROCESS)
                .orElseThrow();
    }

    private static VirtualFlow<?> virtualFlow(TableView<?> table) {
        Node found = table.lookup(".virtual-flow");
        if (!(found instanceof VirtualFlow<?> flow)) {
            throw new IllegalStateException("No VirtualFlow found under TableView; was it laid out?");
        }
        return flow;
    }

    private static ScrollBar findVerticalScrollBar(Node table) {
        for (Node node : table.lookupAll(".scroll-bar")) {
            if (node instanceof ScrollBar bar && bar.getOrientation() == Orientation.VERTICAL) {
                return bar;
            }
        }
        return null;
    }

    private static Node scrollBarDragTarget(ScrollBar bar) {
        Node thumb = bar.lookup(".thumb");
        return thumb != null ? thumb : bar;
    }

    private static MouseEvent scrollBarMouseEvent(Node target, EventType<MouseEvent> type) {
        Bounds bounds = target.getBoundsInLocal();
        double localX = bounds.getMinX() + bounds.getWidth() / 2.0;
        double localY = bounds.getMinY() + bounds.getHeight() / 2.0;
        Point2D scenePos = target.localToScene(localX, localY);
        Point2D screenPos = target.localToScreen(localX, localY);
        double sceneX = scenePos != null ? scenePos.getX() : 0.0;
        double sceneY = scenePos != null ? scenePos.getY() : 0.0;
        double screenX = screenPos != null ? screenPos.getX() : 0.0;
        double screenY = screenPos != null ? screenPos.getY() : 0.0;
        return new MouseEvent(
                type,
                sceneX, sceneY,
                screenX, screenY,
                MouseButton.PRIMARY, 1,
                false, false, false, false,
                type == MouseEvent.MOUSE_PRESSED, false, false,
                true, false, false,
                null);
    }

    private static void writeSyntheticArff(
            Path file,
            String relation,
            int rows,
            int numericCols,
            boolean withNominalClass) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write("@RELATION ");
            writer.write(relation);
            writer.newLine();
            for (int c = 0; c < numericCols; c++) {
                writer.write("@ATTRIBUTE a");
                writer.write(Integer.toString(c));
                writer.write(" NUMERIC");
                writer.newLine();
            }
            if (withNominalClass) {
                writer.write("@ATTRIBUTE class {c0,c1,c2}");
                writer.newLine();
            }
            writer.write("@DATA");
            writer.newLine();
            StringBuilder line = new StringBuilder(numericCols * 6 + 8);
            for (int r = 0; r < rows; r++) {
                line.setLength(0);
                for (int c = 0; c < numericCols; c++) {
                    if (c > 0) {
                        line.append(',');
                    }
                    line.append((r + c) % 100);
                }
                if (withNominalClass) {
                    line.append(",c").append(r % 3);
                }
                writer.write(line.toString());
                writer.newLine();
            }
        }
    }

    private static Path benchmarkReportPath() {
        if (Files.isDirectory(Path.of("app")) && !Files.isDirectory(Path.of("src"))) {
            return Path.of("app", "target", "visible-benchmark.txt");
        }
        return Path.of("target", "visible-benchmark.txt");
    }
}
