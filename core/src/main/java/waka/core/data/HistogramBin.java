package waka.core.data;

/**
 * One bin in an {@link AttributeHistogram}, broken down by class label index.
 */
public record HistogramBin(
        String label,
        double rangeStart,
        double rangeEnd,
        int totalCount,
        int[] countsByClass) {

    public HistogramBin {
        label = label == null ? "" : label;
        countsByClass = countsByClass == null ? new int[0] : countsByClass.clone();
    }
}
