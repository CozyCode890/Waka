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
import weka.associations.Apriori;
import weka.clusterers.ClusterEvaluation;
import weka.clusterers.SimpleKMeans;
import weka.core.Instances;
import weka.core.Utils;
import weka.filters.Filter;
import weka.filters.unsupervised.attribute.Discretize;

import waka.core.data.DatasetLoader;
import waka.core.data.DatasetSummary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Engine and subprocess tests for {@link ClusterRunner} and {@link AssociateRunner}.
 */
class ClusterAndAssociateEngineTest {

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @Test
    void runsSimpleKMeansViaSubprocessMatchingClusterEvaluationOracle(@TempDir Path tempDir)
            throws Exception {
        Path irisPath = copyIrisTo(tempDir);

        Instances iris = DatasetLoader.load(irisPath);
        iris.setClassIndex(-1);
        SimpleKMeans oracleKMeans = new SimpleKMeans();
        oracleKMeans.setOptions(Utils.splitOptions("-N 3"));
        oracleKMeans.buildClusterer(iris);
        ClusterEvaluation oracleEval = new ClusterEvaluation();
        oracleEval.setClusterer(oracleKMeans);
        oracleEval.evaluateClusterer(iris);
        String expectedEvalOutput = oracleEval.clusterResultsToString();

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary summary = engine.loadDataset(irisPath).get(15, TimeUnit.SECONDS);
            List<RunProgress> progressEvents = new CopyOnWriteArrayList<>();

            RunRequest request = new RunRequest(
                    "cluster-kmeans",
                    TaskKind.CLUSTER,
                    summary.id(),
                    "weka.clusterers.SimpleKMeans",
                    "-N 3",
                    "",
                    "",
                    summary.classIndex(),
                    new EvalConfig("TRAINING_SET", 10, 66.0, 1, null, List.of()),
                    ExecutionMode.SUBPROCESS);

            RunHandle handle = engine.execute(request, progressEvents::add);
            RunResult result = handle.future().get(30, TimeUnit.SECONDS);

            assertEquals(RunStatus.COMPLETED, result.status(),
                    "Expected COMPLETED, error=" + result.errorMessage());
            assertEquals(TaskKind.CLUSTER, result.taskKind());
            Double numClusters = result.metrics().get("numClusters");
            assertNotNull(numClusters, "Expected numClusters metric");
            assertEquals(3.0, numClusters, 1e-9);
            assertTrue(result.verbatimOutput().contains(oracleKMeans.toString()),
                    "Verbatim output must include SimpleKMeans model output");
            assertTrue(result.verbatimOutput().contains(expectedEvalOutput),
                    "Verbatim output must match ClusterEvaluation.clusterResultsToString()");
            assertFalse(progressEvents.isEmpty(), "Expected subprocess progress events");
        }
    }

    @Test
    void runsClassesToClustersViaSubprocessReportingIncorrectlyClusteredPct(@TempDir Path tempDir)
            throws Exception {
        Path irisPath = copyIrisTo(tempDir);

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary summary = engine.loadDataset(irisPath).get(15, TimeUnit.SECONDS);
            RunRequest request = new RunRequest(
                    "cluster-classes-to-clusters",
                    TaskKind.CLUSTER,
                    summary.id(),
                    "weka.clusterers.SimpleKMeans",
                    "-N 3",
                    "",
                    "",
                    summary.classIndex(),
                    new EvalConfig("CLASSES_TO_CLUSTERS", 10, 66.0, 1, null, List.of()),
                    ExecutionMode.SUBPROCESS);

            RunResult result = engine.execute(request, null).future().get(30, TimeUnit.SECONDS);

            assertEquals(RunStatus.COMPLETED, result.status(),
                    "Expected COMPLETED, error=" + result.errorMessage());
            assertEquals(3.0, result.metrics().get("numClusters"), 1e-9);
            assertNotNull(result.metrics().get("incorrectlyClusteredPct"),
                    "Expected incorrectlyClusteredPct metric for classes-to-clusters evaluation");
            assertTrue(result.verbatimOutput().contains("Incorrectly clustered instances"),
                    "Verbatim output must include classes-to-clusters summary");
        }
    }

    @Test
    void returnsFailedResultWithNumericAttributesMessageForAprioriOnRawIris(@TempDir Path tempDir)
            throws Exception {
        Path irisPath = copyIrisTo(tempDir);

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary summary = engine.loadDataset(irisPath).get(15, TimeUnit.SECONDS);
            RunRequest request = new RunRequest(
                    "associate-raw-iris",
                    TaskKind.ASSOCIATE,
                    summary.id(),
                    "weka.associations.Apriori",
                    "",
                    "",
                    "",
                    summary.classIndex(),
                    new EvalConfig("TRAINING_SET", 10, 66.0, 1, null, List.of()),
                    ExecutionMode.SUBPROCESS);

            RunResult result = engine.execute(request, null).future().get(30, TimeUnit.SECONDS);

            assertEquals(RunStatus.FAILED, result.status());
            assertEquals(TaskKind.ASSOCIATE, result.taskKind());
            assertFalse(result.errorMessage().isBlank(), "Expected non-blank error message");
            assertTrue(result.errorMessage().toLowerCase(Locale.ROOT).contains("numeric"),
                    "Expected errorMessage to mention numeric attributes, got: "
                            + result.errorMessage());
        }
    }

    @Test
    void runsAprioriAfterDiscretizeMatchingWekaOracle(@TempDir Path tempDir) throws Exception {
        Path irisPath = copyIrisTo(tempDir);

        Instances iris = DatasetLoader.load(irisPath);
        Discretize discretize = new Discretize();
        discretize.setInputFormat(iris);
        Instances discretizedIris = Filter.useFilter(iris, discretize);
        Apriori oracleApriori = new Apriori();
        oracleApriori.buildAssociations(discretizedIris);
        String expectedApriori = oracleApriori.toString();

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary loaded = engine.loadDataset(irisPath).get(15, TimeUnit.SECONDS);
            DatasetSummary discretized = engine.applyFilter(
                    loaded.id(),
                    "weka.filters.unsupervised.attribute.Discretize",
                    "").get(15, TimeUnit.SECONDS);

            RunRequest request = new RunRequest(
                    "associate-discretized-iris",
                    TaskKind.ASSOCIATE,
                    discretized.id(),
                    "weka.associations.Apriori",
                    "",
                    "",
                    "",
                    discretized.classIndex(),
                    new EvalConfig("TRAINING_SET", 10, 66.0, 1, null, List.of()),
                    ExecutionMode.SUBPROCESS);

            RunResult result = engine.execute(request, null).future().get(30, TimeUnit.SECONDS);

            assertEquals(RunStatus.COMPLETED, result.status(),
                    "Expected COMPLETED, error=" + result.errorMessage());
            assertTrue(result.verbatimOutput().contains("Best rules found:"),
                    "Expected 'Best rules found:' in verbatimOutput");
            assertTrue(result.verbatimOutput().contains(expectedApriori),
                    "Verbatim output must match Apriori.toString() oracle");
            Double numRules = result.metrics().get("numRules");
            assertNotNull(numRules);
            assertTrue(numRules > 0.0, "Expected at least one association rule");
        }
    }

    @Test
    void cancelsEmClusterSubprocessWithin1500Ms(@TempDir Path tempDir) throws Exception {
        Path largeArff = tempDir.resolve("large-em.arff");
        writeLargeNumericArff(largeArff, "large_em", 2500, 12);

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary summary = engine.loadDataset(largeArff).get(20, TimeUnit.SECONDS);
            List<RunProgress> progressEvents = new CopyOnWriteArrayList<>();

            RunRequest request = new RunRequest(
                    "cancel-em",
                    TaskKind.CLUSTER,
                    summary.id(),
                    "weka.clusterers.EM",
                    "-N -1 -I 200",
                    "",
                    "",
                    -1,
                    new EvalConfig("TRAINING_SET", 10, 66.0, 1, null, List.of()),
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
        try (InputStream in = ClusterAndAssociateEngineTest.class
                .getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }

    private static void writeLargeNumericArff(Path file, String relation, int rows, int cols)
            throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write("@RELATION ");
            writer.write(relation);
            writer.newLine();
            for (int c = 0; c < cols; c++) {
                writer.write("@ATTRIBUTE f");
                writer.write(Integer.toString(c));
                writer.write(" NUMERIC");
                writer.newLine();
            }
            writer.write("@DATA");
            writer.newLine();
            StringBuilder line = new StringBuilder(cols * 8);
            for (int r = 0; r < rows; r++) {
                line.setLength(0);
                for (int c = 0; c < cols; c++) {
                    if (c > 0) {
                        line.append(',');
                    }
                    line.append(((r * 37 + c * 19) % 1000) / 10.0);
                }
                writer.write(line.toString());
                writer.newLine();
            }
        }
    }
}
