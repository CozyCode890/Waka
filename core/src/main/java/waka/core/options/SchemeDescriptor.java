package waka.core.options;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure Java descriptor for a configurable Weka algorithm or filter.
 *
 * @param className fully-qualified Java class name (for example {@code "weka.classifiers.trees.J48"})
 * @param displayName short display title (for example {@code "J48"})
 * @param category high-level category such as {@code "Classifier"} or {@code "Filter"}
 * @param summary brief human-readable summary of the scheme
 * @param options ordered list of parsed {@link OptionSpec} entries
 */
public record SchemeDescriptor(
        String className,
        String displayName,
        String category,
        String summary,
        List<OptionSpec> options) {

    public SchemeDescriptor {
        Objects.requireNonNull(className, "className");
        className = className.trim();
        if (className.isEmpty()) {
            throw new IllegalArgumentException("Scheme className must not be blank");
        }
        displayName = (displayName == null || displayName.isBlank())
                ? simpleClassName(className)
                : displayName.trim();
        category = category == null ? "" : category.trim();
        summary = summary == null ? "" : summary.trim();
        options = options == null ? List.of() : List.copyOf(options);
    }

    /** Looks up an option by flag name, with or without a leading {@code '-'}. */
    public Optional<OptionSpec> findOption(String flag) {
        Objects.requireNonNull(flag, "flag");
        String normalized = OptionSpec.normalizeFlag(flag);
        for (OptionSpec spec : options) {
            if (spec.flag().equals(normalized)) {
                return Optional.of(spec);
            }
        }
        return Optional.empty();
    }

    /** Returns only options marked as primary/basic. */
    public List<OptionSpec> basicOptions() {
        return options.stream().filter(OptionSpec::isBasic).toList();
    }

    /** Returns only options marked as advanced. */
    public List<OptionSpec> advancedOptions() {
        return options.stream().filter(OptionSpec::advanced).toList();
    }

    /** Returns the simple class name without its package prefix. */
    public String simpleName() {
        return simpleClassName(className);
    }

    private static String simpleClassName(String fqcn) {
        int lastDot = fqcn.lastIndexOf('.');
        return lastDot >= 0 && lastDot + 1 < fqcn.length()
                ? fqcn.substring(lastDot + 1)
                : fqcn;
    }
}
