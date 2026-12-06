package waka.core.options;

import java.util.Objects;

/**
 * Describes an option that Weka silently dropped or modified when applying a configuration.
 *
 * @param flag normalized CLI flag without leading {@code '-'} (for example {@code "C"} or {@code "M"})
 * @param requestedValue value requested by the user
 * @param effectiveValue value actually retained by Weka, or {@code "(dropped)"} when omitted
 * @param message localized human-readable explanation of the change
 */
public record OptionWarning(
        String flag,
        String requestedValue,
        String effectiveValue,
        String message) {

    public OptionWarning {
        flag = OptionSpec.normalizeFlag(flag);
        Objects.requireNonNull(requestedValue, "requestedValue");
        Objects.requireNonNull(effectiveValue, "effectiveValue");
        Objects.requireNonNull(message, "message");
    }
}
