package waka.core.options;

import java.util.List;
import java.util.Optional;

/**
 * Outcome of applying a Weka CLI option string to an {@link OptionsModel}.
 *
 * @param error parsing or validation error if rejected, or empty when applied
 * @param warnings non-fatal warnings where Weka dropped or adjusted a requested option
 * @param effectiveOptionString canonical option string actually executed by Weka
 */
public record OptionApplyResult(
        Optional<String> error,
        List<OptionWarning> warnings,
        String effectiveOptionString) {

    public OptionApplyResult {
        error = error == null ? Optional.empty() : error;
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        effectiveOptionString = effectiveOptionString == null ? "" : effectiveOptionString;
    }
}
