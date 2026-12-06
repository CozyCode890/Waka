package waka.core.engine;

import java.nio.file.Path;
import java.util.List;

/**
 * Evaluation configuration for a model training or attribute-selection run.
 *
 * @param mode evaluation mode identifier (for example {@code "CROSS_VALIDATION"},
 *     {@code "PERCENTAGE_SPLIT"}, {@code "TRAINING_SET"}, or {@code "SUPPLIED_TEST_SET"})
 * @param folds number of cross-validation folds
 * @param splitPercent training split percentage when using percentage split
 * @param seed random seed used for cross-validation or percentage split shuffling
 * @param suppliedTestSet optional external test dataset path
 * @param ignoredAttributeIndices optional 0-based attribute indices excluded before running
 */
public record EvalConfig(
        String mode,
        int folds,
        double splitPercent,
        int seed,
        Path suppliedTestSet,
        List<Integer> ignoredAttributeIndices) {

    public EvalConfig {
        mode = mode == null ? "" : mode.trim();
        ignoredAttributeIndices = ignoredAttributeIndices == null
                ? List.of()
                : List.copyOf(ignoredAttributeIndices);
    }
}
