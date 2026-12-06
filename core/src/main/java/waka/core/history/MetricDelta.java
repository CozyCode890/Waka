package waka.core.history;

import java.util.Objects;

/**
 * Signed comparison for a single evaluation metric between a left and right {@link RunRecord}.
 *
 * @param metricKey metric identifier from {@link RunRecord#metrics()}
 * @param leftValue metric value from the left run, or {@code null} if absent
 * @param rightValue metric value from the right run, or {@code null} if absent
 * @param delta {@code rightValue - leftValue} when both values are finite, otherwise {@code null}
 */
public record MetricDelta(String metricKey, Double leftValue, Double rightValue, Double delta) {

    public MetricDelta {
        Objects.requireNonNull(metricKey, "metricKey");
    }
}
