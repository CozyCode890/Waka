package waka.core.data;

import java.util.List;
import java.util.Objects;

/**
 * Immutable binned distribution of an attribute, optionally stacked by nominal class values.
 */
public record AttributeHistogram(
        int attributeIndex,
        String attributeName,
        boolean numeric,
        List<String> classLabels,
        List<HistogramBin> bins) {

    public AttributeHistogram {
        Objects.requireNonNull(attributeName, "attributeName");
        classLabels = classLabels == null ? List.of() : List.copyOf(classLabels);
        bins = bins == null ? List.of() : List.copyOf(bins);
    }
}
