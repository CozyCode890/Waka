package waka.core.history;

import java.util.Objects;

/**
 * Represents a single CLI option flag whose effective value differs between two runs.
 *
 * @param flag normalized CLI flag including leading {@code '-'} (for example {@code "-C"})
 * @param leftValue value in the left run ({@code "true"} for boolean flags), or {@code null} if unset
 * @param rightValue value in the right run ({@code "true"} for boolean flags), or {@code null} if unset
 */
public record OptionDiff(String flag, String leftValue, String rightValue) {

    public OptionDiff {
        Objects.requireNonNull(flag, "flag");
    }
}
