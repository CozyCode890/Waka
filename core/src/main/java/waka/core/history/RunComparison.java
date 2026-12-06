package waka.core.history;

import java.util.List;
import java.util.Objects;

/**
 * Side-by-side comparison of two persisted {@link RunRecord} entries, including option diffs,
 * metric deltas, and both verbatim Weka outputs.
 */
public record RunComparison(
        RunRecord left,
        RunRecord right,
        boolean sameDataset,
        boolean sameScheme,
        List<OptionDiff> optionDiffs,
        List<MetricDelta> metricDeltas,
        String leftVerbatim,
        String rightVerbatim) {

    public RunComparison {
        Objects.requireNonNull(left, "left");
        Objects.requireNonNull(right, "right");
        optionDiffs = optionDiffs == null ? List.of() : List.copyOf(optionDiffs);
        metricDeltas = metricDeltas == null ? List.of() : List.copyOf(metricDeltas);
        leftVerbatim = leftVerbatim == null ? "" : leftVerbatim;
        rightVerbatim = rightVerbatim == null ? "" : rightVerbatim;
    }
}
