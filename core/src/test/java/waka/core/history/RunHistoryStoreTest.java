package waka.core.history;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import waka.core.engine.RunResult;
import waka.core.engine.RunStatus;
import waka.core.engine.TaskKind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunHistoryStoreTest {

    @Test
    void savesReloadsAndQueriesByKeyAndDataset(@TempDir Path configDir) {
        RunHistoryStore store = new RunHistoryStore(configDir);
        assertEquals(configDir.resolve("history"), store.historyDir());
        assertTrue(store.listAll().isEmpty());
        assertTrue(store.lastErrors().isEmpty());

        RunResult first = sampleResult(
                "run-1",
                "iris.arff",
                "fp-iris",
                "-C 0.25 -M 2",
                Instant.parse("2026-12-06T10:00:00Z"),
                96.0,
                0.04,
                "J48 pruned tree\nrun-1 output");
        RunResult second = sampleResult(
                "run-2",
                "iris.arff",
                "fp-iris",
                "-U -M 5",
                Instant.parse("2026-12-06T10:01:00Z"),
                93.33,
                0.07,
                "J48 unpruned tree\nrun-2 output");

        RunRecord saved1 = store.save(first);
        RunRecord saved2 = store.save(second);

        assertTrue(Files.isRegularFile(store.historyDir().resolve("index.json")));
        assertTrue(Files.isRegularFile(store.historyDir().resolve("outputs").resolve("run-1.txt")));
        assertTrue(Files.isRegularFile(store.historyDir().resolve("outputs").resolve("run-2.txt")));

        List<RunRecord> expectedOrder = store.listAll();
        assertEquals(List.of(saved2, saved1), expectedOrder);

        // Re-instantiate a fresh store on the same configDir and verify order & verbatim output.
        RunHistoryStore reloaded = new RunHistoryStore(configDir);
        assertTrue(reloaded.lastErrors().isEmpty());
        assertEquals(expectedOrder, reloaded.listAll());
        assertEquals("J48 pruned tree\nrun-1 output", reloaded.loadVerbatimOutput("run-1"));
        assertEquals("J48 unpruned tree\nrun-2 output", reloaded.loadVerbatimOutput("run-2"));

        assertEquals(2, reloaded.listForDataset("fp-iris").size());
        assertTrue(reloaded.listForDataset("fp-other").isEmpty());

        List<RunRecord> byKey = reloaded.findByKey("-C 0.25 -M 2", "fp-iris");
        assertEquals(List.of(saved1), byKey);
        assertEquals(new RunKey("-C 0.25 -M 2", "fp-iris"), saved1.key());
        assertTrue(reloaded.findByKey("-C 0.25 -M 2", "fp-other").isEmpty());
    }

    @Test
    void comparesOptionDiffsAndMetricDeltas(@TempDir Path configDir) {
        RunHistoryStore store = new RunHistoryStore(configDir);
        store.save(sampleResult(
                "left-run",
                "iris.arff",
                "fp-iris",
                "-C 0.25 -M 2",
                Instant.parse("2026-12-06T10:00:00Z"),
                96.0,
                0.04,
                "LEFT VERBATIM"));
        store.save(sampleResult(
                "right-run",
                "iris.arff",
                "fp-iris",
                "-U -M 5",
                Instant.parse("2026-12-06T10:02:00Z"),
                94.5,
                0.06,
                "RIGHT VERBATIM"));

        RunComparison comparison = store.compare("left-run", "right-run");
        assertTrue(comparison.sameDataset());
        assertTrue(comparison.sameScheme());
        assertEquals("LEFT VERBATIM", comparison.leftVerbatim());
        assertEquals("RIGHT VERBATIM", comparison.rightVerbatim());

        assertEquals(
                List.of(
                        new OptionDiff("-C", "0.25", null),
                        new OptionDiff("-M", "2", "5"),
                        new OptionDiff("-U", null, "true")),
                comparison.optionDiffs());

        Map<String, MetricDelta> deltaByKey = new LinkedHashMap<>();
        for (MetricDelta delta : comparison.metricDeltas()) {
            deltaByKey.put(delta.metricKey(), delta);
        }
        MetricDelta acc = deltaByKey.get("accuracyPct");
        assertEquals(96.0, acc.leftValue(), 1e-9);
        assertEquals(94.5, acc.rightValue(), 1e-9);
        assertEquals(-1.5, acc.delta(), 1e-9);

        MetricDelta mae = deltaByKey.get("mae");
        assertEquals(0.04, mae.leftValue(), 1e-9);
        assertEquals(0.06, mae.rightValue(), 1e-9);
        assertEquals(0.02, mae.delta(), 1e-9);
    }

    @Test
    void deletesAndRestoresRecordAndVerbatimOutput(@TempDir Path configDir) {
        RunHistoryStore store = new RunHistoryStore(configDir);
        RunRecord r1 = store.save(sampleResult(
                "del-1",
                "iris.arff",
                "fp-iris",
                "-C 0.25 -M 2",
                Instant.parse("2026-12-06T10:00:00Z"),
                96.0,
                0.04,
                "FIRST VERBATIM"));
        RunRecord r2 = store.save(sampleResult(
                "del-2",
                "iris.arff",
                "fp-iris",
                "-U -M 5",
                Instant.parse("2026-12-06T10:05:00Z"),
                94.0,
                0.06,
                "SECOND VERBATIM"));

        String verbatimBeforeDelete = store.loadVerbatimOutput("del-1");
        Optional<RunRecord> deleted = store.delete("del-1");
        assertTrue(deleted.isPresent());
        assertEquals(r1, deleted.get());
        assertFalse(Files.exists(store.historyDir().resolve("outputs").resolve("del-1.txt")));
        assertEquals(List.of(r2), store.listAll());

        store.restore(deleted.get(), verbatimBeforeDelete);

        RunHistoryStore reloaded = new RunHistoryStore(configDir);
        assertEquals(List.of(r2, r1), reloaded.listAll());
        assertEquals("FIRST VERBATIM", reloaded.loadVerbatimOutput("del-1"));
        assertTrue(Files.isRegularFile(reloaded.historyDir().resolve("outputs").resolve("del-1.txt")));
    }

    @Test
    void handlesCorruptIndexJsonWithoutThrowingAndRecordsError(@TempDir Path configDir)
            throws IOException {
        Path historyDir = configDir.resolve("history");
        Files.createDirectories(historyDir);
        Files.writeString(
                historyDir.resolve("index.json"),
                "{ \"version\": 1, \"runs\": [ { \"runId\": \"broken\"",
                StandardCharsets.UTF_8);

        RunHistoryStore store = new RunHistoryStore(configDir);
        assertTrue(store.listAll().isEmpty());
        assertFalse(store.lastErrors().isEmpty());
        assertNull(store.findById("broken").orElse(null));
    }

    private static RunResult sampleResult(
            String runId,
            String datasetName,
            String fingerprint,
            String optionString,
            Instant startedAt,
            double accuracyPct,
            double mae,
            String verbatimOutput) {
        Map<String, Double> metrics = new LinkedHashMap<>();
        metrics.put("accuracyPct", accuracyPct);
        metrics.put("mae", mae);
        return new RunResult(
                runId,
                TaskKind.CLASSIFY,
                RunStatus.COMPLETED,
                datasetName,
                fingerprint,
                "weka.classifiers.trees.J48",
                "J48",
                optionString,
                "",
                "",
                String.format(java.util.Locale.ROOT, "%.2f%% accuracy", accuracyPct),
                startedAt,
                42L,
                verbatimOutput,
                metrics,
                List.of(),
                "",
                "",
                List.of());
    }
}
