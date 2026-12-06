package waka.core.data;

import java.util.List;
import java.util.Objects;

/**
 * Immutable summary statistics for a single dataset attribute.
 */
public record AttributeSummary(
        int index,
        String name,
        AttributeType type,
        int missingCount,
        double missingPercent,
        int distinctCount,
        int uniqueCount,
        double min,
        double max,
        double mean,
        double stdDev,
        List<String> nominalLabels,
        int[] nominalCounts) {

    public AttributeSummary {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(type, "type");
        nominalLabels = nominalLabels == null ? List.of() : List.copyOf(nominalLabels);
        nominalCounts = nominalCounts == null ? new int[0] : nominalCounts.clone();
    }
}
