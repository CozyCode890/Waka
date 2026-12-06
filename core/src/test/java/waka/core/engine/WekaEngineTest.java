package waka.core.engine;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import weka.classifiers.Evaluation;
import weka.classifiers.trees.J48;
import weka.core.Instances;
import weka.core.Utils;

import waka.core.data.DatasetLoader;
import waka.core.data.DatasetSummary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WekaEngineTest {

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @Test
    void runsJ48TenFoldCvMatchingWekaOracleInBothInProcessAndSubprocessModes(@TempDir Path tempDir)
            throws Exception {
        Path irisPath = copyIrisTo(tempDir);

        Instances iris = DatasetLoader.load(irisPath);
        J48 oracleJ48 = new J48();
        oracleJ48.setOptions(Utils.splitOptions("-C 0.25 -M 2"));
        Evaluation oracleEval = new Evaluation(iris);
        oracleEval.crossValidateModel(oracleJ48, iris, 10, new Random(1));

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary summary = engine.loadDataset(irisPath).get(15, TimeUnit.SECONDS);

            for (ExecutionMode mode : List.of(ExecutionMode.IN_PROCESS, ExecutionMode.SUBPROCESS)) {
                List<RunProgress> progressEvents = new CopyOnWriteArrayList<>();
                RunRequest request = new RunRequest(
                        "run-" + mode.name().toLowerCase(Locale.ROOT),
                        TaskKind.CLASSIFY,
                        summary.id(),
                        "weka.classifiers.trees.J48",
                        "-C 0.25 -M 2",
                        "",
                        "",
                        summary.classIndex(),
                        new EvalConfig("CROSS_VALIDATION", 10, 66.0, 1, null, List.of()),
                        mode);

                RunHandle handle = engine.execute(request, progressEvents::add);
                RunResult result = handle.future().get(30, TimeUnit.SECONDS);

                assertEquals(RunStatus.COMPLETED, result.status(),
                        "Expected COMPLETED in " + mode + ", error=" + result.errorMessage());
                assertTrue(handle.isDone());
                assertFalse(handle.isCancelled());
                assertEquals("-C 0.25 -M 2", result.canonicalOptionString());
                assertEquals(summary.fingerprint(), result.datasetFingerprint());
                assertTrue(result.verbatimOutput().contains("J48 pruned tree"),
                        "Verbatim output missing J48 tree in " + mode);
                assertFalse(result.treeDotGraph().isBlank(),
                        "Expected DOT tree graph for J48 in " + mode);
                assertFalse(progressEvents.isEmpty(),
                        "Expected progress events in " + mode);

                assertMetricMatches(oracleEval.pctCorrect(), result, "accuracyPct", mode);
                assertMetricMatches(oracleEval.kappa(), result, "kappa", mode);
                assertMetricMatches(oracleEval.meanAbsoluteError(), result, "mae", mode);
                assertMetricMatches(oracleEval.rootMeanSquaredError(), result, "rmse", mode);
            }
        }
    }

    private static void assertMetricMatches(
            double expected, RunResult result, String metricKey, ExecutionMode mode) {
        Double actual = result.metrics().get(metricKey);
        assertNotNull(actual, "Missing metric '" + metricKey + "' in " + mode);
        assertEquals(expected, actual, 1e-9,
                "Metric '" + metricKey + "' mismatch in " + mode);
    }

    private static Path copyIrisTo(Path tempDir) throws IOException {
        Path target = tempDir.resolve("iris.arff");
        try (InputStream in = WekaEngineTest.class.getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }
}
