package waka.app;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javafx.scene.control.TextArea;
import javafx.scene.image.Image;
import javafx.scene.text.Font;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import waka.app.shell.ExplorerTask;
import waka.app.shell.Toolbar;
import waka.app.tasks.AssociateView;
import waka.app.tasks.ClassifyView;
import waka.app.tasks.ClusterView;
import waka.app.tasks.PreprocessView;
import waka.app.tasks.SelectAttributesView;
import waka.app.tasks.VisualizeView;
import waka.app.workspace.DatasetSession;
import waka.core.data.AttributeType;
import waka.core.options.OptionCatalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S03/S04 exit evidence suite covering:
 * <ul>
 *   <li>Under-5-click iris.arff -&gt; Classify -&gt; J48 -&gt; Apply -&gt; {@code J48 pruned tree}.</li>
 *   <li>Verbatim {@code .waka-mono} ({@code Consolas}) audit across all five result screens:
 *       Classify, Cluster, Associate (after Discretize), Select attributes, and Visualize.</li>
 *   <li>Off-screen evidence for S03-T06: asynchronous 100,000x10 ARFF loading with responsive FX
 *       thread and 200x2,000 ARFF rendered as 2,000 26px rows in Preprocess, plus Light/Dark
 *       {@link ShellSnapshot} captures.</li>
 * </ul>
 */
class S03S04ExitEvidenceTest extends OffScreenApplicationTest {

    private static final List<String> MONO_FAMILIES = List.of("Cascadia Mono", "Consolas");
    private static final String SILENT_FALLBACK_FAMILY = "System";

    @Test
    @DisplayName("verifies <5-click J48 workflow, verbatim Consolas across all 5 result screens, and Visualize snapshots")
    void auditsLessThanFiveClickWorkflowFiveVerbatimScreensAndVisualizeSnapshots(@TempDir Path tempDir)
            throws Exception {
        // 1. <5-click workflow: open iris.arff -> Classify -> J48 -> Apply -> J48 pruned tree
        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        DatasetSession session = application.openDataset(irisPath).get(15, TimeUnit.SECONDS);

        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.CLASSIFY));
        assertEquals("weka.classifiers.trees.J48",
                onFxThread(() -> toolbar().scheme().className()));

        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        ClassifyView classify = taskView(ExplorerTask.CLASSIFY, ClassifyView.class);
        TextArea classifyArea = classify.outputPanel().verbatimArea();
        String classifyText = onFxThread(() -> classifyArea.getText());
        assertTrue(classifyText.contains("J48 pruned tree"),
                "Classify output must contain 'J48 pruned tree', was:\n" + classifyText);
        assertTrue(classifyText.contains("Correctly Classified Instances"));
        assertMonoFont(classifyArea, "Classify");

        // 2. Cluster: SimpleKMeans verbatim output + Consolas audit
        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.CLUSTER));
        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        ClusterView cluster = taskView(ExplorerTask.CLUSTER, ClusterView.class);
        TextArea clusterArea = cluster.outputPanel().verbatimArea();
        String clusterText = onFxThread(() -> clusterArea.getText());
        assertTrue(clusterText.contains("SimpleKMeans"),
                "Cluster output must contain 'SimpleKMeans', was:\n" + clusterText);
        assertTrue(clusterText.contains("Clustered Instances"));
        assertMonoFont(clusterArea, "Cluster");

        // 3. Select attributes: CfsSubsetEval + BestFirst verbatim output + Consolas audit
        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.SELECT_ATTRIBUTES));
        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        SelectAttributesView selectAttr = taskView(
                ExplorerTask.SELECT_ATTRIBUTES, SelectAttributesView.class);
        TextArea selectAttrArea = selectAttr.outputPanel().verbatimArea();
        String selectAttrText = onFxThread(() -> selectAttrArea.getText());
        assertTrue(selectAttrText.contains("Selected attributes:"),
                "Select attributes output must contain 'Selected attributes:', was:\n" + selectAttrText);
        assertTrue(selectAttrText.contains("Best first."),
                "Select attributes output must contain exact Weka text 'Best first.', was:\n"
                        + selectAttrText);
        assertMonoFont(selectAttrArea, "Select attributes");

        // 4. Visualize (before Discretize so continuous petal attributes remain numeric) + snapshots
        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.VISUALIZE));
        VisualizeView visualize = taskView(ExplorerTask.VISUALIZE, VisualizeView.class);
        onFxThread(() -> {
            visualize.xAxisCombo().getSelectionModel().select("petallength");
            visualize.yAxisCombo().getSelectionModel().select("petalwidth");
            visualize.colorAxisCombo().getSelectionModel().select("class");
            layOut();
        });

        TextArea visualizeArea = visualize.verbatimSummaryArea();
        String visualizeText = onFxThread(() -> visualizeArea.getText());
        assertFalse(visualizeText.isBlank(), "Visualize summary must not be blank");
        assertTrue(visualizeText.contains("petallength"));
        assertTrue(visualizeText.contains("petalwidth"));
        assertMonoFont(visualizeArea, "Visualize");

        captureSnapshots("s03-s04-visualize");

        // 5. Associate after Discretize: verbatim Apriori rules + Consolas audit
        onFxThread(() -> application.workspace().activateTask(
                ExplorerTask.PREPROCESS,
                OptionCatalog.describe("weka.filters.unsupervised.attribute.Discretize")));
        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> onFxThread(() ->
                !toolbar().isRunning()
                        && session.summary().attributes().stream()
                                .noneMatch(attr -> attr.type() == AttributeType.NUMERIC)),
                20_000);

        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.ASSOCIATE));
        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        AssociateView associate = taskView(ExplorerTask.ASSOCIATE, AssociateView.class);
        TextArea associateArea = associate.outputPanel().verbatimArea();
        String associateText = onFxThread(() -> associateArea.getText());
        assertTrue(associateText.contains("Best rules found:"),
                "Associate output after Discretize must contain 'Best rules found:', was:\n"
                        + associateText);
        assertMonoFont(associateArea, "Associate");

        assertFalse(onFxThread(() -> hasModalDialog()),
                "Exit evidence flow must never open a modal dialog");
    }

    @Test
    @DisplayName("proves S03-T06 off-screen evidence: async 100,000x10 load keeps FX thread responsive and 200x2,000 renders 2,000 26px rows")
    void provesS03T06OffScreenAsync100kAndWide2000Attributes(@TempDir Path tempDir) throws Exception {
        // 1. 100,000 x 10 synthetic ARFF async load + FX thread responsiveness check
        Path largeArff = tempDir.resolve("synthetic_100000x10.arff");
        writeSyntheticArff(largeArff, "synthetic_100k", 100_000, 9, true);

        CompletableFuture<DatasetSession> loadFuture = application.openDataset(largeArff);
        AtomicInteger fxPings = new AtomicInteger(0);
        for (int i = 0; i < 3; i++) {
            long startNanos = System.nanoTime();
            onFxThread(() -> fxPings.incrementAndGet());
            long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
            assertTrue(elapsedMillis < 2_000,
                    "FX thread stalled during async 100,000x10 dataset load: " + elapsedMillis + "ms");
        }
        assertEquals(3, fxPings.get(), "FX thread must continue processing events during load");

        DatasetSession largeSession = loadFuture.get(60, TimeUnit.SECONDS);
        assertEquals(100_000, largeSession.summary().numInstances());
        assertEquals(10, largeSession.summary().numAttributes());

        // 2. 200 x 2,000 synthetic ARFF rendered in Preprocess as 2,000 rows of 26px height
        Path wideArff = tempDir.resolve("synthetic_200x2000.arff");
        writeSyntheticArff(wideArff, "synthetic_200x2000", 200, 2_000, false);

        DatasetSession wideSession = application.openDataset(wideArff).get(60, TimeUnit.SECONDS);
        assertEquals(200, wideSession.summary().numInstances());
        assertEquals(2_000, wideSession.summary().numAttributes());

        onFxThread(() -> {
            application.shell().segmentedBar().activeTaskProperty().set(ExplorerTask.PREPROCESS);
            layOut();
        });

        PreprocessView preprocess = taskView(ExplorerTask.PREPROCESS, PreprocessView.class);
        assertEquals(2_000, onFxThread(() -> preprocess.attributeTable().getItems().size()));
        assertEquals(26.0, onFxThread(() -> preprocess.attributeTable().getFixedCellSize()), FLOAT_NOISE);
        assertTrue(onFxThread(() -> preprocess.attributeTable().getColumns().size()) <= 6,
                "Preprocess attribute table must stay row-based with <= 6 columns");

        captureSnapshots("s03-t06-evidence-2000attr");
    }

    private void assertMonoFont(TextArea area, String screenName) throws Exception {
        assertTrue(onFxThread(() -> area.getStyleClass().contains("waka-mono")),
                screenName + " output area must carry .waka-mono");
        String family = onFxThread(() -> {
            layOut();
            return area.getFont().getFamily();
        });
        List<String> loadable = onFxThread(() -> Font.getFamilies());
        assertNotEquals(SILENT_FALLBACK_FAMILY, family,
                screenName + " mono font must not silently fall back to System");
        assertTrue(loadable.contains(family),
                screenName + " resolved font '" + family + "' must be loadable");
        assertTrue(MONO_FAMILIES.contains(family),
                screenName + " font '" + family + "' must be in " + MONO_FAMILIES);
    }

    private void captureSnapshots(String baseName) throws Exception {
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
            Path file = ShellSnapshot.write(wholeWindow, baseName + "-" + theme);
            assertTrue(Files.exists(file), "Expected snapshot file " + file);
            assertTrue(Files.size(file) > 0, "Expected non-empty snapshot file " + file);
        }
    }

    private static boolean hasModalDialog() {
        return Window.getWindows().stream()
                .filter(Window::isShowing)
                .anyMatch(w -> w instanceof Stage s && s.getModality() != Modality.NONE);
    }

    @FunctionalInterface
    private interface Check {
        boolean check() throws Exception;
    }

    private static void waitUntil(Check condition, long timeoutMillis) throws Exception {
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
        try (InputStream in = S03S04ExitEvidenceTest.class
                .getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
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

    private <T> T taskView(ExplorerTask task, Class<T> type) {
        return type.cast(application.workspace().taskView(task).orElseThrow());
    }

    private Toolbar toolbar() {
        return application.shell().toolbar();
    }
}
