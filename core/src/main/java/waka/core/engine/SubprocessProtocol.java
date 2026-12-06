package waka.core.engine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import waka.core.data.DatasetId;
import waka.core.json.Json;

/**
 * Shared JSON wire codecs, atomic file writes, and JVM subprocess path/argfile helpers used by
 * {@link DefaultWekaEngine}, {@link WekaSubprocessMain}, and {@link TerminalRunner}.
 */
final class SubprocessProtocol {

    static final String EVENT_PREFIX = "@@WAKA_EVT@@";

    record SubprocessRequest(
            RunRequest request,
            Path datasetPath,
            String datasetName,
            String datasetFingerprint) {
    }

    private SubprocessProtocol() {
    }

    static String serializeRequest(
            RunRequest request,
            Path datasetPath,
            String datasetName,
            String datasetFingerprint) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(datasetPath, "datasetPath");

        EvalConfig eval = request.evalConfig();
        Map<String, Json.Value> evalMap = new LinkedHashMap<>();
        evalMap.put("mode", new Json.Str(eval.mode()));
        evalMap.put("folds", new Json.Num(eval.folds()));
        evalMap.put("splitPercent", new Json.Num(eval.splitPercent()));
        evalMap.put("seed", new Json.Num(eval.seed()));
        evalMap.put("suppliedTestSet", eval.suppliedTestSet() == null
                ? Json.Null.INSTANCE
                : new Json.Str(eval.suppliedTestSet().toAbsolutePath().toString()));
        List<Json.Value> ignoredArr = new ArrayList<>(eval.ignoredAttributeIndices().size());
        for (Integer idx : eval.ignoredAttributeIndices()) {
            if (idx != null) {
                ignoredArr.add(new Json.Num(idx));
            }
        }
        evalMap.put("ignoredAttributeIndices", new Json.Arr(ignoredArr));

        Map<String, Json.Value> root = new LinkedHashMap<>();
        root.put("runId", new Json.Str(request.runId()));
        root.put("taskKind", new Json.Str(request.taskKind().name()));
        root.put("datasetId", new Json.Str(request.datasetId().value()));
        root.put("datasetPath", new Json.Str(datasetPath.toAbsolutePath().toString()));
        root.put("datasetName", new Json.Str(datasetName == null ? "" : datasetName));
        root.put("datasetFingerprint", new Json.Str(datasetFingerprint == null ? "" : datasetFingerprint));
        root.put("schemeClassName", new Json.Str(request.schemeClassName()));
        root.put("optionString", new Json.Str(request.optionString()));
        root.put("secondarySchemeClassName", new Json.Str(request.secondarySchemeClassName()));
        root.put("secondaryOptionString", new Json.Str(request.secondaryOptionString()));
        root.put("classIndex", new Json.Num(request.classIndex()));
        root.put("evalConfig", new Json.Obj(evalMap));
        root.put("executionMode", new Json.Str(request.executionMode().name()));

        return Json.stringify(new Json.Obj(root), true) + "\n";
    }

    static SubprocessRequest parseRequest(String jsonText) {
        Json.Value parsed = Json.parse(jsonText);
        if (!(parsed instanceof Json.Obj obj)) {
            throw new IllegalArgumentException("Subprocess request JSON must be an object");
        }
        String runId = obj.getString("runId").orElse("");
        TaskKind taskKind = TaskKind.valueOf(obj.getString("taskKind").orElse("CLASSIFY"));
        DatasetId datasetId = new DatasetId(obj.getString("datasetId").orElse("ds-0"));
        Path datasetPath = Path.of(obj.getString("datasetPath")
                .orElseThrow(() -> new IllegalArgumentException("Missing datasetPath in request.json")));
        String datasetName = obj.getString("datasetName").orElse("");
        String datasetFingerprint = obj.getString("datasetFingerprint").orElse("");
        String schemeClassName = obj.getString("schemeClassName").orElse("");
        String optionString = obj.getString("optionString").orElse("");
        String secondaryScheme = obj.getString("secondarySchemeClassName").orElse("");
        String secondaryOption = obj.getString("secondaryOptionString").orElse("");
        int classIndex = obj.getNumber("classIndex").map(Double::intValue).orElse(-1);
        ExecutionMode executionMode = ExecutionMode.valueOf(
                obj.getString("executionMode").orElse(ExecutionMode.SUBPROCESS.name()));

        Json.Obj evalObj = obj.getObj("evalConfig").orElse(new Json.Obj(Map.of()));
        String evalMode = evalObj.getString("mode").orElse("CROSS_VALIDATION");
        int folds = evalObj.getNumber("folds").map(Double::intValue).orElse(10);
        double splitPercent = evalObj.getNumber("splitPercent").orElse(66.0);
        int seed = evalObj.getNumber("seed").map(Double::intValue).orElse(1);
        Path suppliedTest = evalObj.getString("suppliedTestSet")
                .filter(s -> !s.isBlank())
                .map(Path::of)
                .orElse(null);

        List<Integer> ignored = new ArrayList<>();
        evalObj.getArr("ignoredAttributeIndices").ifPresent(arr -> {
            for (Json.Value v : arr.elements()) {
                if (v instanceof Json.Num num) {
                    ignored.add(num.intValue());
                }
            }
        });

        RunRequest request = new RunRequest(
                runId,
                taskKind,
                datasetId,
                schemeClassName,
                optionString,
                secondaryScheme,
                secondaryOption,
                classIndex,
                new EvalConfig(evalMode, folds, splitPercent, seed, suppliedTest, ignored),
                executionMode);
        return new SubprocessRequest(request, datasetPath, datasetName, datasetFingerprint);
    }

    static String serializeProgressEvent(RunProgress progress) {
        Map<String, Json.Value> map = new LinkedHashMap<>();
        map.put("runId", new Json.Str(progress.runId()));
        map.put("phase", new Json.Str(progress.phase()));
        double safeFraction = Double.isFinite(progress.fraction()) ? progress.fraction() : 0.0;
        map.put("fraction", new Json.Num(safeFraction));
        map.put("message", new Json.Str(progress.message()));
        return EVENT_PREFIX + Json.stringify(new Json.Obj(map), false);
    }

    static Optional<RunProgress> parseProgressEvent(String line) {
        if (line == null || !line.startsWith(EVENT_PREFIX)) {
            return Optional.empty();
        }
        String payload = line.substring(EVENT_PREFIX.length()).trim();
        if (payload.isEmpty()) {
            return Optional.empty();
        }
        try {
            Json.Value parsed = Json.parse(payload);
            if (!(parsed instanceof Json.Obj obj)) {
                return Optional.empty();
            }
            return Optional.of(new RunProgress(
                    obj.getString("runId").orElse(""),
                    obj.getString("phase").orElse(""),
                    obj.getNumber("fraction").orElse(0.0),
                    obj.getString("message").orElse("")));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    static String serializeResult(RunResult result) {
        Objects.requireNonNull(result, "result");
        Map<String, Json.Value> root = new LinkedHashMap<>();
        root.put("runId", new Json.Str(result.runId()));
        root.put("taskKind", new Json.Str(result.taskKind().name()));
        root.put("status", new Json.Str(result.status().name()));
        root.put("datasetName", new Json.Str(result.datasetName()));
        root.put("datasetFingerprint", new Json.Str(result.datasetFingerprint()));
        root.put("schemeClassName", new Json.Str(result.schemeClassName()));
        root.put("schemeDisplayName", new Json.Str(result.schemeDisplayName()));
        root.put("canonicalOptionString", new Json.Str(result.canonicalOptionString()));
        root.put("secondarySchemeClassName", new Json.Str(result.secondarySchemeClassName()));
        root.put("secondaryCanonicalOptionString",
                new Json.Str(result.secondaryCanonicalOptionString()));
        root.put("evalSummary", new Json.Str(result.evalSummary()));
        root.put("startedAt", new Json.Str(result.startedAt().toString()));
        root.put("durationMillis", new Json.Num(result.durationMillis()));
        root.put("verbatimOutput", new Json.Str(result.verbatimOutput()));

        Map<String, Json.Value> metricsMap = new LinkedHashMap<>();
        for (Map.Entry<String, Double> entry : result.metrics().entrySet()) {
            Double value = entry.getValue();
            if (entry.getKey() != null && value != null && Double.isFinite(value)) {
                metricsMap.put(entry.getKey(), new Json.Num(value));
            }
        }
        root.put("metrics", new Json.Obj(metricsMap));

        List<Json.Value> warningArr = new ArrayList<>(result.warnings().size());
        for (String warning : result.warnings()) {
            if (warning != null) {
                warningArr.add(new Json.Str(warning));
            }
        }
        root.put("warnings", new Json.Arr(warningArr));

        root.put("errorMessage", new Json.Str(result.errorMessage()));
        root.put("treeDotGraph", new Json.Str(result.treeDotGraph()));

        List<Json.Value> selectedArr = new ArrayList<>(result.selectedAttributeIndices().size());
        for (Integer idx : result.selectedAttributeIndices()) {
            if (idx != null) {
                selectedArr.add(new Json.Num(idx));
            }
        }
        root.put("selectedAttributeIndices", new Json.Arr(selectedArr));

        return Json.stringify(new Json.Obj(root), true) + "\n";
    }

    static RunResult parseResult(String jsonText) {
        Json.Value parsed = Json.parse(jsonText);
        if (!(parsed instanceof Json.Obj obj)) {
            throw new IllegalArgumentException("Subprocess result JSON must be an object");
        }
        String runId = obj.getString("runId").orElse("");
        TaskKind taskKind = TaskKind.valueOf(obj.getString("taskKind").orElse("CLASSIFY"));
        RunStatus status = RunStatus.valueOf(obj.getString("status").orElse("FAILED"));
        String datasetName = obj.getString("datasetName").orElse("");
        String datasetFingerprint = obj.getString("datasetFingerprint").orElse("");
        String schemeClassName = obj.getString("schemeClassName").orElse("");
        String schemeDisplayName = obj.getString("schemeDisplayName").orElse("");
        String canonicalOptionString = obj.getString("canonicalOptionString").orElse("");
        String secondaryScheme = obj.getString("secondarySchemeClassName").orElse("");
        String secondaryOption = obj.getString("secondaryCanonicalOptionString").orElse("");
        String evalSummary = obj.getString("evalSummary").orElse("");
        Instant startedAt = obj.getString("startedAt")
                .map(SubprocessProtocol::parseInstantSafely)
                .orElseGet(Instant::now);
        long durationMillis = obj.getNumber("durationMillis").map(Double::longValue).orElse(0L);
        String verbatimOutput = obj.getString("verbatimOutput").orElse("");

        Map<String, Double> metrics = new LinkedHashMap<>();
        obj.getObj("metrics").ifPresent(m -> {
            for (Map.Entry<String, Json.Value> entry : m.entries().entrySet()) {
                if (entry.getValue() instanceof Json.Num num && Double.isFinite(num.value())) {
                    metrics.put(entry.getKey(), num.value());
                }
            }
        });

        List<String> warnings = new ArrayList<>();
        obj.getArr("warnings").ifPresent(arr -> {
            for (Json.Value v : arr.elements()) {
                if (v instanceof Json.Str str) {
                    warnings.add(str.value());
                }
            }
        });

        String errorMessage = obj.getString("errorMessage").orElse("");
        String treeDotGraph = obj.getString("treeDotGraph").orElse("");

        List<Integer> selectedAttrs = new ArrayList<>();
        obj.getArr("selectedAttributeIndices").ifPresent(arr -> {
            for (Json.Value v : arr.elements()) {
                if (v instanceof Json.Num num) {
                    selectedAttrs.add(num.intValue());
                }
            }
        });

        return new RunResult(
                runId,
                taskKind,
                status,
                datasetName,
                datasetFingerprint,
                schemeClassName,
                schemeDisplayName,
                canonicalOptionString,
                secondaryScheme,
                secondaryOption,
                evalSummary,
                startedAt,
                durationMillis,
                verbatimOutput,
                metrics,
                warnings,
                errorMessage,
                treeDotGraph,
                selectedAttrs);
    }

    static void writeAtomicUtf8(Path targetFile, String content) throws IOException {
        Objects.requireNonNull(targetFile, "targetFile");
        Objects.requireNonNull(content, "content");
        Path parent = targetFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        String baseName = targetFile.getFileName() != null
                ? targetFile.getFileName().toString()
                : "output";
        Path tempFile = Files.createTempFile(
                parent != null ? parent : Path.of("."), baseName + ".", ".tmp");
        try {
            Files.writeString(tempFile, content, StandardCharsets.UTF_8);
            try {
                Files.move(
                        tempFile,
                        targetFile,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            try {
                Files.deleteIfExists(tempFile);
            } catch (IOException ignored) {
                // Best-effort temp cleanup.
            }
        }
    }

    /**
     * Quotes and escapes an argument for OpenJDK {@code @argfile} parsing so Windows backslashes,
     * spaces, and {@code #} characters reach the child JVM intact.
     */
    static String quoteJavaArgFileToken(String raw) {
        String value = raw == null ? "" : raw;
        StringBuilder out = new StringBuilder(value.length() + 8);
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> out.append(c);
            }
        }
        out.append('"');
        return out.toString();
    }

    static Path resolveJavaExecutable(boolean preferWindowless) {
        String javaHome = System.getProperty("java.home");
        if (javaHome == null || javaHome.isBlank()) {
            return Path.of(isWindows() ? "java.exe" : "java");
        }
        Path binDir = Path.of(javaHome, "bin");
        if (isWindows()) {
            if (preferWindowless) {
                Path javaw = binDir.resolve("javaw.exe");
                if (Files.isRegularFile(javaw)) {
                    return javaw;
                }
            }
            Path javaExe = binDir.resolve("java.exe");
            if (Files.isRegularFile(javaExe)) {
                return javaExe;
            }
        }
        Path unixJava = binDir.resolve("java");
        if (Files.isRegularFile(unixJava)) {
            return unixJava;
        }
        return Path.of(isWindows() ? "java.exe" : "java");
    }

    static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    static void deleteDirectoryQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // Best-effort cleanup of temporary run directories.
        }
    }

    private static Instant parseInstantSafely(String raw) {
        try {
            return Instant.parse(raw);
        } catch (RuntimeException ex) {
            return Instant.now();
        }
    }
}
