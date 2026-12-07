package waka.core.options;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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

    private static final Map<SchemeCategory, List<String>> SCHEMES_BY_CATEGORY = buildCategoryMap();

    private static final Map<String, SchemeDescriptor> CACHE = new ConcurrentHashMap<>();
    private static final Object PACKAGE_LOCK = new Object();
    private static volatile Map<SchemeCategory, List<String>> packageSchemesByCategory = Map.of();

    private OptionCatalog() {
    }

    private static Map<SchemeCategory, List<String>> buildCategoryMap() {
        EnumMap<SchemeCategory, List<String>> map = new EnumMap<>(SchemeCategory.class);
        map.put(SchemeCategory.FILTER, List.of(
                "weka.filters.unsupervised.attribute.RemoveUseless",
                "weka.filters.unsupervised.attribute.Remove",
                "weka.filters.unsupervised.attribute.Standardize",
                "weka.filters.unsupervised.attribute.Normalize",
                "weka.filters.unsupervised.attribute.ReplaceMissingValues",
                "weka.filters.unsupervised.attribute.Discretize"));
        map.put(SchemeCategory.CLASSIFIER, List.of(
                "weka.classifiers.trees.J48",
                "weka.classifiers.trees.RandomForest",
                "weka.classifiers.functions.SMO",
                "weka.classifiers.bayes.NaiveBayes",
                "weka.classifiers.lazy.IBk",
                "weka.classifiers.functions.Logistic",
                "weka.classifiers.rules.ZeroR"));
        map.put(SchemeCategory.CLUSTERER, List.of(
                "weka.clusterers.SimpleKMeans",
                "weka.clusterers.EM",
                "weka.clusterers.HierarchicalClusterer",
                "weka.clusterers.Canopy"));
        map.put(SchemeCategory.ASSOCIATOR, List.of(
                "weka.associations.Apriori",
                "weka.associations.FPGrowth"));
        map.put(SchemeCategory.ATTRIBUTE_EVALUATOR, List.of(
                "weka.attributeSelection.CfsSubsetEval",
                "weka.attributeSelection.InfoGainAttributeEval",
                "weka.attributeSelection.CorrelationAttributeEval"));
        map.put(SchemeCategory.ATTRIBUTE_SEARCH, List.of(
                "weka.attributeSelection.BestFirst",
                "weka.attributeSelection.GreedyStepwise",
                "weka.attributeSelection.Ranker"));
        return Map.copyOf(map);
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
     * Returns descriptors for all built-in schemes followed by any package-provided schemes for
     * {@code category}, deduplicated by fully-qualified class name.
     */
    public static List<SchemeDescriptor> schemesFor(SchemeCategory category) {
        Objects.requireNonNull(category, "category");
        List<String> builtins = SCHEMES_BY_CATEGORY.getOrDefault(category, List.of());
        List<String> pkgClasses = packageSchemesByCategory.getOrDefault(category, List.of());
        if (pkgClasses.isEmpty()) {
            List<SchemeDescriptor> schemes = new ArrayList<>(builtins.size());
            for (String className : builtins) {
                schemes.add(describe(className));
            }
            return List.copyOf(schemes);
        }

        Set<String> seen = new LinkedHashSet<>(builtins.size() + pkgClasses.size());
        List<SchemeDescriptor> schemes = new ArrayList<>(builtins.size() + pkgClasses.size());
        for (String className : builtins) {
            if (seen.add(className)) {
                schemes.add(describe(className));
            }
        }
        for (String className : pkgClasses) {
            if (seen.add(className)) {
                try {
                    schemes.add(describe(className));
                } catch (RuntimeException ignored) {
                    // Ignore package classes whose introspection fails after dynamic load.
                }
            }
        }
        return List.copyOf(schemes);
    }

    /**
     * Returns descriptors for {@link #builtinSchemes()} followed by all currently loaded
     * package-provided schemes across categories, deduplicated by fully-qualified class name.
     */
    public static List<SchemeDescriptor> allSchemes() {
        Map<SchemeCategory, List<String>> snapshot = packageSchemesByCategory;
        Set<String> seen = new LinkedHashSet<>(BUILTIN_CLASS_NAMES.size() + 16);
        List<SchemeDescriptor> schemes = new ArrayList<>(BUILTIN_CLASS_NAMES.size() + 16);
        for (String className : BUILTIN_CLASS_NAMES) {
            if (seen.add(className)) {
                schemes.add(describe(className));
            }
        }
        for (SchemeCategory category : SchemeCategory.values()) {
            for (String className : snapshot.getOrDefault(category, List.of())) {
                if (seen.add(className)) {
                    try {
                        schemes.add(describe(className));
                    } catch (RuntimeException ignored) {
                        // Ignore package classes whose introspection fails after dynamic load.
                    }
                }
            }
        }
        return List.copyOf(schemes);
    }

    /**
     * Replaces the dynamically registered package scheme class names and invalidates affected
     * descriptor cache entries.
     */
    public static void updatePackageSchemes(Map<SchemeCategory, List<String>> packageSchemes) {
        synchronized (PACKAGE_LOCK) {
            Set<String> toInvalidate = new LinkedHashSet<>();
            collectClassNames(packageSchemesByCategory, toInvalidate);

            EnumMap<SchemeCategory, List<String>> normalized = new EnumMap<>(SchemeCategory.class);
            if (packageSchemes != null) {
                for (SchemeCategory category : SchemeCategory.values()) {
                    List<String> rawList = packageSchemes.get(category);
                    if (rawList == null || rawList.isEmpty()) {
                        continue;
                    }
                    Set<String> deduped = new LinkedHashSet<>();
                    for (String className : rawList) {
                        if (className != null && !className.isBlank()) {
                            String trimmed = className.trim();
                            deduped.add(trimmed);
                            toInvalidate.add(trimmed);
                        }
                    }
                    if (!deduped.isEmpty()) {
                        normalized.put(category, List.copyOf(deduped));
                    }
                }
            }

            invalidateCache(toInvalidate);
            packageSchemesByCategory = normalized.isEmpty() ? Map.of() : Map.copyOf(normalized);
        }
    }

    /** Clears all dynamically registered package schemes and invalidates their cached descriptors. */
    public static void clearPackageSchemes() {
        synchronized (PACKAGE_LOCK) {
            Set<String> toInvalidate = new LinkedHashSet<>();
            collectClassNames(packageSchemesByCategory, toInvalidate);
            invalidateCache(toInvalidate);
            packageSchemesByCategory = Map.of();
        }
    }

    /** Evicts cached {@link SchemeDescriptor} entries for {@code classNames}. */
    public static void invalidateCache(Collection<String> classNames) {
        if (classNames == null || classNames.isEmpty()) {
            return;
        }
        for (String className : classNames) {
            if (className != null && !className.isBlank()) {
                CACHE.remove(className.trim());
            }
        }
    }

    private static void collectClassNames(
            Map<SchemeCategory, List<String>> source, Set<String> target) {
        if (source == null || source.isEmpty()) {
            return;
        }
        for (List<String> names : source.values()) {
            if (names != null) {
                target.addAll(names);
            }
        }
    }

    /** Returns the default built-in scheme descriptor for {@code category}. */
    public static SchemeDescriptor defaultSchemeFor(SchemeCategory category) {
        Objects.requireNonNull(category, "category");
        List<String> classNames = SCHEMES_BY_CATEGORY.get(category);
        return describe(classNames.getFirst());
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
