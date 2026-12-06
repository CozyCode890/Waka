package waka.core.options;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Built-in catalog of Weka algorithms and filters exposed to the S02 options editor.
 *
 * <p>Provides curated descriptors for the built-in Explorer schemes and supports inspecting any
 * additional Weka or package-provided {@code OptionHandler} by fully-qualified class name.
 */
public final class OptionCatalog {

    private static final List<String> BUILTIN_CLASS_NAMES = List.of(
            "weka.classifiers.trees.J48",
            "weka.classifiers.trees.RandomForest",
            "weka.classifiers.functions.SMO",
            "weka.filters.unsupervised.attribute.RemoveUseless",
            "weka.filters.unsupervised.attribute.Remove",
            "weka.filters.unsupervised.attribute.Standardize");

    private static final Map<String, SchemeDescriptor> CACHE = new ConcurrentHashMap<>();

    private OptionCatalog() {
    }

    /** Returns descriptors for Waka's built-in classifiers and filters in catalog order. */
    public static List<SchemeDescriptor> builtinSchemes() {
        List<SchemeDescriptor> schemes = new ArrayList<>(BUILTIN_CLASS_NAMES.size());
        for (String className : BUILTIN_CLASS_NAMES) {
            schemes.add(describe(className));
        }
        return List.copyOf(schemes);
    }

    /**
     * Parses and returns the {@link SchemeDescriptor} for {@code className}.
     *
     * @throws NullPointerException if {@code className} is null
     * @throws IllegalArgumentException if {@code className} is blank or cannot be instantiated
     */
    public static SchemeDescriptor describe(String className) {
        Objects.requireNonNull(className, "className");
        String trimmed = className.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Scheme class name must not be blank");
        }
        return CACHE.computeIfAbsent(trimmed, OptionParser::parse);
    }
}
