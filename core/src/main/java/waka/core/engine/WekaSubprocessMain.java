package waka.core.engine;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import weka.core.Instances;
import weka.core.WekaPackageManager;

import waka.core.WakaPaths;
import waka.core.data.DatasetLoader;

/**
 * Headless child-JVM entry point spawned by {@link DefaultWekaEngine} for out-of-process Weka runs.
 *
 * <p>Reads a JSON request file, captures Weka's noisy {@code System.out} into a warning buffer so
 * framed {@code @@WAKA_EVT@@} progress lines remain intact on the original stdout pipe, and writes
 * the final {@link RunResult} JSON atomically via a {@code .tmp} file.
 */
public final class WekaSubprocessMain {

    private static final int MAX_CAPTURED_WARNING_LINES = 200;

    private WekaSubprocessMain() {
    }

    public static void main(String[] args) throws Exception {
        PrintStream ipcOut = System.out;
        ByteArrayOutputStream capturedStdout = new ByteArrayOutputStream();
        System.setOut(new PrintStream(capturedStdout, true, StandardCharsets.UTF_8));

        if (args == null || args.length < 2) {
            System.err.println("Usage: WekaSubprocessMain <request.json> <result.json>");
            System.exit(2);
            return;
        }

        Path requestPath = Path.of(args[0]);
        Path resultPath = Path.of(args[1]);
        Instant startedAt = Instant.now();
        long startNanos = System.nanoTime();

        SubprocessProtocol.SubprocessRequest subRequest = null;
        try {
            String requestJson = Files.readString(requestPath, StandardCharsets.UTF_8);
            subRequest = SubprocessProtocol.parseRequest(requestJson);
            RunRequest request = subRequest.request();

            sendEvent(ipcOut, new RunProgress(
                    request.runId(),
                    "STARTING",
                    0.05,
                    "Subprocess started (PID " + ProcessHandle.current().pid() + ")"));

            loadInstalledPackagesQuietly();

            Instances data = DatasetLoader.load(subRequest.datasetPath());
            if (request.classIndex() >= -1 && request.classIndex() < data.numAttributes()) {
                data.setClassIndex(request.classIndex());
            }

            RunResult rawResult = executeTask(data, request, ipcOut);
            List<String> mergedWarnings = mergeWarnings(rawResult.warnings(), capturedStdout);
            String effectiveDatasetName = subRequest.datasetName().isBlank()
                    ? rawResult.datasetName()
                    : subRequest.datasetName();
            String effectiveFingerprint = subRequest.datasetFingerprint().isBlank()
                    ? rawResult.datasetFingerprint()
                    : subRequest.datasetFingerprint();

            RunResult finalResult = new RunResult(
                    rawResult.runId(),
                    rawResult.taskKind(),
                    rawResult.status(),
                    effectiveDatasetName,
                    effectiveFingerprint,
                    rawResult.schemeClassName(),
                    rawResult.schemeDisplayName(),
                    rawResult.canonicalOptionString(),
                    rawResult.secondarySchemeClassName(),
                    rawResult.secondaryCanonicalOptionString(),
                    rawResult.evalSummary(),
                    rawResult.startedAt(),
                    rawResult.durationMillis(),
                    rawResult.verbatimOutput(),
                    rawResult.metrics(),
                    mergedWarnings,
                    rawResult.errorMessage(),
                    rawResult.treeDotGraph(),
                    rawResult.selectedAttributeIndices());

            SubprocessProtocol.writeAtomicUtf8(
                    resultPath, SubprocessProtocol.serializeResult(finalResult));
            ipcOut.flush();
        } catch (Throwable ex) {
            long durationMillis = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
            RunRequest req = subRequest != null ? subRequest.request() : null;
            List<String> warnings = mergeWarnings(List.of(), capturedStdout);
            String message = cleanMessage(ex);
            RunResult failed = new RunResult(
                    req != null ? req.runId() : "",
                    req != null ? req.taskKind() : TaskKind.CLASSIFY,
                    RunStatus.FAILED,
                    subRequest != null ? subRequest.datasetName() : "",
                    subRequest != null ? subRequest.datasetFingerprint() : "",
                    req != null ? req.schemeClassName() : "",
                    "",
                    "",
                    req != null ? req.secondarySchemeClassName() : "",
                    "",
                    "",
                    startedAt,
                    durationMillis,
                    "",
                    Map.of(),
                    warnings,
                    message,
                    "",
                    List.of());
            try {
                SubprocessProtocol.writeAtomicUtf8(
                        resultPath, SubprocessProtocol.serializeResult(failed));
            } catch (Exception writeEx) {
                System.err.println("Failed to write subprocess result: " + writeEx.getMessage());
            }
            ipcOut.flush();
            System.exit(1);
        }
    }

    private static RunResult executeTask(
            Instances data, RunRequest request, PrintStream ipcOut) throws Exception {
        return switch (request.taskKind()) {
            case CLASSIFY -> ClassifyRunner.run(
                    data, request, progress -> sendEvent(ipcOut, progress));
            case CLUSTER -> ClusterRunner.run(
                    data, request, progress -> sendEvent(ipcOut, progress));
            case ASSOCIATE -> AssociateRunner.run(
                    data, request, progress -> sendEvent(ipcOut, progress));
            case SELECT_ATTRIBUTES -> AttributeSelectionRunner.run(
                    data, request, progress -> sendEvent(ipcOut, progress));
            default -> throw new UnsupportedOperationException(
                    "Subprocess execution is not implemented yet for task kind: "
                            + request.taskKind());
        };
    }

    private static void sendEvent(PrintStream ipcOut, RunProgress progress) {
        if (progress == null) {
            return;
        }
        String line = SubprocessProtocol.serializeProgressEvent(progress);
        synchronized (ipcOut) {
            ipcOut.println(line);
            ipcOut.flush();
        }
    }

    private static List<String> mergeWarnings(
            List<String> baseWarnings, ByteArrayOutputStream capturedStdout) {
        List<String> merged = new ArrayList<>(baseWarnings);
        String raw = capturedStdout.toString(StandardCharsets.UTF_8);
        if (!raw.isBlank()) {
            String[] lines = raw.split("\\R");
            int added = 0;
            for (String line : lines) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    merged.add(trimmed);
                    added++;
                    if (added >= MAX_CAPTURED_WARNING_LINES) {
                        break;
                    }
                }
            }
        }
        return List.copyOf(merged);
    }

    private static void loadInstalledPackagesQuietly() {
        WakaPaths.applyWekaHomeSystemProperty();
        if (WakaPaths.isOfflineMode()) {
            System.setProperty("weka.packageManager.offline", "true");
        }
        PrintStream taskStdout = System.out;
        PrintStream origErr = System.err;
        ByteArrayOutputStream packageBuffer = new ByteArrayOutputStream();
        try (PrintStream pkgOut = new PrintStream(packageBuffer, true, StandardCharsets.UTF_8)) {
            System.setOut(pkgOut);
            System.setErr(pkgOut);
            WekaPackageManager.loadPackages(false, false, false);
        } finally {
            System.setOut(taskStdout);
            System.setErr(origErr);
        }
    }

    private static String cleanMessage(Throwable ex) {
        String msg = ex.getMessage();
        return msg == null || msg.isBlank() ? ex.getClass().getSimpleName() : msg.trim();
    }
}
