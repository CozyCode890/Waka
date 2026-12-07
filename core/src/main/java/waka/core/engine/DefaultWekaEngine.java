package waka.core.engine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import weka.core.Instances;

import waka.core.WakaPaths;
import waka.core.data.AttributeHistogram;
import waka.core.data.DatasetId;
import waka.core.data.DatasetStore;
import waka.core.data.DatasetSummary;
import waka.core.data.DatasetTableModel;
import waka.core.data.ScatterPlotData;

/**
 * Default {@link WekaEngine} implementation backing dataset operations via {@link DatasetStore}
 * and running Weka tasks either in-process or inside a headless child JVM with full process-tree
 * cancellation.
 */
public final class DefaultWekaEngine implements WekaEngine {

    private static final int AUTO_IN_PROCESS_INSTANCE_LIMIT = 500;
    private static final long CANCEL_WAIT_MILLIS = 1000L;
    private static final int MAX_STDERR_LINES = 200;

    private static final Set<String> LIGHTWEIGHT_CLASSIFIERS = Set.of(
            "weka.classifiers.trees.J48",
            "weka.classifiers.rules.ZeroR",
            "weka.classifiers.bayes.NaiveBayes",
            "weka.classifiers.lazy.IBk");

    private final DatasetStore store;
    private final ExecutorService ioExecutor;
    private final ExecutorService runExecutor;
    private final Set<Process> activeProcesses = ConcurrentHashMap.newKeySet();
    private final Set<RunHandle> activeHandles = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final Thread shutdownHook;

    /** Creates an engine backed by a new private {@link DatasetStore}. */
    public DefaultWekaEngine() {
        this(new DatasetStore());
    }

    /** Creates an engine delegating dataset state to {@code store}. */
    public DefaultWekaEngine(DatasetStore store) {
        this.store = Objects.requireNonNull(store, "store");
        this.ioExecutor = newDaemonPool("waka-engine-io-");
        this.runExecutor = newDaemonPool("waka-engine-run-");
        this.shutdownHook = new Thread(this::destroyAllActiveProcesses, "waka-engine-shutdown");
        Runtime.getRuntime().addShutdownHook(shutdownHook);
    }

    @Override
    public CompletableFuture<DatasetSummary> loadDataset(Path file) {
        ensureOpen();
        return store.loadAsync(file, ioExecutor);
    }

    @Override
    public Optional<DatasetSummary> datasetSummary(DatasetId id) {
        return store.summary(id);
    }

    @Override
    public DatasetTableModel tableModel(DatasetId id) {
        return store.tableModel(id);
    }

    @Override
    public AttributeHistogram attributeHistogram(DatasetId id, int attributeIndex, int numBins) {
        return store.attributeHistogram(id, attributeIndex, numBins);
    }

    @Override
    public ScatterPlotData scatterPlot(DatasetId id, int xAttr, int yAttr, int colorAttr) {
        return store.scatterPlot(id, xAttr, yAttr, colorAttr);
    }

    @Override
    public DatasetSummary setClassIndex(DatasetId id, int classIndex) {
        return store.setClassIndex(id, classIndex);
    }

    @Override
    public CompletableFuture<DatasetSummary> applyFilter(
            DatasetId id, String filterClassName, String optionString) {
        ensureOpen();
        return CompletableFuture.supplyAsync(
                () -> store.applyFilter(id, filterClassName, optionString), runExecutor);
    }

    @Override
    public CompletableFuture<DatasetSummary> removeAttributes(DatasetId id, int[] attributeIndices) {
        ensureOpen();
        return CompletableFuture.supplyAsync(
                () -> store.removeAttributes(id, attributeIndices), runExecutor);
    }

    @Override
    public Optional<DatasetSummary> undoDatasetChange(DatasetId id) {
        return store.undo(id);
    }

    @Override
    public boolean canUndo(DatasetId id) {
        return store.canUndo(id);
    }

    @Override
    public void closeDataset(DatasetId id) {
        store.close(id);
    }

    @Override
    public RunHandle execute(RunRequest request, Consumer<RunProgress> onProgress) {
        Objects.requireNonNull(request, "request");
        ensureOpen();

        DatasetSummary summary = store.summary(request.datasetId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown dataset id: " + request.datasetId().value()));

        boolean useSubprocess = shouldRunInSubprocess(request, summary);
        ManagedRunHandle handle = new ManagedRunHandle(request, summary);
        activeHandles.add(handle);
        handle.future().whenComplete((res, err) -> activeHandles.remove(handle));

        if (useSubprocess) {
            runExecutor.execute(() -> executeSubprocess(handle, request, summary, onProgress));
        } else {
            runExecutor.execute(() -> executeInProcess(handle, request, summary, onProgress));
        }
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
            // JVM shutdown is already in progress.
        }
        for (RunHandle handle : List.copyOf(activeHandles)) {
            handle.cancel();
        }
        destroyAllActiveProcesses();
        ioExecutor.shutdownNow();
        runExecutor.shutdownNow();
        store.close();
    }

    private void executeInProcess(
            ManagedRunHandle handle,
            RunRequest request,
            DatasetSummary summary,
            Consumer<RunProgress> onProgress) {
        Instant startedAt = Instant.now();
        long startNanos = System.nanoTime();
        try {
            handle.bindWorkerThread(Thread.currentThread());
            if (handle.isCancelled()) {
                handle.completeCancelled(startedAt, startNanos);
                return;
            }
            if (!isSupportedExecutionTask(request.taskKind())) {
                handle.completeFailed(
                        startedAt,
                        startNanos,
                        "Unsupported task kind: " + request.taskKind(),
                        List.of());
                return;
            }
            Instances snapshot = store.copyInstances(request.datasetId());
            RunResult raw = runTaskInProcess(snapshot, request, onProgress);
            if (handle.isCancelled() || Thread.currentThread().isInterrupted()) {
                handle.completeCancelled(startedAt, startNanos);
                return;
            }
            RunResult enriched = withDatasetIdentity(raw, summary);
            handle.completeNormally(enriched);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            handle.completeCancelled(startedAt, startNanos);
        } catch (Throwable ex) {
            if (handle.isCancelled()) {
                handle.completeCancelled(startedAt, startNanos);
            } else {
                handle.completeFailed(startedAt, startNanos, cleanMessage(ex), List.of());
            }
        } finally {
            handle.clearWorkerThread();
        }
    }

    private void executeSubprocess(
            ManagedRunHandle handle,
            RunRequest request,
            DatasetSummary summary,
            Consumer<RunProgress> onProgress) {
        Instant startedAt = Instant.now();
        long startNanos = System.nanoTime();
        if (!isSupportedExecutionTask(request.taskKind())) {
            handle.completeFailed(
                    startedAt,
                    startNanos,
                    "Unsupported task kind: " + request.taskKind(),
                    List.of());
            return;
        }

        Path runDir = null;
        Process process = null;
        try {
            runDir = Files.createTempDirectory("waka-run-");
            Path datasetArff = runDir.resolve("dataset.arff");
            Path requestJson = runDir.resolve("request.json");
            Path resultJson = runDir.resolve("result.json");
            Path argFile = runDir.resolve("jvm.args");

            store.exportSnapshotArff(request.datasetId(), datasetArff);
            String serializedReq = SubprocessProtocol.serializeRequest(
                    request, datasetArff, summary.displayName(), summary.fingerprint());
            Files.writeString(requestJson, serializedReq, StandardCharsets.UTF_8);

            Path wekaHome = WakaPaths.wekaHome().toAbsolutePath().normalize();
            writeJvmArgFile(argFile, wekaHome);
            Path javaExe = SubprocessProtocol.resolveJavaExecutable(true);

            ProcessBuilder pb = new ProcessBuilder(
                    javaExe.toString(),
                    "@" + argFile.toAbsolutePath(),
                    requestJson.toAbsolutePath().toString(),
                    resultJson.toAbsolutePath().toString());
            pb.directory(runDir.toFile());
            pb.environment().put("WEKA_HOME", wekaHome.toString());

            process = handle.startProcess(pb);
            if (process == null) {
                handle.completeCancelled(startedAt, startNanos);
                return;
            }
            activeProcesses.add(process);
            closeQuietly(process.getOutputStream());

            List<String> stdoutNoise = new ArrayList<>();
            List<String> stderrLines = new ArrayList<>();

            // Drain stdout and stderr concurrently so Windows 4KB pipe buffers never deadlock.
            Thread stdoutPump = startStreamPump(
                    process.getInputStream(),
                    "waka-engine-stdout-" + request.runId(),
                    line -> handleStdoutLine(line, onProgress, stdoutNoise));
            Thread stderrPump = startStreamPump(
                    process.getErrorStream(),
                    "waka-engine-stderr-" + request.runId(),
                    line -> appendBounded(stderrLines, line));

            int exitCode = process.waitFor();
            joinQuietly(stdoutPump, 1500L);
            joinQuietly(stderrPump, 1500L);

            if (handle.isCancelled()) {
                handle.completeCancelled(startedAt, startNanos);
                return;
            }

            if (Files.isRegularFile(resultJson)) {
                String json = Files.readString(resultJson, StandardCharsets.UTF_8);
                RunResult parsed = SubprocessProtocol.parseResult(json);
                handle.completeNormally(withDatasetIdentity(parsed, summary));
                return;
            }

            List<String> combinedErrors = new ArrayList<>(stderrLines);
            combinedErrors.addAll(stdoutNoise);
            String detail = combinedErrors.isEmpty()
                    ? "Subprocess exited with code " + exitCode + " without producing result.json"
                    : String.join("\n", combinedErrors);
            handle.completeFailed(startedAt, startNanos, detail, combinedErrors);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (process != null) {
                destroyProcessTree(process);
            }
            handle.completeCancelled(startedAt, startNanos);
        } catch (Throwable ex) {
            if (handle.isCancelled()) {
                handle.completeCancelled(startedAt, startNanos);
            } else {
                handle.completeFailed(startedAt, startNanos, cleanMessage(ex), List.of());
            }
        } finally {
            if (process != null) {
                activeProcesses.remove(process);
                if (process.isAlive()) {
                    destroyProcessTree(process);
                }
            }
            SubprocessProtocol.deleteDirectoryQuietly(runDir);
        }
    }

    private static void handleStdoutLine(
            String line, Consumer<RunProgress> onProgress, List<String> stdoutNoise) {
        Optional<RunProgress> event = SubprocessProtocol.parseProgressEvent(line);
        if (event.isPresent()) {
            if (onProgress != null) {
                try {
                    onProgress.accept(event.get());
                } catch (RuntimeException ignored) {
                    // Progress listener errors must not disrupt stream draining.
                }
            }
        } else {
            appendBounded(stdoutNoise, line);
        }
    }

    private static void writeJvmArgFile(Path argFile, Path wekaHome) throws IOException {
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
        lines.add(WekaSubprocessMain.class.getName());
        Files.writeString(argFile, String.join(System.lineSeparator(), lines) + System.lineSeparator(),
                StandardCharsets.UTF_8);
    }

    private static boolean isSupportedExecutionTask(TaskKind kind) {
        return kind == TaskKind.CLASSIFY
                || kind == TaskKind.CLUSTER
                || kind == TaskKind.ASSOCIATE
                || kind == TaskKind.SELECT_ATTRIBUTES;
    }

    private static RunResult runTaskInProcess(
            Instances snapshot, RunRequest request, Consumer<RunProgress> onProgress)
            throws Exception {
        return switch (request.taskKind()) {
            case CLASSIFY -> ClassifyRunner.run(snapshot, request, onProgress);
            case CLUSTER -> ClusterRunner.run(snapshot, request, onProgress);
            case ASSOCIATE -> AssociateRunner.run(snapshot, request, onProgress);
            case SELECT_ATTRIBUTES -> AttributeSelectionRunner.run(snapshot, request, onProgress);
            default -> throw new UnsupportedOperationException(
                    "Unsupported task kind: " + request.taskKind());
        };
    }

    private static boolean shouldRunInSubprocess(RunRequest request, DatasetSummary summary) {
        return switch (request.executionMode()) {
            case IN_PROCESS -> false;
            case SUBPROCESS -> true;
            case AUTO -> {
                if (request.taskKind() == TaskKind.FILTER) {
                    yield false;
                }
                yield summary.numInstances() > AUTO_IN_PROCESS_INSTANCE_LIMIT
                        || !LIGHTWEIGHT_CLASSIFIERS.contains(request.schemeClassName());
            }
        };
    }

    private static RunResult withDatasetIdentity(RunResult result, DatasetSummary summary) {
        String name = summary.displayName().isBlank() ? result.datasetName() : summary.displayName();
        String fingerprint = summary.fingerprint().isBlank()
                ? result.datasetFingerprint()
                : summary.fingerprint();
        if (name.equals(result.datasetName()) && fingerprint.equals(result.datasetFingerprint())) {
            return result;
        }
        return new RunResult(
                result.runId(),
                result.taskKind(),
                result.status(),
                name,
                fingerprint,
                result.schemeClassName(),
                result.schemeDisplayName(),
                result.canonicalOptionString(),
                result.secondarySchemeClassName(),
                result.secondaryCanonicalOptionString(),
                result.evalSummary(),
                result.startedAt(),
                result.durationMillis(),
                result.verbatimOutput(),
                result.metrics(),
                result.warnings(),
                result.errorMessage(),
                result.treeDotGraph(),
                result.selectedAttributeIndices());
    }

    private static Thread startStreamPump(
            InputStream stream, String threadName, Consumer<String> lineConsumer) {
        Thread thread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    lineConsumer.accept(line);
                }
            } catch (IOException ignored) {
                // Stream closed when subprocess terminates.
            }
        }, threadName);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void appendBounded(List<String> target, String line) {
        if (line == null || line.isBlank()) {
            return;
        }
        synchronized (target) {
            if (target.size() < MAX_STDERR_LINES) {
                target.add(line);
            }
        }
    }

    private static void destroyProcessTree(Process process) {
        if (process == null) {
            return;
        }
        try {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
        } catch (RuntimeException ignored) {
            // Best-effort descendant cleanup.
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

    private void ensureOpen() {
        if (closed.get()) {
            throw new IllegalStateException("WekaEngine has been closed");
        }
    }

    private static ExecutorService newDaemonPool(String prefix) {
        AtomicInteger seq = new AtomicInteger(1);
        return Executors.newCachedThreadPool(runnable -> {
            Thread t = new Thread(runnable, prefix + seq.getAndIncrement());
            t.setDaemon(true);
            return t;
        });
    }

    private static void closeQuietly(java.io.OutputStream stream) {
        if (stream == null) {
            return;
        }
        try {
            stream.close();
        } catch (IOException ignored) {
            // Ignore stdin close errors on short-lived processes.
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

    private static final class ManagedRunHandle implements RunHandle {

        private final RunRequest request;
        private final DatasetSummary summary;
        private final CompletableFuture<RunResult> future = new CompletableFuture<>();
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private final Object lock = new Object();
        private final Instant createdAt = Instant.now();
        private final long createdNanos = System.nanoTime();

        private Process process;
        private Thread workerThread;

        private ManagedRunHandle(RunRequest request, DatasetSummary summary) {
            this.request = request;
            this.summary = summary;
        }

        @Override
        public String runId() {
            return request.runId();
        }

        @Override
        public CompletableFuture<RunResult> future() {
            return future;
        }

        @Override
        public void cancel() {
            Process procToKill;
            Thread threadToInterrupt;
            synchronized (lock) {
                if (!cancelled.compareAndSet(false, true) && future.isDone()) {
                    return;
                }
                procToKill = this.process;
                threadToInterrupt = this.workerThread;
            }
            if (procToKill != null) {
                destroyProcessTree(procToKill);
            }
            if (threadToInterrupt != null) {
                threadToInterrupt.interrupt();
            }
            completeCancelled(createdAt, createdNanos);
        }

        @Override
        public boolean isDone() {
            return future.isDone();
        }

        @Override
        public boolean isCancelled() {
            return cancelled.get();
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

        void bindWorkerThread(Thread thread) {
            synchronized (lock) {
                this.workerThread = thread;
            }
        }

        void clearWorkerThread() {
            synchronized (lock) {
                this.workerThread = null;
            }
        }

        void completeNormally(RunResult result) {
            future.complete(result);
        }

        void completeCancelled(Instant startedAt, long startNanos) {
            long durationMillis = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
            future.complete(new RunResult(
                    request.runId(),
                    request.taskKind(),
                    RunStatus.CANCELLED,
                    summary.displayName(),
                    summary.fingerprint(),
                    request.schemeClassName(),
                    "",
                    request.optionString(),
                    request.secondarySchemeClassName(),
                    request.secondaryOptionString(),
                    "",
                    startedAt,
                    durationMillis,
                    "",
                    Map.of(),
                    List.of(),
                    "Run cancelled",
                    "",
                    List.of()));
        }

        void completeFailed(
                Instant startedAt, long startNanos, String errorMessage, List<String> warnings) {
            long durationMillis = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
            future.complete(new RunResult(
                    request.runId(),
                    request.taskKind(),
                    RunStatus.FAILED,
                    summary.displayName(),
                    summary.fingerprint(),
                    request.schemeClassName(),
                    "",
                    request.optionString(),
                    request.secondarySchemeClassName(),
                    request.secondaryOptionString(),
                    "",
                    startedAt,
                    durationMillis,
                    "",
                    Map.of(),
                    warnings,
                    errorMessage,
                    "",
                    List.of()));
        }
    }
}
