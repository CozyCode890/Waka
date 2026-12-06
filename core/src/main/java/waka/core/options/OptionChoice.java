package waka.core.options;

import java.util.Objects;

/**
 * One selectable value for an {@link OptionKind#CHOICE} option.
 *
 * @param value raw CLI argument value passed after the flag (for example {@code "0"})
 * @param label human-readable description shown in the UI (for example {@code "Normalize training data"})
 */
public record OptionChoice(String value, String label) {

    public OptionChoice {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(label, "label");
        value = value.trim();
        label = label.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Choice value must not be blank");
        }
        if (label.isEmpty()) {
            label = value;
        }
    }
}
