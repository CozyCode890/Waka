package waka.core.options;

import java.util.List;
import java.util.Objects;

/**
 * Immutable metadata describing one configurable option on a Weka scheme.
 *
 * <p>All values stay plain Java strings, numbers, and enums so {@code waka.app} renders and edits
 * Weka schemes without importing any {@code weka.*} package.
 *
 * @param flag CLI flag name without any leading {@code '-'} (for example {@code "C"} or {@code "num-slots"})
 * @param displayName short human-readable label for the option row
 * @param description explanatory help text extracted from Weka metadata or overrides
 * @param kind editor input kind
 * @param defaultValue default value formatted as a CLI string ({@code "true"}/{@code "false"} for flags)
 * @param choices allowed values when {@code kind} is {@link OptionKind#CHOICE}, empty otherwise
 * @param advanced whether this option belongs under the collapsed advanced section
 * @param order relative display order (smaller numbers appear first)
 * @param nestedBaseClassName expected supertype FQCN for {@link OptionKind#NESTED_SCHEME}, or {@code ""}
 */
public record OptionSpec(
        String flag,
        String displayName,
        String description,
        OptionKind kind,
        String defaultValue,
        List<OptionChoice> choices,
        boolean advanced,
        int order,
        String nestedBaseClassName) {

    public OptionSpec {
        flag = normalizeFlag(flag);
        Objects.requireNonNull(displayName, "displayName");
        displayName = displayName.trim();
        if (displayName.isEmpty()) {
            displayName = flag;
        }
        description = description == null ? "" : description.trim();
        Objects.requireNonNull(kind, "kind");
        defaultValue = defaultValue == null ? "" : defaultValue;
        choices = choices == null ? List.of() : List.copyOf(choices);
        nestedBaseClassName = nestedBaseClassName == null ? "" : nestedBaseClassName.trim();
    }

    /** Returns the CLI flag prefixed with {@code '-'} (for example {@code "-C"}). */
    public String cliFlag() {
        return "-" + flag;
    }

    /** Returns {@code true} when this option belongs in the primary/basic group. */
    public boolean isBasic() {
        return !advanced;
    }

    static String normalizeFlag(String rawFlag) {
        Objects.requireNonNull(rawFlag, "flag");
        String trimmed = rawFlag.trim();
        while (trimmed.startsWith("-")) {
            trimmed = trimmed.substring(1);
        }
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Option flag must not be blank");
        }
        return trimmed;
    }
}
