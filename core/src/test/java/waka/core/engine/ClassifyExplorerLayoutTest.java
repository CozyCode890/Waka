package waka.core.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import waka.core.data.DatasetSummary;

/**
 * The Classify output must read like Explorer's Classify panel: build time, the evaluation-mode
 * header, then Weka's own summary, with numbers identical to Weka's command-line evaluation.
 */
class ClassifyExplorerLayoutTest {

    @Test
    void crossValidationOutputHasExplorerHeadersAndWekaNumbers(@TempDir Path tempDir) throws Exception {
        Path iris = copyIris(tempDir);
        // Weka's command-line path keeps its input file open on Windows, so it reads the
        // classpath copy instead of the temp copy that must be deleted afterwards.
        Path classpathIris = Path.of(
                ClassifyExplorerLayoutTest.class.getResource("/datasets/iris.arff").toURI());
        String wekaCli = weka.classifiers.Evaluation.evaluateModel(
                new weka.classifiers.trees.J48(),
                new String[] {"-t", classpathIris.toString(), "-C", "0.25", "-M", "2"});

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary summary = engine.loadDataset(iris).get(15, TimeUnit.SECONDS);
            String waka = run(engine, summary, "CROSS_VALIDATION");

            assertTrue(waka.contains("Time taken to build model: "), waka);
            assertTrue(waka.contains("=== Stratified cross-validation ===\n=== Summary ==="), waka);
            // The command line prints a training-set evaluation first, so compare from its
            // cross-validation section onward. Only Explorer adds the "=== Summary ===" title.
            String cliCv = wekaCli.substring(wekaCli.indexOf("=== Stratified cross-validation ==="));
            String wakaCv = waka.substring(waka.indexOf("=== Stratified cross-validation ==="))
                    .replace("=== Summary ===\n", "");
            assertEquals(section(cliCv), section(wakaCv));

            String split = run(engine, summary, "PERCENTAGE_SPLIT");
            assertTrue(split.contains("Test mode:    split 66.0% train, remainder test\n"), split);
            assertTrue(split.contains("=== Classifier model (full training set) ==="), split);
            assertTrue(split.contains("Time taken to test model on test split: "), split);
            assertTrue(split.contains("=== Evaluation on test split ===\n=== Summary ==="), split);

            String training = run(engine, summary, "TRAINING_SET");
            assertTrue(training.contains("=== Evaluation on training set ===\n=== Summary ==="), training);
        }
    }

    private static String run(DefaultWekaEngine engine, DatasetSummary summary, String mode)
            throws Exception {
        RunResult result = engine.execute(new RunRequest(
                "layout-" + mode, TaskKind.CLASSIFY, summary.id(),
                "weka.classifiers.trees.J48", "-C 0.25 -M 2", "", "", summary.classIndex(),
                new EvalConfig(mode, 10, 66.0, 1, null, List.of()),
                ExecutionMode.IN_PROCESS), p -> { }).future().get(60, TimeUnit.SECONDS);
        assertEquals(RunStatus.COMPLETED, result.status(), result.errorMessage());
        return result.verbatimOutput();
    }

    /** Drops timing lines and blank lines, which legitimately differ between runs. */
    private static String section(String text) {
        return text.lines()
                .map(String::stripTrailing)
                .filter(line -> !line.isBlank() && !line.contains("Time taken"))
                .collect(Collectors.joining("\n"));
    }

    private static Path copyIris(Path dir) throws Exception {
        Path target = dir.resolve("iris.arff");
        try (InputStream in = ClassifyExplorerLayoutTest.class.getResourceAsStream("/datasets/iris.arff")) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return target;
    }
}
