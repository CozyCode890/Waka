package waka.core.options;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Mutable, UI-independent editing model for one Weka scheme's options.
 *
 * <p>Backs the S02 options editor form and synchronizes two-way with the toolbar's CLI option
 * string through {@link OptionCodec}.
 */
public final class OptionsModel {

    private final SchemeDescriptor scheme;
    private final Map<String, OptionSpec> specsByFlag;
    private final Map<String, String> values;
    private List<OptionWarning> lastWarnings = List.of();

    /**
     * Creates a model initialized to the default values declared by {@code scheme}.
     *
     * @throws NullPointerException if {@code scheme} is null
     */
    public OptionsModel(SchemeDescriptor scheme) {
        this.scheme = Objects.requireNonNull(scheme, "scheme");
        Map<String, OptionSpec> specMap = new LinkedHashMap<>();
        Map<String, String> valueMap = new LinkedHashMap<>();
        for (OptionSpec spec : scheme.options()) {
            specMap.put(spec.flag(), spec);
            valueMap.put(spec.flag(), spec.defaultValue());
        }
        this.specsByFlag = Collections.unmodifiableMap(specMap);
        this.values = valueMap;
    }

    /** Returns the immutable descriptor of the scheme being edited. */
    public SchemeDescriptor scheme() {
        return scheme;
    }

    /**
     * Returns the current string value for {@code flag} (with or without leading {@code '-'}).
     *
     * @throws IllegalArgumentException if {@code flag} is not declared on this scheme
     */
    public String valueOf(String flag) {
        OptionSpec spec = requireSpec(flag);
        return values.get(spec.flag());
    }

    /**
     * Sets the string value for {@code flag} (with or without leading {@code '-'}).
     *
     * @throws NullPointerException if {@code flag} or {@code value} is null
     * @throws IllegalArgumentException if {@code flag} is not declared on this scheme
     */
    public void setValue(String flag, String value) {
        OptionSpec spec = requireSpec(flag);
        Objects.requireNonNull(value, "value");
        String normalizedValue = spec.kind() == OptionKind.BOOLEAN
                && ("true".equalsIgnoreCase(value.trim()) || "false".equalsIgnoreCase(value.trim()))
                ? value.trim().toLowerCase(java.util.Locale.ROOT)
                : value;
        values.put(spec.flag(), normalizedValue);
    }

    /** Returns an unmodifiable snapshot of all flag values keyed by normalized flag name. */
    public Map<String, String> values() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    /** Returns {@code true} if {@code flag} currently differs from its default value. */
    public boolean isModified(String flag) {
        OptionSpec spec = requireSpec(flag);
        return !Objects.equals(values.get(spec.flag()), spec.defaultValue());
    }

    /** Returns {@code true} if every option equals its scheme default. */
    public boolean isDefault() {
        for (OptionSpec spec : scheme.options()) {
            if (!Objects.equals(values.get(spec.flag()), spec.defaultValue())) {
                return false;
            }
        }
        return true;
    }

    /** Validates all option values, including nested scheme instantiation. */
    public Optional<String> validate() {
        return OptionCodec.validate(this);
    }

    /** Validates a single option's current value. */
    public Optional<String> validateOption(String flag) {
        OptionSpec spec = requireSpec(flag);
        return OptionCodec.validateOption(spec, values.get(spec.flag()));
    }

    /** Serializes the current model values into a Weka CLI option string. */
    public String toOptionString() {
        return OptionCodec.toOptionString(this);
    }

    /**
     * Parses and applies a CLI option string onto this model.
     *
     * @return {@link Optional#empty()} if valid and applied, or an error message if rejected
     */
    public Optional<String> applyOptionString(String cli) {
        return OptionCodec.applyOptionString(this, cli);
    }

    /**
     * Parses and applies a CLI option string onto this model, returning any error, non-fatal
     * Weka option warnings, and the effective CLI string.
     */
    public OptionApplyResult applyOptionStringDetailed(String cli) {
        return OptionCodec.applyOptionStringDetailed(this, cli);
    }

    /** Returns the warnings captured by the most recent option application or refresh. */
    public List<OptionWarning> lastWarnings() {
        return lastWarnings;
    }

    /** Recomputes and stores warnings for the current model option values. */
    public List<OptionWarning> refreshWarnings() {
        this.lastWarnings = OptionCodec.detectModelWarnings(this);
        return lastWarnings;
    }

    /** Resets every option back to its scheme default value. */
    public void resetToDefaults() {
        for (OptionSpec spec : scheme.options()) {
            values.put(spec.flag(), spec.defaultValue());
        }
        lastWarnings = List.of();
    }

    void replaceValues(Map<String, String> updatedValues) {
        for (OptionSpec spec : scheme.options()) {
            String next = updatedValues.getOrDefault(spec.flag(), spec.defaultValue());
            values.put(spec.flag(), next);
        }
    }

    void replaceWarnings(List<OptionWarning> warnings) {
        this.lastWarnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    private OptionSpec requireSpec(String rawFlag) {
        String normalized = OptionSpec.normalizeFlag(rawFlag);
        OptionSpec spec = specsByFlag.get(normalized);
        if (spec == null) {
            throw new IllegalArgumentException(
                    "Unknown option '-" + normalized + "' for " + scheme.simpleName());
        }
        return spec;
    }
}
