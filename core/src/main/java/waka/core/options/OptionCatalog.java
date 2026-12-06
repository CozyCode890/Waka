package waka.core.options;

import java.util.ArrayList;
import java.util.EnumMap;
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

    private static final Map<SchemeCategory, List<String>> SCHEMES_BY_CATEGORY = buildCategoryMap();

    private static final Map<String, SchemeDescriptor> CACHE = new ConcurrentHashMap<>();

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

    /** Returns descriptors for all built-in schemes belonging to {@code category} in catalog order. */
    public static List<SchemeDescriptor> schemesFor(SchemeCategory category) {
        Objects.requireNonNull(category, "category");
        List<String> classNames = SCHEMES_BY_CATEGORY.get(category);
        List<SchemeDescriptor> schemes = new ArrayList<>(classNames.size());
        for (String className : classNames) {
            schemes.add(describe(className));
        }
        return List.copyOf(schemes);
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
