package waka.core.engine;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import waka.core.data.DatasetSummary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubprocessCancelTest {

    private static final Pattern PID_PATTERN = Pattern.compile("PID\\s+(\\d+)");

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @Test
    void cancelsRunningSubprocessAndKillsProcessTreeUnder1500ms(@TempDir Path tempDir)
            throws Exception {
        Path heavyArff = tempDir.resolve("heavy_4000x20.arff");
        writeSyntheticClassificationArff(heavyArff, 4_000, 20);

        try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
            DatasetSummary summary = engine.loadDataset(heavyArff).get(15, TimeUnit.SECONDS);

            CountDownLatch liveLatch = new CountDownLatch(1);
            AtomicLong childPid = new AtomicLong(-1L);

            RunRequest request = new RunRequest(
                    "cancel-test-run",
                    TaskKind.CLASSIFY,
                    summary.id(),
                    "weka.classifiers.trees.RandomForest",
                    "-I 500",
                    "",
                    "",
                    summary.classIndex(),
                    new EvalConfig("CROSS_VALIDATION", 10, 66.0, 1, null, List.of()),
                    ExecutionMode.SUBPROCESS);

            RunHandle handle = engine.execute(request, progress -> {
                if (progress != null && progress.message() != null) {
                    Matcher matcher = PID_PATTERN.matcher(progress.message());
                    if (matcher.find()) {
                        childPid.compareAndSet(-1L, Long.parseLong(matcher.group(1)));
                        liveLatch.countDown();
                    }
                }
            });

            assertTrue(liveLatch.await(15, TimeUnit.SECONDS),
                    "Expected subprocess to emit initial progress event");
            long pid = childPid.get();
            assertTrue(pid > 0, "Expected subprocess PID in startup progress event");
            assertTrue(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false),
                    "Subprocess PID " + pid + " should be alive before cancel()");

            long startNanos = System.nanoTime();
            handle.cancel();
            RunResult result = handle.future().get(1500, TimeUnit.MILLISECONDS);
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

            assertEquals(RunStatus.CANCELLED, result.status());
            assertTrue(handle.isCancelled());
            assertTrue(handle.isDone());
            assertTrue(elapsedMs < 1500, "Cancel exceeded 1500ms budget: " + elapsedMs + "ms");
            assertFalse(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false),
                    "Subprocess PID " + pid + " survived cancel()");
            assertEquals(0L, ProcessHandle.current().descendants()
                    .filter(ph -> ph.pid() == pid)
                    .count(),
                    "No child process with PID " + pid + " may remain");
        }
    }

    private static void writeSyntheticClassificationArff(Path file, int rows, int numericCols)
            throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write("@RELATION synthetic_heavy");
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

            StringBuilder row = new StringBuilder(numericCols * 6 + 8);
            for (int r = 0; r < rows; r++) {
                row.setLength(0);
                for (int c = 0; c < numericCols; c++) {
                    double val = ((r * 31 + c * 17) % 997) / 100.0;
                    row.append(val).append(',');
                }
                row.append("c").append(r % 3);
                writer.write(row.toString());
                writer.newLine();
            }
        }
    }
}
