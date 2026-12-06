package waka.core.options;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Hand-curated metadata overrides for the core Weka schemes used across S02 and S03.
 *
 * <p>Weka's {@code listOptions()} mixes modern {@code @OptionMetadata} annotations with older
 * flag-and-synopsis classes whose properties are unannotated or inconsistently grouped. This table
 * enriches existing flags with clear labels, basic/advanced grouping, explicit display order, and
 * nested supertype hints without ever inventing flags that Weka itself did not report.
 */
final class SchemeOverrides {

    private static final String KERNEL_BASE = "weka.classifiers.functions.supportVector.Kernel";
    private static final String CLASSIFIER_BASE = "weka.classifiers.Classifier";

    record OptionOverride(
            String beanPropertyName,
            String displayName,
            String description,
            OptionKind kind,
            List<OptionChoice> choices,
            Boolean advanced,
            Integer order,
            String nestedBaseClassName) {
    }

    record SchemeOverride(
            String displayName,
            String category,
            String summary,
            Map<String, OptionOverride> optionsByFlag) {
    }

    private static final Map<String, OptionOverride> COMMON_OPTIONS = Map.of(
            "output-debug-info", opt("debug", "Output debug info", null,
                    OptionKind.BOOLEAN, List.of(), true, 1000, ""),
            "do-not-check-capabilities", opt("doNotCheckCapabilities", "Skip capability checks", null,
                    OptionKind.BOOLEAN, List.of(), true, 1001, ""),
            "num-decimal-places", opt("numDecimalPlaces", "Decimal places", null,
                    OptionKind.INT, List.of(), true, 1002, ""),
            "batch-size", opt("batchSize", "Batch size", null,
                    OptionKind.STRING, List.of(), true, 1003, ""),
            "unset-class-temporarily", opt("ignoreClass", "Unset class temporarily", null,
                    OptionKind.BOOLEAN, List.of(), true, 1004, "")
    );

    private static final Map<String, SchemeOverride> SCHEMES = Map.of(
            "weka.classifiers.trees.J48", scheme(
                    "J48",
                    "Classifier",
                    "C4.5 pruned or unpruned decision tree classifier.",
                    Map.ofEntries(
                            Map.entry("C", opt("confidenceFactor", "Confidence factor",
                                    "Pruning confidence threshold (smaller values incur more pruning).",
                                    OptionKind.DOUBLE, List.of(), false, 1, "")),
                            Map.entry("M", opt("minNumObj", "Minimum instances per leaf",
                                    "Minimum number of instances required at each leaf.",
                                    OptionKind.INT, List.of(), false, 2, "")),
                            Map.entry("U", opt("unpruned", "Unpruned tree",
                                    "Grow an unpruned tree instead of applying C4.5 pruning.",
                                    OptionKind.BOOLEAN, List.of(), false, 3, "")),
                            Map.entry("R", opt("reducedErrorPruning", "Reduced-error pruning",
                                    "Use reduced-error pruning instead of confidence-based pruning.",
                                    OptionKind.BOOLEAN, List.of(), false, 4, "")),
                            Map.entry("B", opt("binarySplits", "Binary splits only",
                                    "Use binary splits for nominal attributes when building trees.",
                                    OptionKind.BOOLEAN, List.of(), false, 5, "")),
                            Map.entry("N", opt("numFolds", "Pruning folds",
                                    "Number of folds used for reduced-error pruning (one fold for pruning).",
                                    OptionKind.INT, List.of(), true, 6, "")),
                            Map.entry("S", opt("subtreeRaising", "Disable subtree raising",
                                    "Do not perform subtree raising during pruning.",
                                    OptionKind.BOOLEAN, List.of(), true, 7, "")),
                            Map.entry("L", opt("saveInstanceData", "Disable tree cleanup",
                                    "Do not clean up after the tree has been built.",
                                    OptionKind.BOOLEAN, List.of(), true, 8, "")),
                            Map.entry("A", opt("useLaplace", "Laplace smoothing",
                                    "Smooth predicted leaf probabilities with Laplace correction.",
                                    OptionKind.BOOLEAN, List.of(), true, 9, "")),
                            Map.entry("J", opt("useMDLcorrection", "Disable MDL correction",
                                    "Do not apply MDL correction for information gain on numeric attributes.",
                                    OptionKind.BOOLEAN, List.of(), true, 10, "")),
                            Map.entry("O", opt("collapseTree", "Disable tree collapsing",
                                    "Do not collapse parts that do not reduce training error.",
                                    OptionKind.BOOLEAN, List.of(), true, 11, "")),
                            Map.entry("Q", opt("seed", "Random seed",
                                    "Seed used for shuffling data in reduced-error pruning.",
                                    OptionKind.INT, List.of(), true, 12, "")),
                            Map.entry("doNotMakeSplitPointActualValue",
                                    opt("doNotMakeSplitPointActualValue", "Keep abstract split points",
                                            "Do not adjust numeric split points to actual observed values.",
                                            OptionKind.BOOLEAN, List.of(), true, 13, ""))
                    )),
            "weka.classifiers.trees.RandomForest", scheme(
                    "RandomForest",
                    "Classifier",
                    "Ensemble of random decision trees trained with bagging.",
                    Map.ofEntries(
                            Map.entry("I", opt("numIterations", "Iterations (trees)",
                                    "Number of trees in the random forest.",
                                    OptionKind.INT, List.of(), false, 1, "")),
                            Map.entry("K", opt("numFeatures", "Attributes per split",
                                    "Number of randomly chosen attributes per split (0 picks log2(M)+1).",
                                    OptionKind.INT, List.of(), false, 2, "")),
                            Map.entry("depth", opt("maxDepth", "Maximum depth",
                                    "Maximum depth of each tree (0 means unlimited).",
                                    OptionKind.INT, List.of(), false, 3, "")),
                            Map.entry("S", opt("seed", "Random seed",
                                    "Seed for random number generation.",
                                    OptionKind.INT, List.of(), false, 4, "")),
                            Map.entry("P", opt("bagSizePercent", "Bag size (%)",
                                    "Size of each bag as a percentage of the training set size.",
                                    OptionKind.INT, List.of(), false, 5, "")),
                            Map.entry("num-slots", opt("numExecutionSlots", "Execution slots",
                                    "Number of parallel threads (0 uses one per CPU core).",
                                    OptionKind.INT, List.of(), true, 6, "")),
                            Map.entry("O", opt("calcOutOfBag", "Compute out-of-bag error",
                                    "Estimate generalization error using out-of-bag samples.",
                                    OptionKind.BOOLEAN, List.of(), true, 7, "")),
                            Map.entry("B", opt("breakTiesRandomly", "Break ties randomly",
                                    "Break ties randomly when several attributes look equally good.",
                                    OptionKind.BOOLEAN, List.of(), true, 8, "")),
                            Map.entry("M", opt("minNum", "Minimum instances per leaf",
                                    "Minimum total weight of instances in a leaf.",
                                    OptionKind.DOUBLE, List.of(), true, 9, "")),
                            Map.entry("V", opt("minVarianceProp", "Minimum variance proportion",
                                    "Minimum proportion of class variance required for splitting numeric classes.",
                                    OptionKind.DOUBLE, List.of(), true, 10, "")),
                            Map.entry("N", opt("numFolds", "Backfitting folds",
                                    "Number of folds for backfitting (0 disables backfitting).",
                                    OptionKind.INT, List.of(), true, 11, "")),
                            Map.entry("U", opt("allowUnclassifiedInstances", "Allow unclassified instances",
                                    "Allow unclassified instances during tree evaluation.",
                                    OptionKind.BOOLEAN, List.of(), true, 12, "")),
                            Map.entry("print", opt("printClassifiers", "Print individual trees",
                                    "Include every base tree in the text model output.",
                                    OptionKind.BOOLEAN, List.of(), true, 13, "")),
                            Map.entry("attribute-importance", opt("computeAttributeImportance", "Attribute importance",
                                    "Compute mean-decrease-impurity attribute importance scores.",
                                    OptionKind.BOOLEAN, List.of(), true, 14, "")),
                            Map.entry("store-out-of-bag-predictions", opt("storeOutOfBagPredictions", "Store OOB predictions",
                                    "Retain out-of-bag predictions for evaluation.",
                                    OptionKind.BOOLEAN, List.of(), true, 15, "")),
                            Map.entry("output-out-of-bag-complexity-statistics",
                                    opt("outputOutOfBagComplexityStatistics", "Output OOB complexity stats",
                                            "Include complexity-based statistics in out-of-bag output.",
                                            OptionKind.BOOLEAN, List.of(), true, 16, "")),
                            Map.entry("represent-copies-using-weights",
                                    opt("representCopiesUsingWeights", "Represent copies with weights",
                                            "Represent bootstrap duplicates using instance weights.",
                                            OptionKind.BOOLEAN, List.of(), true, 17, ""))
                    )),
            "weka.classifiers.functions.SMO", scheme(
                    "SMO",
                    "Classifier",
                    "Sequential Minimal Optimization support vector machine classifier.",
                    Map.ofEntries(
                            Map.entry("C", opt("c", "Complexity parameter (C)",
                                    "Regularization penalty controlling margin hardness.",
                                    OptionKind.DOUBLE, List.of(), false, 1, "")),
                            Map.entry("K", opt("kernel", "Kernel",
                                    "Kernel implementation and options (for example PolyKernel or RBFKernel).",
                                    OptionKind.NESTED_SCHEME, List.of(), false, 2, KERNEL_BASE)),
                            Map.entry("N", opt("filterType", "Filter type",
                                    "Normalization or standardization applied to training attributes.",
                                    OptionKind.CHOICE,
                                    List.of(
                                            new OptionChoice("0", "Normalize training data"),
                                            new OptionChoice("1", "Standardize training data"),
                                            new OptionChoice("2", "No normalization/standardization")),
                                    false, 3, "")),
                            Map.entry("M", opt("buildCalibrationModels", "Build calibration models",
                                    "Fit logistic calibration models to SVM outputs for probability estimates.",
                                    OptionKind.BOOLEAN, List.of(), false, 4, "")),
                            Map.entry("calibrator", opt("calibrator", "Calibrator",
                                    "Probability calibration classifier class and options.",
                                    OptionKind.NESTED_SCHEME, List.of(), false, 5, CLASSIFIER_BASE)),
                            Map.entry("L", opt("toleranceParameter", "Tolerance parameter",
                                    "KKT convergence tolerance.",
                                    OptionKind.DOUBLE, List.of(), true, 6, "")),
                            Map.entry("P", opt("epsilon", "Round-off epsilon",
                                    "Floating-point round-off error epsilon.",
                                    OptionKind.DOUBLE, List.of(), true, 7, "")),
                            Map.entry("V", opt("numFolds", "Calibration folds",
                                    "Number of cross-validation folds for calibration (-1 uses training data).",
                                    OptionKind.INT, List.of(), true, 8, "")),
                            Map.entry("W", opt("randomSeed", "Random seed",
                                    "Seed used when shuffling calibration folds.",
                                    OptionKind.INT, List.of(), true, 9, "")),
                            Map.entry("no-checks", opt("checksTurnedOff", "Disable sanity checks",
                                    "Turn off time-consuming sanity checks during training.",
                                    OptionKind.BOOLEAN, List.of(), true, 10, ""))
                    )),
            "weka.filters.unsupervised.attribute.RemoveUseless", scheme(
                    "RemoveUseless",
                    "Filter",
                    "Removes constant attributes or nominal attributes exceeding maximum variance.",
                    Map.of(
                            "M", opt("maximumVariancePercentageAllowed", "Maximum variance (%)",
                                    "Maximum percentage of distinct nominal values allowed before removal.",
                                    OptionKind.DOUBLE, List.of(), false, 1, "")
                    ))
    );

    private SchemeOverrides() {
    }

    static Optional<SchemeOverride> findScheme(String className) {
        return Optional.ofNullable(SCHEMES.get(className));
    }

    static Optional<OptionOverride> findOption(String className, String flag) {
        SchemeOverride scheme = SCHEMES.get(className);
        if (scheme != null) {
            OptionOverride specific = scheme.optionsByFlag().get(flag);
            if (specific != null) {
                return Optional.of(specific);
            }
        }
        return Optional.ofNullable(COMMON_OPTIONS.get(flag));
    }

    private static SchemeOverride scheme(
            String displayName,
            String category,
            String summary,
            Map<String, OptionOverride> optionsByFlag) {
        return new SchemeOverride(displayName, category, summary, optionsByFlag);
    }

    private static OptionOverride opt(
            String beanPropertyName,
            String displayName,
            String description,
            OptionKind kind,
            List<OptionChoice> choices,
            Boolean advanced,
            Integer order,
            String nestedBaseClassName) {
        return new OptionOverride(
                beanPropertyName,
                displayName,
                description,
                kind,
                choices,
                advanced,
                order,
                nestedBaseClassName);
    }
}
