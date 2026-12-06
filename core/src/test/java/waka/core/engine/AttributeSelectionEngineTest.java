package waka.core.engine;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import weka.attributeSelection.AttributeSelection;
import weka.attributeSelection.BestFirst;
import weka.attributeSelection.CfsSubsetEval;
import weka.attributeSelection.InfoGainAttributeEval;
import weka.attributeSelection.Ranker;
import weka.core.Instances;

import waka.core.data.DatasetLoader;
import waka.core.data.DatasetSummary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Engine and subprocess tests for {@link AttributeSelectionRunner}.
 */
class AttributeSelectionEngineTest {

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @Test
    void runsCfsSubsetEvalBestFirstFullAndCvViaSubprocessMatchingOracle(@TempDir Path tempDir)
            throws Exception {
        Path irisPath = copyIrisTo(tempDir);
        Instances iris = DatasetLoader.load(irisPath);

        AttributeSelection fullOracle = new AttributeSelection();
        fullOracle.setEvaluator(new CfsSubsetEval());
        fullOracle.setSearch(new BestFirst());
        fullOracle.setXval(false);
        fullOracle.SelectAttributes(iris);
        String expectedFullOutput = fullOracle.toResultsString();

        AttributeSelection cvOracle = new AttributeSelection();
        cvOracle.setEvaluator(new CfsSubsetEval());
        cvOracle.setSearch(new BestFirst());
        cvOracle.setXval(true);
        cvOracle.setFolds(10);
        cvOracle.setSeed(1);
        cvOracle.SelectAttributes(iris);
        String expectedCvOutput = cvOracle.toResultsString();

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary summary = engine.loadDataset(irisPath).get(15, TimeUnit.SECONDS);

            List<RunProgress> fullProgress = new CopyOnWriteArrayList<>();
            RunRequest fullRequest = new RunRequest(
                    "select-cfs-full",
                    TaskKind.SELECT_ATTRIBUTES,
                    summary.id(),
                    "weka.attributeSelection.CfsSubsetEval",
                    "",
                    "weka.attributeSelection.BestFirst",
                    "",
                    summary.classIndex(),
                    new EvalConfig("FULL", 10, 66.0, 1, null, List.of()),
                    ExecutionMode.SUBPROCESS);

            RunResult fullResult = engine.execute(fullRequest, fullProgress::add)
                    .future().get(30, TimeUnit.SECONDS);

            assertEquals(RunStatus.COMPLETED, fullResult.status(),
                    "Expected COMPLETED, error=" + fullResult.errorMessage());
            assertEquals(TaskKind.SELECT_ATTRIBUTES, fullResult.taskKind());
            assertEquals("weka.attributeSelection.CfsSubsetEval", fullResult.schemeClassName());
            assertEquals("weka.attributeSelection.BestFirst", fullResult.secondarySchemeClassName());
            assertTrue(fullResult.selectedAttributeIndices().contains(2),
                    "Expected petallength (index 2) to be selected, got: "
                            + fullResult.selectedAttributeIndices());
            assertTrue(fullResult.selectedAttributeIndices().contains(3),
                    "Expected petalwidth (index 3) to be selected, got: "
                            + fullResult.selectedAttributeIndices());
            assertFalse(fullResult.selectedAttributeIndices().contains(summary.classIndex()),
                    "Class attribute index must be excluded from selectedAttributeIndices");
            Double selectedCount = fullResult.metrics().get("selectedCount");
            assertNotNull(selectedCount);
            assertEquals(fullResult.selectedAttributeIndices().size(), selectedCount, 1e-9);
            assertEquals(expectedFullOutput, fullResult.verbatimOutput(),
                    "Full verbatimOutput must match AttributeSelection.toResultsString() oracle");
            assertFalse(fullProgress.isEmpty(), "Expected subprocess progress events");

            RunRequest cvRequest = new RunRequest(
                    "select-cfs-cv",
                    TaskKind.SELECT_ATTRIBUTES,
                    summary.id(),
                    "weka.attributeSelection.CfsSubsetEval",
                    "",
                    "weka.attributeSelection.BestFirst",
                    "",
                    summary.classIndex(),
                    new EvalConfig("CV", 10, 66.0, 1, null, List.of()),
                    ExecutionMode.SUBPROCESS);

            RunResult cvResult = engine.execute(cvRequest, null).future().get(30, TimeUnit.SECONDS);

            assertEquals(RunStatus.COMPLETED, cvResult.status(),
                    "Expected COMPLETED for 10-fold CV, error=" + cvResult.errorMessage());
            assertEquals(expectedCvOutput, cvResult.verbatimOutput(),
                    "10-fold CV verbatimOutput must match AttributeSelection.toResultsString() oracle");
            assertTrue(cvResult.verbatimOutput().contains("petallength"));
            assertTrue(cvResult.verbatimOutput().contains("petalwidth"));
        }
    }

    @Test
    void runsInfoGainRankerViaSubprocessMatchingOracle(@TempDir Path tempDir) throws Exception {
        Path irisPath = copyIrisTo(tempDir);
        Instances iris = DatasetLoader.load(irisPath);

        AttributeSelection oracle = new AttributeSelection();
        oracle.setEvaluator(new InfoGainAttributeEval());
        oracle.setSearch(new Ranker());
        oracle.setXval(false);
        oracle.SelectAttributes(iris);
        String expectedOutput = oracle.toResultsString();

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary summary = engine.loadDataset(irisPath).get(15, TimeUnit.SECONDS);

            RunRequest request = new RunRequest(
                    "select-infogain-ranker",
                    TaskKind.SELECT_ATTRIBUTES,
                    summary.id(),
                    "weka.attributeSelection.InfoGainAttributeEval",
                    "",
                    "weka.attributeSelection.Ranker",
                    "",
                    summary.classIndex(),
                    new EvalConfig("FULL", 10, 66.0, 1, null, List.of()),
                    ExecutionMode.SUBPROCESS);

            RunResult result = engine.execute(request, null).future().get(30, TimeUnit.SECONDS);

            assertEquals(RunStatus.COMPLETED, result.status(),
                    "Expected COMPLETED, error=" + result.errorMessage());
            assertTrue(result.selectedAttributeIndices().contains(2),
                    "Expected petallength (index 2) in ranked attributes");
            assertTrue(result.selectedAttributeIndices().contains(3),
                    "Expected petalwidth (index 3) in ranked attributes");
            assertFalse(result.selectedAttributeIndices().contains(summary.classIndex()),
                    "Class attribute index must be excluded from selectedAttributeIndices");
            assertEquals(expectedOutput, result.verbatimOutput(),
                    "InfoGain + Ranker verbatimOutput must match AttributeSelection.toResultsString()");
        }
    }

    @Test
    void returnsFailedResultForIncompatibleEvaluatorAndSearchPair(@TempDir Path tempDir)
            throws Exception {
        Path irisPath = copyIrisTo(tempDir);

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary summary = engine.loadDataset(irisPath).get(15, TimeUnit.SECONDS);

            RunRequest attrWithBestFirst = new RunRequest(
                    "select-mismatch-1",
                    TaskKind.SELECT_ATTRIBUTES,
                    summary.id(),
                    "weka.attributeSelection.InfoGainAttributeEval",
                    "",
                    "weka.attributeSelection.BestFirst",
                    "",
                    summary.classIndex(),
                    new EvalConfig("FULL", 10, 66.0, 1, null, List.of()),
                    ExecutionMode.SUBPROCESS);

            RunResult failed1 = engine.execute(attrWithBestFirst, null).future().get(30, TimeUnit.SECONDS);
            assertEquals(RunStatus.FAILED, failed1.status());
            assertFalse(failed1.errorMessage().isBlank());
            assertTrue(failed1.errorMessage().toLowerCase(Locale.ROOT).contains("ranker"),
                    "Expected error message to mention Ranker, got: " + failed1.errorMessage());

            RunRequest subsetWithRanker = new RunRequest(
                    "select-mismatch-2",
                    TaskKind.SELECT_ATTRIBUTES,
                    summary.id(),
                    "weka.attributeSelection.CfsSubsetEval",
                    "",
                    "weka.attributeSelection.Ranker",
                    "",
                    summary.classIndex(),
                    new EvalConfig("FULL", 10, 66.0, 1, null, List.of()),
                    ExecutionMode.SUBPROCESS);

            RunResult failed2 = engine.execute(subsetWithRanker, null).future().get(30, TimeUnit.SECONDS);
            assertEquals(RunStatus.FAILED, failed2.status());
            assertFalse(failed2.errorMessage().isBlank());
            assertTrue(failed2.errorMessage().toLowerCase(Locale.ROOT).contains("subset"),
                    "Expected error message to mention subset evaluator incompatibility, got: "
                            + failed2.errorMessage());
        }
    }

    @Test
    void cancelsWideAttributeSelectionSubprocessWithin1500Ms(@TempDir Path tempDir)
            throws Exception {
        Path wideArff = tempDir.resolve("wide-synthetic.arff");
        writeWideSyntheticArff(wideArff, "wide_synthetic", 2500, 45);

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary summary = engine.loadDataset(wideArff).get(20, TimeUnit.SECONDS);
            List<RunProgress> progressEvents = new CopyOnWriteArrayList<>();

            RunRequest request = new RunRequest(
                    "cancel-select-attrs",
                    TaskKind.SELECT_ATTRIBUTES,
                    summary.id(),
                    "weka.attributeSelection.CfsSubsetEval",
                    "",
                    "weka.attributeSelection.BestFirst",
                    "-D 2 -N 10",
                    summary.classIndex(),
                    new EvalConfig("CV", 10, 66.0, 1, null, List.of()),
                    ExecutionMode.SUBPROCESS);

            RunHandle handle = engine.execute(request, progressEvents::add);
            waitUntil(() -> !progressEvents.isEmpty(), 5_000);
            Thread.sleep(150);

            long cancelStartNanos = System.nanoTime();
            handle.cancel();
            RunResult result = handle.future().get(1_500, TimeUnit.MILLISECONDS);
            long cancelElapsedMillis = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - cancelStartNanos);

            assertTrue(cancelElapsedMillis < 1_500,
                    "Expected subprocess cancel under 1500ms, took " + cancelElapsedMillis + "ms");
            assertEquals(RunStatus.CANCELLED, result.status());
            assertTrue(handle.isCancelled());
            assertTrue(handle.isDone());
        }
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

    private static Path copyIrisTo(Path tempDir) throws IOException {
        Path target = tempDir.resolve("iris.arff");
        try (InputStream in = AttributeSelectionEngineTest.class
                .getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }

    private static void writeWideSyntheticArff(
            Path file, String relation, int rows, int numericCols) throws IOException {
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
                    line.append(((r * 37 + c * 19 + (r % (c + 3)) * 13) % 1000) / 10.0);
                    line.append(',');
                }
                line.append('c').append((r + (r / 7)) % 3);
                writer.write(line.toString());
                writer.newLine();
            }
        }
    }
}
