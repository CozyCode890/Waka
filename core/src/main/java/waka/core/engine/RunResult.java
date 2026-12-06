package waka.core.engine;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable result produced by completing, cancelling, or failing a {@link RunRequest}.
 */
public record RunResult(
        String runId,
        TaskKind taskKind,
        RunStatus status,
        String datasetName,
        String datasetFingerprint,
        String schemeClassName,
        String schemeDisplayName,
        String canonicalOptionString,
        String secondarySchemeClassName,
        String secondaryCanonicalOptionString,
        String evalSummary,
        Instant startedAt,
        long durationMillis,
        String verbatimOutput,
        Map<String, Double> metrics,
        List<String> warnings,
        String errorMessage,
        String treeDotGraph,
        List<Integer> selectedAttributeIndices) {

    public RunResult {
        runId = runId == null ? "" : runId;
        Objects.requireNonNull(taskKind, "taskKind");
        Objects.requireNonNull(status, "status");
        datasetName = datasetName == null ? "" : datasetName;
        datasetFingerprint = datasetFingerprint == null ? "" : datasetFingerprint;
        schemeClassName = schemeClassName == null ? "" : schemeClassName;
        schemeDisplayName = schemeDisplayName == null ? "" : schemeDisplayName;
        canonicalOptionString = canonicalOptionString == null ? "" : canonicalOptionString;
        secondarySchemeClassName = secondarySchemeClassName == null
                ? ""
                : secondarySchemeClassName;
        secondaryCanonicalOptionString = secondaryCanonicalOptionString == null
                ? ""
                : secondaryCanonicalOptionString;
        evalSummary = evalSummary == null ? "" : evalSummary;
        startedAt = startedAt == null ? Instant.now() : startedAt;
        durationMillis = Math.max(0L, durationMillis);
        verbatimOutput = verbatimOutput == null ? "" : verbatimOutput;
        metrics = copyFiniteMetrics(metrics);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        errorMessage = errorMessage == null ? "" : errorMessage;
        treeDotGraph = treeDotGraph == null ? "" : treeDotGraph;
        selectedAttributeIndices = selectedAttributeIndices == null
                ? List.of()
                : List.copyOf(selectedAttributeIndices);
    }

    private static Map<String, Double> copyFiniteMetrics(Map<String, Double> source) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        Map<String, Double> copy = new LinkedHashMap<>(source.size());
        for (Map.Entry<String, Double> entry : source.entrySet()) {
            String key = entry.getKey();
            Double value = entry.getValue();
            if (key != null && value != null && Double.isFinite(value)) {
                copy.put(key, value);
            }
        }
        return Collections.unmodifiableMap(copy);
    }
}
