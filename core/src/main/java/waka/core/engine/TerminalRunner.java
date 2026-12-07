package waka.core.engine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import waka.core.WakaPaths;

/**
 * Executes interactive shell commands and headless Weka CLI invocations ({@code weka ...}) with
 * live line-by-line stdout/stderr streaming and forcible process-tree cancellation.
 */
public final class TerminalRunner implements AutoCloseable {

    private static final long CANCEL_WAIT_MILLIS = 1000L;

    private final ExecutorService executor;
    private final Set<Process> activeProcesses = ConcurrentHashMap.newKeySet();
    private final Set<ManagedTerminalHandle> activeHandles = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final Thread shutdownHook;

    public TerminalRunner() {
        AtomicInteger seq = new AtomicInteger(1);
        this.executor = Executors.newCachedThreadPool(runnable -> {
            Thread t = new Thread(runnable, "waka-terminal-" + seq.getAndIncrement());
            t.setDaemon(true);
            return t;
        });
        this.shutdownHook = new Thread(this::destroyAllActiveProcesses, "waka-terminal-shutdown");
        Runtime.getRuntime().addShutdownHook(shutdownHook);
    }

    /**
     * Starts {@code commandLine} asynchronously inside {@code workingDir} (or the current working
     * directory if {@code null}) and streams each stdout/stderr line as it arrives.
     *
     * <p>Commands beginning with {@code weka } launch {@code bin/java.exe} (or {@code bin/java})
     * with {@code -Djava.awt.headless=true} and the active Weka classpath via an {@code @argfile};
     * all other commands execute through {@code cmd.exe /c} on Windows or {@code sh -c} elsewhere.
     */
    public TerminalHandle run(
            String commandLine,
            Path workingDir,
            Consumer<String> onStdoutLine,
            Consumer<String> onStderrLine) {
        Objects.requireNonNull(commandLine, "commandLine");
        if (closed.get()) {
            throw new IllegalStateException("TerminalRunner has been closed");
        }
        String trimmed = commandLine.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("commandLine must not be blank");
        }

        ManagedTerminalHandle handle = new ManagedTerminalHandle();
        activeHandles.add(handle);
        handle.exitCode().whenComplete((code, err) -> activeHandles.remove(handle));

        executor.execute(() -> executeCommand(
                handle, trimmed, workingDir, onStdoutLine, onStderrLine));
        return handle;
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try {
            Runtime.getRuntime().removeShutdownHook(shutdownHook);
        } catch (IllegalStateException ignored) {
            // JVM shutdown is already underway.
        }
        for (ManagedTerminalHandle handle : List.copyOf(activeHandles)) {
            handle.cancel();
        }
        destroyAllActiveProcesses();
        executor.shutdownNow();
    }

    private void executeCommand(
            ManagedTerminalHandle handle,
            String trimmedCommand,
            Path workingDir,
            Consumer<String> onStdoutLine,
            Consumer<String> onStderrLine) {
        Path tempArgFile = null;
        Process process = null;
        try {
            ProcessBuilder pb;
            if (isWekaCommand(trimmedCommand)) {
                String rest = trimmedCommand.length() <= 4
                        ? ""
                        : trimmedCommand.substring(4).trim();
                List<String> tokens = splitCommandTokens(rest);
                if (tokens.isEmpty()) {
                    emitLine(onStderrLine, "Usage: weka <fully-qualified-class-name> [options]");
                    handle.completeExitCode(1);
                    return;
                }
                Path wekaHome = WakaPaths.wekaHome().toAbsolutePath().normalize();
                tempArgFile = Files.createTempFile("waka-cli-", ".args");
                writeWekaArgFile(tempArgFile, wekaHome);
                Path javaExe = SubprocessProtocol.resolveJavaExecutable(false);

                List<String> command = new ArrayList<>(2 + tokens.size());
                command.add(javaExe.toString());
                command.add("@" + tempArgFile.toAbsolutePath());
                command.addAll(tokens);
                pb = new ProcessBuilder(command);
                pb.environment().put("WEKA_HOME", wekaHome.toString());
            } else if (SubprocessProtocol.isWindows()) {
                pb = new ProcessBuilder("cmd.exe", "/c", trimmedCommand);
            } else {
                pb = new ProcessBuilder("sh", "-c", trimmedCommand);
            }

            if (workingDir != null && Files.isDirectory(workingDir)) {
                pb.directory(workingDir.toFile());
            }

            process = handle.startProcess(pb);
            if (process == null) {
                handle.completeExitCode(-1);
                return;
            }
            activeProcesses.add(process);
            closeQuietly(process.getOutputStream());

            Thread stdoutPump = startLinePump(
                    process.getInputStream(), "waka-term-out", onStdoutLine);
            Thread stderrPump = startLinePump(
                    process.getErrorStream(), "waka-term-err", onStderrLine);

            int code = process.waitFor();
            joinQuietly(stdoutPump, 2000L);
            joinQuietly(stderrPump, 2000L);
            handle.completeExitCode(code);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (process != null) {
                destroyProcessTree(process);
            }
            handle.completeExitCode(-1);
        } catch (Throwable ex) {
            emitLine(onStderrLine, cleanMessage(ex));
            handle.completeExitCode(-1);
        } finally {
            if (process != null) {
                activeProcesses.remove(process);
                if (process.isAlive()) {
                    destroyProcessTree(process);
                }
            }
            if (tempArgFile != null) {
                try {
                    Files.deleteIfExists(tempArgFile);
                } catch (IOException ignored) {
                    // Best-effort temp argfile cleanup.
                }
            }
        }
    }

    private static boolean isWekaCommand(String trimmedCommand) {
        if ("weka".equals(trimmedCommand)) {
            return true;
        }
        return trimmedCommand.length() > 4
                && trimmedCommand.startsWith("weka")
                && Character.isWhitespace(trimmedCommand.charAt(4));
    }

    private static void writeWekaArgFile(Path argFile, Path wekaHome) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("-Djava.awt.headless=true");
        lines.add(SubprocessProtocol.quoteJavaArgFileToken("-DWEKA_HOME=" + wekaHome));
        lines.add(SubprocessProtocol.quoteJavaArgFileToken("-Dwaka.wekaHome=" + wekaHome));
        if (WakaPaths.isOfflineMode()) {
            lines.add("-Dwaka.offline=true");
            lines.add("-Dweka.packageManager.offline=true");
        }
        String classPath = System.getProperty("java.class.path", "");
        if (!classPath.isBlank()) {
            lines.add("-cp");
            lines.add(SubprocessProtocol.quoteJavaArgFileToken(classPath));
        }
        lines.add(WekaCliMain.class.getName());
        Files.writeString(
                argFile,
                String.join(System.lineSeparator(), lines) + System.lineSeparator(),
                StandardCharsets.UTF_8);
    }

    private static List<String> splitCommandTokens(String raw) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inToken = false;
        char quote = 0;

        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                } else {
                    current.append(c);
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
                inToken = true;
            } else if (Character.isWhitespace(c)) {
                if (inToken) {
                    tokens.add(current.toString());
                    current.setLength(0);
                    inToken = false;
                }
            } else {
                current.append(c);
                inToken = true;
            }
        }
        if (inToken) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    private static Thread startLinePump(
            InputStream stream, String name, Consumer<String> consumer) {
        Thread thread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    emitLine(consumer, line);
                }
            } catch (IOException ignored) {
                // Stream closed on process exit.
            }
        }, name);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void emitLine(Consumer<String> consumer, String line) {
        if (consumer == null || line == null) {
            return;
        }
        try {
            consumer.accept(line);
        } catch (RuntimeException ignored) {
            // Caller callback failure must not stop stream reading.
        }
    }

    private static void destroyProcessTree(Process process) {
        if (process == null) {
            return;
        }
        try {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
        } catch (RuntimeException ignored) {
            // Best-effort descendant termination.
        }
        process.destroyForcibly();
        try {
            process.waitFor(CANCEL_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        try {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
        } catch (RuntimeException ignored) {
            // Best-effort secondary sweep.
        }
    }

    private void destroyAllActiveProcesses() {
        for (Process process : List.copyOf(activeProcesses)) {
            destroyProcessTree(process);
        }
        activeProcesses.clear();
    }

    private static void closeQuietly(java.io.OutputStream out) {
        if (out == null) {
            return;
        }
        try {
            out.close();
        } catch (IOException ignored) {
            // Ignore stdin close failure.
        }
    }

    private static void joinQuietly(Thread thread, long millis) {
        if (thread == null) {
            return;
        }
        try {
            thread.join(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static String cleanMessage(Throwable ex) {
        String msg = ex.getMessage();
        return msg == null || msg.isBlank() ? ex.getClass().getSimpleName() : msg.trim();
    }

    private static final class ManagedTerminalHandle implements TerminalHandle {

        private final CompletableFuture<Integer> exitCode = new CompletableFuture<>();
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private final Object lock = new Object();
        private Process process;

        @Override
        public CompletableFuture<Integer> exitCode() {
            return exitCode;
        }

        @Override
        public void cancel() {
            Process toKill;
            synchronized (lock) {
                cancelled.set(true);
                toKill = this.process;
            }
            if (toKill != null) {
                destroyProcessTree(toKill);
            }
            if (!exitCode.isDone() && (toKill == null || !toKill.isAlive())) {
                exitCode.complete(-1);
            }
        }

        @Override
        public boolean isAlive() {
            Process current;
            synchronized (lock) {
                current = this.process;
            }
            return current != null && current.isAlive();
        }

        Process startProcess(ProcessBuilder pb) throws IOException {
            synchronized (lock) {
                if (cancelled.get()) {
                    return null;
                }
                Process started = pb.start();
                this.process = started;
                return started;
            }
        }

        void completeExitCode(int code) {
            exitCode.complete(code);
        }
    }
}
