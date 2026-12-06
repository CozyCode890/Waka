package waka.core.engine;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import weka.attributeSelection.ASEvaluation;
import weka.attributeSelection.ASSearch;
import weka.attributeSelection.AttributeEvaluator;
import weka.attributeSelection.AttributeSelection;
import weka.attributeSelection.RankedOutputSearch;
import weka.core.Instances;
import weka.core.OptionHandler;
import weka.core.Utils;
import weka.core.WekaPackageClassLoaderManager;
import weka.filters.Filter;
import weka.filters.unsupervised.attribute.Remove;

import waka.core.data.DatasetFingerprint;
import waka.core.options.OptionCatalog;

/**
 * Executes Weka attribute selection using an {@link ASEvaluation} and {@link ASSearch} pair
 * against an {@link Instances} snapshot.
 *
 * <p>Supports full training set selection ({@code "FULL"}) and cross-validation ({@code "CV"}),
 * translates incompatible evaluator/search pairings into clean {@link RunStatus#FAILED} results,
 * and records selected 0-based non-class attribute indices alongside verbatim Weka output.
 */
public final class AttributeSelectionRunner {

    private static final String DEFAULT_EVALUATOR = "weka.attributeSelection.CfsSubsetEval";
    private static final String DEFAULT_SEARCH = "weka.attributeSelection.BestFirst";

    private AttributeSelectionRunner() {
    }

    /**
     * Runs the attribute evaluator and search configured in {@code request} on {@code data} and
     * returns an immutable {@link RunResult}.
     *
     * @throws NullPointerException if {@code data} or {@code request} is null
     * @throws Exception if schemes cannot be loaded/configured or execution is interrupted
     */
    public static RunResult run(
            Instances data, RunRequest request, Consumer<RunProgress> onProgress) throws Exception {
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(request, "request");

        Instant startedAt = Instant.now();
        long startNanos = System.nanoTime();
        String runId = request.runId();

        String evaluatorClass = (request.schemeClassName() == null || request.schemeClassName().isBlank())
                ? DEFAULT_EVALUATOR
                : request.schemeClassName().trim();
        String searchClass = (request.secondarySchemeClassName() == null
                || request.secondarySchemeClassName().isBlank())
                ? DEFAULT_SEARCH
                : request.secondarySchemeClassName().trim();

        emitProgress(onProgress, runId, "PREPARING", 0.10, "Preparing dataset and attribute selection");
        checkNotInterrupted();

        Instances workingData = new Instances(data);
        if (request.classIndex() >= 0) {
            Objects.checkIndex(request.classIndex(), workingData.numAttributes());
            workingData.setClassIndex(request.classIndex());
        } else if (request.classIndex() == -1) {
            workingData.setClassIndex(-1);
        }

        EvalConfig evalConfig = request.evalConfig();
        List<Integer> ignoredIndices = normalizeIgnoredIndices(
                evalConfig.ignoredAttributeIndices(),
                workingData.numAttributes(),
                workingData.classIndex());
        if (ignoredIndices.size() >= workingData.numAttributes()) {
            throw new IllegalArgumentException("Cannot ignore all attributes in dataset");
        }

        int[] originalIndices = buildOriginalIndexMap(workingData.numAttributes(), ignoredIndices);
        if (!ignoredIndices.isEmpty()) {
            workingData = removeAttributes(workingData, ignoredIndices);
        }

        ASEvaluation evaluator = instantiateEvaluator(evaluatorClass, request.optionString());
        ASSearch search = instantiateSearch(searchClass, request.secondaryOptionString());

        String canonicalOptions = (evaluator instanceof OptionHandler handler)
                ? Utils.joinOptions(handler.getOptions())
                : "";
        String secondaryCanonicalOptions = (search instanceof OptionHandler handler)
                ? Utils.joinOptions(handler.getOptions())
                : "";

        String evaluatorDisplayName = resolveDisplayName(evaluatorClass);
        String searchDisplayName = resolveDisplayName(searchClass);
        String datasetName = data.relationName() == null ? "" : data.relationName();
        String datasetFingerprint = DatasetFingerprint.sha256(data);

        boolean xval = isCrossValidationMode(evalConfig.mode());
        int folds = evalConfig.folds() > 0 ? evalConfig.folds() : 10;
        if (xval && (folds < 2 || folds > workingData.numInstances())) {
            throw new IllegalArgumentException(
                    "Cross-validation folds (" + folds
                            + ") must be between 2 and number of instances ("
                            + workingData.numInstances() + ")");
        }

        AttributeSelection attrSelection = new AttributeSelection();
        attrSelection.setEvaluator(evaluator);
        attrSelection.setSearch(search);
        attrSelection.setXval(xval);
        if (xval) {
            attrSelection.setFolds(folds);
            attrSelection.setSeed(evalConfig.seed());
        }

        emitProgress(
                onProgress,
                runId,
                "SELECTING",
                0.35,
                xval
                        ? "Running " + folds + "-fold attribute selection"
                        : "Running attribute selection on full training set");

        try {
            attrSelection.SelectAttributes(workingData);
        } catch (Exception ex) {
            checkNotInterrupted();
            String errorMessage = buildFailureMessage(
                    evaluator, evaluatorDisplayName, search, searchDisplayName, ex);
            return failedResult(
                    runId,
                    datasetName,
                    datasetFingerprint,
                    evaluatorClass,
                    evaluatorDisplayName,
                    canonicalOptions,
                    searchClass,
                    secondaryCanonicalOptions,
                    startedAt,
                    startNanos,
                    errorMessage,
                    onProgress);
        }

        checkNotInterrupted();
        emitProgress(onProgress, runId, "COMPLETED", 1.0, "Attribute selection completed");

        long durationMillis = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
        String verbatimOutput = attrSelection.toResultsString();
        if (verbatimOutput == null) {
            verbatimOutput = "";
        }

        List<Integer> selectedAttributeIndices = xval
                ? List.of()
                : extractSelectedIndices(attrSelection, workingData, originalIndices);

        Map<String, Double> metrics = new LinkedHashMap<>();
        if (!xval) {
            metrics.put("selectedCount", (double) selectedAttributeIndices.size());
        }
        metrics.put("numInstances", (double) workingData.numInstances());
        metrics.put("numAttributes", (double) workingData.numAttributes());

        String evalSummary = xval
                ? folds + "-fold cross-validation"
                : selectedAttributeIndices.size()
                        + (selectedAttributeIndices.size() == 1
                                ? " attribute selected"
                                : " attributes selected");

        return new RunResult(
                runId,
                TaskKind.SELECT_ATTRIBUTES,
                RunStatus.COMPLETED,
                datasetName,
                datasetFingerprint,
                evaluatorClass,
                evaluatorDisplayName,
                canonicalOptions,
                searchClass,
                secondaryCanonicalOptions,
                evalSummary,
                startedAt,
                durationMillis,
                verbatimOutput,
                metrics,
                List.of(),
                "",
                "",
                selectedAttributeIndices);
    }

    private static List<Integer> extractSelectedIndices(
            AttributeSelection attrSelection, Instances workingData, int[] originalIndices) {
        int[] rawSelected;
        try {
            rawSelected = attrSelection.selectedAttributes();
        } catch (Exception ex) {
            return List.of();
        }
        if (rawSelected == null || rawSelected.length == 0) {
            return List.of();
        }
        int workingClassIndex = workingData.classIndex();
        List<Integer> result = new ArrayList<>(rawSelected.length);
        for (int workingIdx : rawSelected) {
            if (workingIdx < 0 || workingIdx >= workingData.numAttributes()) {
                continue;
            }
            if (workingIdx == workingClassIndex) {
                continue;
            }
            int originalIdx = originalIndices[workingIdx];
            if (!result.contains(originalIdx)) {
                result.add(originalIdx);
            }
        }
        return List.copyOf(result);
    }

    private static boolean isCrossValidationMode(String rawMode) {
        if (rawMode == null || rawMode.isBlank()) {
            return false;
        }
        String upper = rawMode.trim().toUpperCase(Locale.ROOT);
        return "CV".equals(upper) || upper.contains("CROSS");
    }

    private static String buildFailureMessage(
            ASEvaluation evaluator,
            String evaluatorDisplayName,
            ASSearch search,
            String searchDisplayName,
            Exception ex) {
        String detail = ex.getMessage() == null ? "" : ex.getMessage().trim();
        boolean isAttrEvaluator = evaluator instanceof AttributeEvaluator;
        boolean isRanker = isRankerSearch(search);

        if (isAttrEvaluator && !isRanker) {
            String base = evaluatorDisplayName
                    + " evaluates individual attributes and requires Ranker search (not "
                    + searchDisplayName + ").";
            return detail.isBlank() ? base : base + " (" + detail + ")";
        }
        if (!isAttrEvaluator && isRanker) {
            String base = evaluatorDisplayName
                    + " evaluates attribute subsets and cannot be paired with "
                    + searchDisplayName + " (use BestFirst or GreedyStepwise).";
            return detail.isBlank() ? base : base + " (" + detail + ")";
        }
        return detail.isBlank() ? ex.getClass().getSimpleName() : detail;
    }

    private static boolean isRankerSearch(ASSearch search) {
        if (search == null) {
            return false;
        }
        String name = search.getClass().getName();
        if ("weka.attributeSelection.Ranker".equals(name)) {
            return true;
        }
        return search instanceof RankedOutputSearch ranked && ranked.getGenerateRanking();
    }

    private static RunResult failedResult(
            String runId,
            String datasetName,
            String datasetFingerprint,
            String schemeClass,
            String displayName,
            String canonicalOptions,
            String secondarySchemeClass,
            String secondaryCanonicalOptions,
            Instant startedAt,
            long startNanos,
            String errorMessage,
            Consumer<RunProgress> onProgress) {
        emitProgress(onProgress, runId, "FAILED", 1.0, errorMessage);
        long durationMillis = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
        return new RunResult(
                runId,
                TaskKind.SELECT_ATTRIBUTES,
                RunStatus.FAILED,
                datasetName,
                datasetFingerprint,
                schemeClass,
                displayName,
                canonicalOptions,
                secondarySchemeClass,
                secondaryCanonicalOptions,
                "",
                startedAt,
                durationMillis,
                "",
                Map.of(),
                List.of(),
                errorMessage,
                "",
                List.of());
    }

    private static ASEvaluation instantiateEvaluator(String className, String optionString)
            throws Exception {
        Class<?> clazz = loadWekaClass(className);
        if (!ASEvaluation.class.isAssignableFrom(clazz)) {
            throw new IllegalArgumentException(
                    className + " is not a weka.attributeSelection.ASEvaluation");
        }
        ASEvaluation evaluator = (ASEvaluation) clazz.getDeclaredConstructor().newInstance();
        applyOptions(evaluator, className, optionString, "Attribute evaluator");
        return evaluator;
    }

    private static ASSearch instantiateSearch(String className, String optionString)
            throws Exception {
        Class<?> clazz = loadWekaClass(className);
        if (!ASSearch.class.isAssignableFrom(clazz)) {
            throw new IllegalArgumentException(
                    className + " is not a weka.attributeSelection.ASSearch");
        }
        ASSearch search = (ASSearch) clazz.getDeclaredConstructor().newInstance();
        applyOptions(search, className, optionString, "Attribute search");
        return search;
    }

    private static Class<?> loadWekaClass(String className) throws ClassNotFoundException {
        try {
            return WekaPackageClassLoaderManager.forName(className);
        } catch (ClassNotFoundException | LinkageError ex) {
            return Class.forName(className);
        }
    }

    private static void applyOptions(
            Object instance, String className, String optionString, String roleLabel)
            throws Exception {
        if (optionString == null || optionString.isBlank()) {
            return;
        }
        if (!(instance instanceof OptionHandler handler)) {
            throw new IllegalArgumentException(
                    roleLabel + " '" + className + "' does not accept CLI options");
        }
        handler.setOptions(Utils.splitOptions(optionString.trim()));
    }

    private static List<Integer> normalizeIgnoredIndices(
            List<Integer> rawIndices, int numAttributes, int classIndex) {
        if (rawIndices == null || rawIndices.isEmpty()) {
            return List.of();
        }
        boolean[] seen = new boolean[numAttributes];
        List<Integer> sorted = new ArrayList<>();
        for (Integer idx : rawIndices) {
            if (idx == null) {
                continue;
            }
            Objects.checkIndex(idx, numAttributes);
            if (classIndex >= 0 && idx == classIndex) {
                throw new IllegalArgumentException("Cannot ignore the active class attribute");
            }
            if (!seen[idx]) {
                seen[idx] = true;
                sorted.add(idx);
            }
        }
        sorted.sort(Integer::compareTo);
        return List.copyOf(sorted);
    }

    private static int[] buildOriginalIndexMap(int numAttributes, List<Integer> ignoredIndices) {
        int remaining = numAttributes - ignoredIndices.size();
        int[] map = new int[remaining];
        int pos = 0;
        for (int i = 0; i < numAttributes; i++) {
            if (!ignoredIndices.contains(i)) {
                map[pos++] = i;
            }
        }
        return map;
    }

    private static Instances removeAttributes(Instances source, List<Integer> zeroBasedIndices)
            throws Exception {
        StringBuilder oneBased = new StringBuilder();
        for (int i = 0; i < zeroBasedIndices.size(); i++) {
            if (i > 0) {
                oneBased.append(',');
            }
            oneBased.append(zeroBasedIndices.get(i) + 1);
        }
        Remove remove = new Remove();
        remove.setAttributeIndices(oneBased.toString());
        remove.setInputFormat(source);
        return Filter.useFilter(source, remove);
    }

    private static String resolveDisplayName(String schemeClass) {
        try {
            return OptionCatalog.describe(schemeClass).displayName();
        } catch (RuntimeException ignored) {
            int dot = schemeClass.lastIndexOf('.');
            return dot >= 0 && dot + 1 < schemeClass.length()
                    ? schemeClass.substring(dot + 1)
                    : schemeClass;
        }
    }

    private static void emitProgress(
            Consumer<RunProgress> onProgress,
            String runId,
            String phase,
            double fraction,
            String message) {
        if (onProgress == null) {
            return;
        }
        try {
            onProgress.accept(new RunProgress(runId, phase, fraction, message));
        } catch (RuntimeException ignored) {
            // Listener exceptions must not abort the Weka computation.
        }
    }

    private static void checkNotInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Run interrupted");
        }
    }
}
