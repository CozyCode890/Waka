package waka.core.history;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import waka.core.WakaPaths;
import waka.core.engine.RunResult;
import waka.core.engine.RunStatus;
import waka.core.engine.TaskKind;
import waka.core.json.Json;
import waka.core.options.OptionCodec;

/**
 * Persistent store for completed and recorded Weka runs under {@code WakaPaths.configDir()/history/}.
 *
 * <p>Metadata is indexed atomically in {@code history/index.json} (written via a sibling {@code .tmp}
 * file and {@code ATOMIC_MOVE} where supported), while each run's verbatim Weka output is stored in
 * {@code history/outputs/<runId>.txt}. Malformed index files never crash startup: {@link #listAll()}
 * returns an empty list and diagnostics are exposed via {@link #lastErrors()}.
 */
public final class RunHistoryStore {

    private static final String INDEX_FILE_NAME = "index.json";
    private static final String OUTPUTS_DIR_NAME = "outputs";
    private static final int INDEX_VERSION = 1;

    private final Path historyDir;
    private final Path indexFile;
    private final Path outputsDir;
    private final List<RunRecord> records = new ArrayList<>();
    private List<String> lastErrors = List.of();

    public RunHistoryStore(Path configDir) {
        Objects.requireNonNull(configDir, "configDir");
        this.historyDir = WakaPaths.historyDir(configDir);
        this.indexFile = historyDir.resolve(INDEX_FILE_NAME);
        this.outputsDir = historyDir.resolve(OUTPUTS_DIR_NAME);
        loadIndex();
    }

    /** Returns the {@code history} directory managed by this store. */
    public Path historyDir() {
        return historyDir;
    }

    /**
     * Persists {@code result} into {@code index.json} and {@code outputs/<runId>.txt}.
     *
     * @throws NullPointerException if {@code result} is null
     * @throws UncheckedIOException if writing the output file or index fails
     */
    public synchronized RunRecord save(RunResult result) {
        Objects.requireNonNull(result, "result");
        String runId = result.runId().isBlank()
                ? UUID.randomUUID().toString()
                : sanitizeRunId(result.runId());

        RunRecord record = new RunRecord(
                runId,
                result.taskKind(),
                result.datasetName(),
                result.datasetFingerprint(),
                result.schemeClassName(),
                result.schemeDisplayName(),
                result.canonicalOptionString(),
                result.secondarySchemeClassName(),
                result.secondaryCanonicalOptionString(),
                result.evalSummary(),
                result.startedAt(),
                result.durationMillis(),
                result.status(),
                result.metrics(),
                result.warnings());

        writeOutputAtomically(runId, result.verbatimOutput());
        removeByIdInMemory(runId);
        insertOrdered(record, true);
        writeIndexAtomically();
        this.lastErrors = List.of();
        return record;
    }

    /** Returns an immutable snapshot of all indexed runs in newest-first order. */
    public synchronized List<RunRecord> listAll() {
        return List.copyOf(records);
    }

    /** Returns all indexed runs whose dataset SHA-256 fingerprint matches {@code datasetFingerprint}. */
    public synchronized List<RunRecord> listForDataset(String datasetFingerprint) {
        if (datasetFingerprint == null || datasetFingerprint.isBlank()) {
            return List.of();
        }
        List<RunRecord> matches = new ArrayList<>();
        for (RunRecord record : records) {
            if (datasetFingerprint.equals(record.datasetFingerprint())) {
                matches.add(record);
            }
        }
        return List.copyOf(matches);
    }

    /** Returns all runs matching the composite key {@code (optionString, datasetFingerprint)}. */
    public synchronized List<RunRecord> findByKey(String optionString, String datasetFingerprint) {
        RunKey target = new RunKey(optionString, datasetFingerprint);
        List<RunRecord> matches = new ArrayList<>();
        for (RunRecord record : records) {
            if (record.key().equals(target)) {
                matches.add(record);
            }
        }
        return List.copyOf(matches);
    }

    /** Finds a single persisted run by its unique {@code runId}. */
    public synchronized Optional<RunRecord> findById(String runId) {
        if (runId == null || runId.isBlank()) {
            return Optional.empty();
        }
        for (RunRecord record : records) {
            if (record.runId().equals(runId)) {
                return Optional.of(record);
            }
        }
        return Optional.empty();
    }

    /**
     * Reads the verbatim Weka output from {@code outputs/<runId>.txt}, or returns {@code ""} if
     * the file is absent.
     */
    public synchronized String loadVerbatimOutput(String runId) {
        Objects.requireNonNull(runId, "runId");
        Path outputFile = outputFileFor(sanitizeRunId(runId));
        if (!Files.isRegularFile(outputFile)) {
            return "";
        }
        try {
            return Files.readString(outputFile, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to read verbatim output for run " + runId, ex);
        }
    }

    /**
     * Removes {@code runId} from the index and deletes its verbatim output file, returning the
     * deleted record so callers can offer non-modal Undo.
     */
    public synchronized Optional<RunRecord> delete(String runId) {
        if (runId == null || runId.isBlank()) {
            return Optional.empty();
        }
        Optional<RunRecord> removed = removeByIdInMemory(runId);
        if (removed.isEmpty()) {
            return Optional.empty();
        }
        writeIndexAtomically();
        try {
            Files.deleteIfExists(outputFileFor(sanitizeRunId(runId)));
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to delete verbatim output for run " + runId, ex);
        }
        return removed;
    }

    /** Restores a previously deleted {@link RunRecord} and its verbatim output text. */
    public synchronized void restore(RunRecord record, String verbatimOutput) {
        Objects.requireNonNull(record, "record");
        String safeId = sanitizeRunId(record.runId());
        RunRecord normalized = new RunRecord(
                safeId,
                record.taskKind(),
                record.datasetName(),
                record.datasetFingerprint(),
                record.schemeClassName(),
                record.schemeDisplayName(),
                record.canonicalOptionString(),
                record.secondarySchemeClassName(),
                record.secondaryCanonicalOptionString(),
                record.evalSummary(),
                record.startedAt(),
                record.durationMillis(),
                record.status(),
                record.metrics(),
                record.warnings());

        writeOutputAtomically(safeId, verbatimOutput == null ? "" : verbatimOutput);
        removeByIdInMemory(safeId);
        insertOrdered(normalized, false);
        writeIndexAtomically();
        this.lastErrors = List.of();
    }

    /**
     * Builds a side-by-side {@link RunComparison} between {@code leftRunId} and {@code rightRunId},
     * computing {@link OptionDiff}, {@link MetricDelta} ({@code right - left}), and loading both
     * verbatim outputs.
     *
     * @throws IllegalArgumentException if either run id does not exist in this store
     */
    public synchronized RunComparison compare(String leftRunId, String rightRunId) {
        Objects.requireNonNull(leftRunId, "leftRunId");
        Objects.requireNonNull(rightRunId, "rightRunId");

        RunRecord left = findById(leftRunId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown left run id: " + leftRunId));
        RunRecord right = findById(rightRunId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown right run id: " + rightRunId));

        boolean sameDataset = !left.datasetFingerprint().isBlank()
                ? left.datasetFingerprint().equals(right.datasetFingerprint())
                : !left.datasetName().isBlank() && left.datasetName().equals(right.datasetName());
        boolean sameScheme = !left.schemeClassName().isBlank()
                && left.schemeClassName().equals(right.schemeClassName())
                && Objects.equals(left.secondarySchemeClassName(), right.secondarySchemeClassName());

        List<OptionDiff> optionDiffs = computeOptionDiffs(left, right);
        List<MetricDelta> metricDeltas = computeMetricDeltas(left, right);
        String leftVerbatim = loadVerbatimOutput(left.runId());
        String rightVerbatim = loadVerbatimOutput(right.runId());

        return new RunComparison(
                left,
                right,
                sameDataset,
                sameScheme,
                optionDiffs,
                metricDeltas,
                leftVerbatim,
                rightVerbatim);
    }

    /** Returns any parse or I/O errors recorded during the most recent index load. */
    public synchronized List<String> lastErrors() {
        return lastErrors;
    }

    private void loadIndex() {
        records.clear();
        List<String> errors = new ArrayList<>();
        if (!Files.exists(indexFile)) {
            this.lastErrors = List.of();
            return;
        }

        String content;
        try {
            content = Files.readString(indexFile, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            errors.add("Failed to read history index: " + ex.getMessage());
            this.lastErrors = List.copyOf(errors);
            return;
        }

        Json.Value root;
        try {
            root = Json.parse(content);
        } catch (Json.JsonException ex) {
            errors.add("Malformed history index JSON at line "
                    + ex.line() + ", column " + ex.column() + ": " + ex.getMessage());
            this.lastErrors = List.copyOf(errors);
            return;
        }

        if (!(root instanceof Json.Obj rootObj)) {
            errors.add("Expected a JSON object in history/index.json");
            this.lastErrors = List.copyOf(errors);
            return;
        }

        Optional<Json.Value> runsVal = rootObj.find("runs");
        if (runsVal.isEmpty()) {
            this.lastErrors = List.of();
            return;
        }
        if (!(runsVal.get() instanceof Json.Arr runsArr)) {
            errors.add("Expected 'runs' array in history/index.json");
            this.lastErrors = List.copyOf(errors);
            return;
        }

        for (int i = 0; i < runsArr.size(); i++) {
            Json.Value element = runsArr.get(i);
            if (!(element instanceof Json.Obj entryObj)) {
                errors.add("Run entry #" + i + " is not a JSON object");
                continue;
            }
            parseRunRecord(entryObj, i, errors).ifPresent(records::add);
        }

        this.lastErrors = List.copyOf(errors);
    }

    private Optional<RunRecord> parseRunRecord(Json.Obj obj, int index, List<String> errors) {
        String runId = obj.getString("runId").orElse("").trim();
        if (runId.isEmpty()) {
            errors.add("Run entry #" + index + " is missing 'runId'");
            return Optional.empty();
        }
        String safeId;
        try {
            safeId = sanitizeRunId(runId);
        } catch (IllegalArgumentException ex) {
            errors.add("Run entry #" + index + " has invalid runId: " + ex.getMessage());
            return Optional.empty();
        }

        Optional<TaskKind> taskKindOpt = parseEnum(
                TaskKind.class, obj.getString("taskKind").orElse(""));
        if (taskKindOpt.isEmpty()) {
            errors.add("Run entry '" + safeId + "' has invalid 'taskKind'");
            return Optional.empty();
        }

        Optional<RunStatus> statusOpt = parseEnum(
                RunStatus.class, obj.getString("status").orElse(""));
        if (statusOpt.isEmpty()) {
            errors.add("Run entry '" + safeId + "' has invalid 'status'");
            return Optional.empty();
        }

        Instant startedAt;
        String startedRaw = obj.getString("startedAt").orElse("");
        try {
            startedAt = Instant.parse(startedRaw);
        } catch (DateTimeParseException ex) {
            errors.add("Run entry '" + safeId + "' has invalid 'startedAt': " + startedRaw);
            return Optional.empty();
        }

        long durationMillis = obj.getNumber("durationMillis")
                .map(Double::longValue)
                .map(v -> Math.max(0L, v))
                .orElse(0L);

        Map<String, Double> metrics = new LinkedHashMap<>();
        Optional<Json.Obj> metricsObj = obj.getObj("metrics");
        if (metricsObj.isPresent()) {
            for (Map.Entry<String, Json.Value> entry : metricsObj.get().entries().entrySet()) {
                if (entry.getValue() instanceof Json.Num(var num) && Double.isFinite(num)) {
                    metrics.put(entry.getKey(), num);
                }
            }
        }

        List<String> warnings = new ArrayList<>();
        Optional<Json.Arr> warningsArr = obj.getArr("warnings");
        if (warningsArr.isPresent()) {
            for (Json.Value val : warningsArr.get().elements()) {
                if (val instanceof Json.Str(var text)) {
                    warnings.add(text);
                }
            }
        }

        return Optional.of(new RunRecord(
                safeId,
                taskKindOpt.get(),
                obj.getString("datasetName").orElse(""),
                obj.getString("datasetFingerprint").orElse(""),
                obj.getString("schemeClassName").orElse(""),
                obj.getString("schemeDisplayName").orElse(""),
                obj.getString("canonicalOptionString").orElse(""),
                obj.getString("secondarySchemeClassName").orElse(""),
                obj.getString("secondaryCanonicalOptionString").orElse(""),
                obj.getString("evalSummary").orElse(""),
                startedAt,
                durationMillis,
                statusOpt.get(),
                metrics,
                warnings));
    }

    private void writeIndexAtomically() {
        List<Json.Value> serializedRuns = new ArrayList<>(records.size());
        for (RunRecord record : records) {
            serializedRuns.add(toJson(record));
        }
        Map<String, Json.Value> root = new LinkedHashMap<>();
        root.put("version", new Json.Num(INDEX_VERSION));
        root.put("runs", new Json.Arr(serializedRuns));

        String jsonText = Json.stringify(new Json.Obj(root), true) + "\n";
        writeAtomically(historyDir, indexFile, "index.", jsonText);
    }

    private void writeOutputAtomically(String runId, String verbatimOutput) {
        String content = verbatimOutput == null ? "" : verbatimOutput;
        writeAtomically(outputsDir, outputFileFor(runId), "output.", content);
    }

    private static void writeAtomically(Path dir, Path target, String tempPrefix, String content) {
        Path tempFile = null;
        try {
            Files.createDirectories(dir);
            tempFile = Files.createTempFile(dir, tempPrefix, ".tmp");
            Files.writeString(tempFile, content, StandardCharsets.UTF_8);
            try {
                Files.move(
                        tempFile,
                        target,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to write " + target, ex);
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                    // Best-effort cleanup of temp file after a failed write.
                }
            }
        }
    }

    private static Json.Obj toJson(RunRecord record) {
        Map<String, Json.Value> entries = new LinkedHashMap<>();
        entries.put("runId", new Json.Str(record.runId()));
        entries.put("taskKind", new Json.Str(record.taskKind().name()));
        entries.put("datasetName", new Json.Str(record.datasetName()));
        entries.put("datasetFingerprint", new Json.Str(record.datasetFingerprint()));
        entries.put("schemeClassName", new Json.Str(record.schemeClassName()));
        entries.put("schemeDisplayName", new Json.Str(record.schemeDisplayName()));
        entries.put("canonicalOptionString", new Json.Str(record.canonicalOptionString()));
        entries.put("secondarySchemeClassName", new Json.Str(record.secondarySchemeClassName()));
        entries.put(
                "secondaryCanonicalOptionString",
                new Json.Str(record.secondaryCanonicalOptionString()));
        entries.put("evalSummary", new Json.Str(record.evalSummary()));
        entries.put("startedAt", new Json.Str(record.startedAt().toString()));
        entries.put("durationMillis", new Json.Num(record.durationMillis()));
        entries.put("status", new Json.Str(record.status().name()));

        Map<String, Json.Value> metricsMap = new LinkedHashMap<>();
        for (Map.Entry<String, Double> metric : record.metrics().entrySet()) {
            if (metric.getValue() != null && Double.isFinite(metric.getValue())) {
                metricsMap.put(metric.getKey(), new Json.Num(metric.getValue()));
            }
        }
        entries.put("metrics", new Json.Obj(metricsMap));

        List<Json.Value> warningsList = new ArrayList<>(record.warnings().size());
        for (String warning : record.warnings()) {
            warningsList.add(new Json.Str(warning));
        }
        entries.put("warnings", new Json.Arr(warningsList));
        return new Json.Obj(entries);
    }

    private Optional<RunRecord> removeByIdInMemory(String runId) {
        for (int i = 0; i < records.size(); i++) {
            if (records.get(i).runId().equals(runId)) {
                return Optional.of(records.remove(i));
            }
        }
        return Optional.empty();
    }

    private void insertOrdered(RunRecord record, boolean newestFirstOnTie) {
        for (int i = 0; i < records.size(); i++) {
            int cmp = record.startedAt().compareTo(records.get(i).startedAt());
            if (newestFirstOnTie ? cmp >= 0 : cmp > 0) {
                records.add(i, record);
                return;
            }
        }
        records.add(record);
    }

    private Path outputFileFor(String runId) {
        return outputsDir.resolve(runId + ".txt");
    }

    private static String sanitizeRunId(String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()
                || trimmed.contains("/")
                || trimmed.contains("\\")
                || trimmed.contains("..")) {
            throw new IllegalArgumentException("Invalid runId: " + raw);
        }
        return trimmed;
    }

    private static <E extends Enum<E>> Optional<E> parseEnum(Class<E> enumType, String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(Enum.valueOf(enumType, raw.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private static List<OptionDiff> computeOptionDiffs(RunRecord left, RunRecord right) {
        Map<String, String> leftMap = parseOptionFlags(left.canonicalOptionString(), "");
        Map<String, String> rightMap = parseOptionFlags(right.canonicalOptionString(), "");

        if (!left.secondaryCanonicalOptionString().isBlank()
                || !right.secondaryCanonicalOptionString().isBlank()) {
            leftMap.putAll(parseOptionFlags(left.secondaryCanonicalOptionString(), "secondary "));
            rightMap.putAll(parseOptionFlags(right.secondaryCanonicalOptionString(), "secondary "));
        }

        Set<String> allFlags = new LinkedHashSet<>(leftMap.keySet());
        allFlags.addAll(rightMap.keySet());

        List<OptionDiff> diffs = new ArrayList<>();
        for (String flag : allFlags) {
            String lVal = leftMap.get(flag);
            String rVal = rightMap.get(flag);
            if (!Objects.equals(lVal, rVal)) {
                diffs.add(new OptionDiff(flag, lVal, rVal));
            }
        }
        return List.copyOf(diffs);
    }

    private static Map<String, String> parseOptionFlags(String optionString, String keyPrefix) {
        Map<String, String> map = new LinkedHashMap<>();
        if (optionString == null || optionString.isBlank()) {
            return map;
        }
        String[] tokens;
        try {
            tokens = OptionCodec.splitOptions(optionString);
        } catch (IllegalArgumentException ex) {
            tokens = optionString.trim().split("\\s+");
        }

        int i = 0;
        while (i < tokens.length) {
            String token = tokens[i];
            if (token == null || token.isEmpty()) {
                i++;
                continue;
            }
            if ("--".equals(token)) {
                break;
            }
            if (!isFlagToken(token)) {
                i++;
                continue;
            }
            String flag = keyPrefix + normalizeCliFlag(token);
            if (i + 1 < tokens.length
                    && tokens[i + 1] != null
                    && !"--".equals(tokens[i + 1])
                    && !isFlagToken(tokens[i + 1])) {
                map.put(flag, tokens[i + 1]);
                i += 2;
            } else {
                map.put(flag, "true");
                i++;
            }
        }
        return map;
    }

    private static boolean isFlagToken(String token) {
        if (token.length() < 2 || token.charAt(0) != '-') {
            return false;
        }
        char second = token.charAt(1);
        return !Character.isDigit(second) && second != '.';
    }

    private static String normalizeCliFlag(String rawFlag) {
        int index = 0;
        while (index < rawFlag.length() && rawFlag.charAt(index) == '-') {
            index++;
        }
        return "-" + rawFlag.substring(index);
    }

    private static List<MetricDelta> computeMetricDeltas(RunRecord left, RunRecord right) {
        Set<String> keys = new LinkedHashSet<>(left.metrics().keySet());
        keys.addAll(right.metrics().keySet());

        List<MetricDelta> deltas = new ArrayList<>(keys.size());
        for (String key : keys) {
            Double leftVal = left.metrics().get(key);
            Double rightVal = right.metrics().get(key);
            Double delta = (leftVal != null
                    && rightVal != null
                    && Double.isFinite(leftVal)
                    && Double.isFinite(rightVal))
                    ? (rightVal - leftVal)
                    : null;
            deltas.add(new MetricDelta(key, leftVal, rightVal, delta));
        }
        return List.copyOf(deltas);
    }
}
