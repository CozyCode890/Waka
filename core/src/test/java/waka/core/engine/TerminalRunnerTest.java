package waka.core.engine;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TerminalRunnerTest {

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @Test
    void runsShellEchoCommandAndStreamsStdout(@TempDir Path tempDir) throws Exception {
        try (TerminalRunner runner = new TerminalRunner()) {
            List<String> stdout = new CopyOnWriteArrayList<>();
            List<String> stderr = new CopyOnWriteArrayList<>();

            TerminalHandle handle = runner.run(
                    "echo waka-terminal-ok", tempDir, stdout::add, stderr::add);
            int exitCode = handle.exitCode().get(10, TimeUnit.SECONDS);

            assertEquals(0, exitCode);
            assertFalse(handle.isAlive());
            assertTrue(String.join("\n", stdout).contains("waka-terminal-ok"),
                    "Expected stdout to contain waka-terminal-ok, got: " + stdout);
        }
    }

    @Test
    void runsWekaCliCommandHeadlesslyUsingAppClasspath(@TempDir Path tempDir) throws Exception {
        try (TerminalRunner runner = new TerminalRunner()) {
            List<String> stdout = new CopyOnWriteArrayList<>();
            List<String> stderr = new CopyOnWriteArrayList<>();

            TerminalHandle handle = runner.run(
                    "weka weka.classifiers.trees.J48 -h", tempDir, stdout::add, stderr::add);
            int exitCode = handle.exitCode().get(15, TimeUnit.SECONDS);

            assertEquals(0, exitCode);
            assertFalse(handle.isAlive());
            String combined = String.join("\n", stdout) + "\n" + String.join("\n", stderr);
            assertTrue(combined.contains("-C") && combined.contains("-M"),
                    "Expected J48 help synopsis options in output, got: " + combined);
        }
    }

    @Test
    void cancelKillsLongRunningCommandWithin1500ms(@TempDir Path tempDir) throws Exception {
        boolean windows = System.getProperty("os.name", "")
                .toLowerCase(Locale.ROOT)
                .contains("win");
        String longCommand = windows ? "ping -n 30 127.0.0.1" : "sleep 30";

        try (TerminalRunner runner = new TerminalRunner()) {
            List<String> stdout = new CopyOnWriteArrayList<>();
            TerminalHandle handle = runner.run(longCommand, tempDir, stdout::add, stdout::add);

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!handle.isAlive() && System.nanoTime() < deadline) {
                Thread.sleep(20);
            }
            assertTrue(handle.isAlive(), "Expected long-running process to be alive before cancel()");

            long startNanos = System.nanoTime();
            handle.cancel();
            handle.exitCode().get(1500, TimeUnit.MILLISECONDS);
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

            assertTrue(elapsedMs < 1500, "Cancel took too long: " + elapsedMs + "ms");
            assertFalse(handle.isAlive(), "Process remained alive after cancel()");
        }
    }
}
