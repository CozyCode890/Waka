package waka.core.history;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import waka.core.engine.RunStatus;
import waka.core.engine.TaskKind;

/**
 * Immutable metadata record for one persisted Weka run stored in {@code history/index.json}.
 */
public record RunRecord(
        String runId,
        TaskKind taskKind,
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
        RunStatus status,
        Map<String, Double> metrics,
        List<String> warnings) {

    public RunRecord {
        Objects.requireNonNull(runId, "runId");
        runId = runId.trim();
        if (runId.isEmpty()) {
            throw new IllegalArgumentException("runId must not be blank");
        }
        Objects.requireNonNull(taskKind, "taskKind");
        datasetName = datasetName == null ? "" : datasetName;
        datasetFingerprint = datasetFingerprint == null ? "" : datasetFingerprint;
        schemeClassName = schemeClassName == null ? "" : schemeClassName;
        schemeDisplayName = schemeDisplayName == null ? "" : schemeDisplayName;
        canonicalOptionString = canonicalOptionString == null ? "" : canonicalOptionString;
        secondarySchemeClassName = secondarySchemeClassName == null ? "" : secondarySchemeClassName;
        secondaryCanonicalOptionString = secondaryCanonicalOptionString == null
                ? ""
                : secondaryCanonicalOptionString;
        evalSummary = evalSummary == null ? "" : evalSummary;
        startedAt = startedAt == null ? Instant.now() : startedAt;
        durationMillis = Math.max(0L, durationMillis);
        Objects.requireNonNull(status, "status");
        metrics = copyFiniteMetrics(metrics);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    /** Returns the composite {@link RunKey} identifying this configuration and dataset. */
    public RunKey key() {
        return new RunKey(canonicalOptionString, datasetFingerprint);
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
