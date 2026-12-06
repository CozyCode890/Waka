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

import javafx.scene.control.TextArea;
import javafx.scene.image.Image;
import javafx.scene.text.Font;

import waka.app.shell.BottomPanel;
import waka.app.shell.ExplorerTask;
import waka.app.shell.RunBlockView;
import waka.app.shell.StatusBar;
import waka.app.shell.Toolbar;
import waka.app.tasks.ClassifyView;
import waka.app.workspace.DatasetSession;
import waka.core.engine.RunResult;
import waka.core.engine.RunStatus;
import waka.core.i18n.Strings;
import waka.core.options.OptionCatalog;
import waka.core.options.SchemeDescriptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Off-screen integration tests for {@link ClassifyView}, {@link waka.app.tasks.RunOutputPanel},
 * live subprocess execution via {@link Toolbar} Apply/Stop, {@link BottomPanel} run blocks, and
 * light/dark {@link ShellSnapshot} capture.
 */
class ClassifyViewTest extends OffScreenApplicationTest {

    private static final List<String> MONO_FAMILIES = List.of("Cascadia Mono", "Consolas");
    private static final String SILENT_FALLBACK_FAMILY = "System";

    @Test
    @DisplayName("runs J48 on iris.arff in <5 actions, populates mono output + BottomPanel, and snapshots")
    void runsJ48OnIrisPopulatesOutputAndBottomPanel(@TempDir Path tempDir) throws Exception {
        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        application.openDataset(irisPath).get(15, TimeUnit.SECONDS);

        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.CLASSIFY));

        SchemeDescriptor activeScheme = onFxThread(() -> toolbar().scheme());
        assertEquals("weka.classifiers.trees.J48", activeScheme.className());

        ClassifyView classify = classifyView();
        assertEquals("class", onFxThread(() -> classify.classAttributeCombo().getValue()));

        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        assertFalse(onFxThread(() -> toolbar().isRunning()));

        TextArea area = classify.outputPanel().verbatimArea();
        String outputText = onFxThread(() -> area.getText());
        assertTrue(outputText.contains("J48 pruned tree"),
                "output must contain J48 pruned tree, was:\n" + outputText);
        assertTrue(outputText.contains("Correctly Classified Instances"),
                "output must contain evaluation summary, was:\n" + outputText);

        assertTrue(onFxThread(() -> area.getStyleClass().contains("waka-mono")));
        String family = onFxThread(() -> {
            layOut();
            return area.getFont().getFamily();
        });
        List<String> loadable = onFxThread(Font::getFamilies);
        assertNotEquals(SILENT_FALLBACK_FAMILY, family);
        assertTrue(loadable.contains(family));
        assertTrue(MONO_FAMILIES.contains(family));

        List<RunBlockView> blocks = onFxThread(() -> bottomPanel().runBlocks());
        assertEquals(1, blocks.size(), "BottomPanel must receive one real RunBlockView");
        RunBlockView block = blocks.getFirst();
        String expectedHeader = Strings.format(
                "bottomPanel.runBlock.header",
                block.dataset(),
                block.scheme(),
                block.optionString(),
                block.startTime());
        assertEquals(expectedHeader, onFxThread(() -> block.titleLabel().getText()));
        assertEquals("iris.arff", block.dataset());
        assertEquals("J48", block.scheme());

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
            Path file = ShellSnapshot.write(wholeWindow, "s03-t04-classify-" + theme);
            assertTrue(Files.exists(file));
            assertTrue(Files.size(file) > 0);
        }
    }

    @Test
    @DisplayName("runs percentage split (66%) and training set evaluation modes cleanly")
    void runsPercentageSplitAndTrainingSetModes(@TempDir Path tempDir) throws Exception {
        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        application.openDataset(irisPath).get(15, TimeUnit.SECONDS);

        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.CLASSIFY));

        ClassifyView classify = classifyView();

        onFxThread(() -> {
            classify.evalModeCombo().getSelectionModel().select(1);
            classify.splitPercentSpinner().getValueFactory().setValue(66.0);
        });
        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        String splitOutput = onFxThread(() -> classify.outputPanel().verbatimArea().getText());
        assertTrue(splitOutput.contains("split 66.0% train"),
                "percentage split output must report 66.0% split");
        assertTrue(splitOutput.contains("Correctly Classified Instances"));

        onFxThread(() -> classify.evalModeCombo().getSelectionModel().select(2));
        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        String trainOutput = onFxThread(() -> classify.outputPanel().verbatimArea().getText());
        assertTrue(trainOutput.contains("evaluate on training data"),
                "training set output must report training evaluation");
        assertTrue(trainOutput.contains("Correctly Classified Instances"));
        assertEquals(2, onFxThread(() -> bottomPanel().runBlocks().size()));
    }

    @Test
    @DisplayName("cancels live RandomForest subprocess within 1500ms when Stop is fired")
    void cancelsLiveRandomForestSubprocessWithin1500Ms(@TempDir Path tempDir) throws Exception {
        Path largeArff = tempDir.resolve("large-synthetic.arff");
        writeLargeNominalArff(largeArff, "large_synthetic", 2500, 14);

        DatasetSession session = application.openDataset(largeArff).get(20, TimeUnit.SECONDS);

        onFxThread(() -> {
            application.workspace().activateTask(
                    ExplorerTask.CLASSIFY,
                    OptionCatalog.describe("weka.classifiers.trees.RandomForest"));
            toolbar().optionField().setText("-I 500");
        });

        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> onFxThread(() -> toolbar().isRunning()), 5_000);

        long cancelStartNanos = System.nanoTime();
        onFxThread(() -> toolbar().stopButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 1_500);
        long cancelElapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cancelStartNanos);

        assertTrue(cancelElapsedMillis < 1_500,
                "Expected cancellation under 1500ms, took " + cancelElapsedMillis + "ms");
        assertFalse(onFxThread(() -> toolbar().isRunning()));
        assertEquals(Strings.get("statusBar.cancelled"),
                onFxThread(() -> statusBar().activityTextProperty().get()));

        RunResult result = session.lastResultFor(ExplorerTask.CLASSIFY).orElseThrow();
        assertEquals(RunStatus.CANCELLED, result.status());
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
        try (InputStream in = ClassifyViewTest.class.getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }

    private static void writeLargeNominalArff(Path file, String relation, int rows, int numericCols)
            throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write("@RELATION ");
            writer.write(relation);
            writer.newLine();
            for (int c = 0; c < numericCols; c++) {
                writer.write("@ATTRIBUTE f");
                writer.write(Integer.toString(c));
                writer.write(" NUMERIC");
                writer.newLine();
            }
            writer.write("@ATTRIBUTE class {c0,c1,c2}");
            writer.newLine();
            writer.write("@DATA");
            writer.newLine();
            StringBuilder line = new StringBuilder(numericCols * 8);
            for (int r = 0; r < rows; r++) {
                line.setLength(0);
                for (int c = 0; c < numericCols; c++) {
                    line.append(((r * 31 + c * 17) % 1000) / 10.0);
                    line.append(',');
                }
                line.append('c').append(r % 3);
                writer.write(line.toString());
                writer.newLine();
            }
        }
    }

    private ClassifyView classifyView() {
        return (ClassifyView) application.workspace()
                .taskView(ExplorerTask.CLASSIFY)
                .orElseThrow();
    }

    private BottomPanel bottomPanel() {
        return application.shell().bottomPanel();
    }

    private StatusBar statusBar() {
        return application.shell().statusBar();
    }

    private Toolbar toolbar() {
        return application.shell().toolbar();
    }
}
