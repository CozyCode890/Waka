package waka.core.engine;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import waka.core.data.DatasetId;

/**
 * Immutable request describing a Weka execution task submitted to {@link WekaEngine}.
 */
public record RunRequest(
        String runId,
        TaskKind taskKind,
        DatasetId datasetId,
        String schemeClassName,
        String optionString,
        String secondarySchemeClassName,
        String secondaryOptionString,
        int classIndex,
        EvalConfig evalConfig,
        ExecutionMode executionMode) {

    public RunRequest {
        runId = (runId == null || runId.isBlank()) ? UUID.randomUUID().toString() : runId.trim();
        Objects.requireNonNull(taskKind, "taskKind");
        Objects.requireNonNull(datasetId, "datasetId");
        schemeClassName = schemeClassName == null ? "" : schemeClassName.trim();
        optionString = optionString == null ? "" : optionString.trim();
        secondarySchemeClassName = secondarySchemeClassName == null
                ? ""
                : secondarySchemeClassName.trim();
        secondaryOptionString = secondaryOptionString == null ? "" : secondaryOptionString.trim();
        evalConfig = evalConfig == null
                ? new EvalConfig("CROSS_VALIDATION", 10, 66.0, 1, null, List.of())
                : evalConfig;
        executionMode = executionMode == null ? ExecutionMode.AUTO : executionMode;
    }
}
