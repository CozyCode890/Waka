package waka.core.engine;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.function.Consumer;

import weka.classifiers.AbstractClassifier;
import weka.classifiers.Classifier;
import weka.classifiers.Evaluation;
import weka.core.Drawable;
import weka.core.Instances;
import weka.core.OptionHandler;
import weka.core.Utils;
import weka.core.WekaPackageClassLoaderManager;
import weka.filters.Filter;
import weka.filters.unsupervised.attribute.Remove;

import waka.core.data.DatasetFingerprint;
import waka.core.data.DatasetLoader;
import waka.core.options.OptionCatalog;

/**
 * Executes Weka classification training and evaluation against a {@link Instances} snapshot.
 *
 * <p>Shared identically by both the in-process and subprocess backends of {@link DefaultWekaEngine}
 * so metrics, canonical options, DOT tree graphs, and verbatim output never diverge.
 */
public final class ClassifyRunner {

    private static final int MAX_PRINTED_ATTRIBUTES = 40;

    private ClassifyRunner() {
    }

    /**
     * Runs the classifier configured in {@code request} on {@code data} and returns an immutable
     * {@link RunResult}.
     *
     * @throws NullPointerException if {@code data} or {@code request} is null
     * @throws Exception if the scheme cannot be loaded/configured or Weka evaluation fails
     */
    public static RunResult run(
            Instances data, RunRequest request, Consumer<RunProgress> onProgress) throws Exception {
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(request, "request");

        Instant startedAt = Instant.now();
        long startNanos = System.nanoTime();
        String runId = request.runId();

        String schemeClass = request.schemeClassName();
        if (schemeClass == null || schemeClass.isBlank()) {
            throw new IllegalArgumentException("Classifier schemeClassName must not be blank");
        }

        emitProgress(onProgress, runId, "PREPARING", 0.10, "Preparing dataset and classifier");
        checkNotInterrupted();

        Instances workingData = new Instances(data);
        if (request.classIndex() >= 0) {
            Objects.checkIndex(request.classIndex(), workingData.numAttributes());
            workingData.setClassIndex(request.classIndex());
        }
        if (workingData.classIndex() < 0) {
            throw new IllegalArgumentException(
                    "Class attribute must be selected before running a classifier");
        }

        EvalConfig evalConfig = request.evalConfig();
        List<Integer> ignoredIndices = normalizeIgnoredIndices(
                evalConfig.ignoredAttributeIndices(),
                workingData.numAttributes(),
                workingData.classIndex());
        if (!ignoredIndices.isEmpty()) {
            workingData = removeAttributes(workingData, ignoredIndices);
        }

        Classifier template = instantiateClassifier(schemeClass, request.optionString());
        String canonicalOptions = (template instanceof OptionHandler handler)
                ? Utils.joinOptions(handler.getOptions())
                : "";
        String displayName = resolveDisplayName(schemeClass);

        EvaluationOutcome outcome = evaluate(
                template, workingData, evalConfig, ignoredIndices, runId, onProgress);

        checkNotInterrupted();
        emitProgress(onProgress, runId, "COMPLETED", 1.0, "Classification completed");

        long durationMillis = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
        String datasetName = data.relationName() == null ? "" : data.relationName();
        String datasetFingerprint = DatasetFingerprint.sha256(data);

        Map<String, Double> metrics = extractMetrics(outcome.evaluation(), workingData);
        String evalSummary = buildEvalSummary(outcome.evaluation(), workingData);
        String verbatimOutput = buildVerbatimOutput(
                schemeClass,
                canonicalOptions,
                workingData,
                outcome.modeLabel(),
                outcome.modelHeader(),
                outcome.modelForOutput(),
                outcome);
        String treeDotGraph = extractTreeDotGraph(outcome.modelForOutput());

        return new RunResult(
                runId,
                TaskKind.CLASSIFY,
                RunStatus.COMPLETED,
                datasetName,
                datasetFingerprint,
                schemeClass,
                displayName,
                canonicalOptions,
                "",
                "",
                evalSummary,
                startedAt,
                durationMillis,
                verbatimOutput,
                metrics,
                List.of(),
                "",
                treeDotGraph,
                List.of());
    }

    /**
     * What one evaluation mode produced. {@code evalHeader} is the section title Explorer prints
     * before the summary; {@code testSeconds} is negative for cross-validation, where Explorer
     * prints no test time.
     */
    private record EvaluationOutcome(
            Evaluation evaluation,
            Classifier modelForOutput,
            String modeLabel,
            String modelHeader,
            String evalHeader,
            double buildSeconds,
            double testSeconds,
            String testTarget) {
    }

    private static double secondsSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000_000.0;
    }

    private static EvaluationOutcome evaluate(
            Classifier template,
            Instances workingData,
            EvalConfig evalConfig,
            List<Integer> ignoredIndices,
            String runId,
            Consumer<RunProgress> onProgress) throws Exception {
        String rawMode = evalConfig.mode() == null ? "" : evalConfig.mode().trim();
        String upper = rawMode.toUpperCase(Locale.ROOT);

        if (upper.contains("SUPPLIED") || upper.contains("TEST_SET")) {
            if (evalConfig.suppliedTestSet() == null) {
                throw new IllegalArgumentException(
                        "Supplied test set mode requires a test dataset path");
            }
            Instances testData = DatasetLoader.load(evalConfig.suppliedTestSet());
            if (workingData.classIndex() >= 0 && testData.classIndex() < 0
                    && workingData.classIndex() < testData.numAttributes()) {
                testData.setClassIndex(workingData.classIndex());
            }
            if (!ignoredIndices.isEmpty()) {
                testData = removeAttributes(testData, ignoredIndices);
            }
            if (!workingData.equalHeaders(testData)) {
                throw new IllegalArgumentException(
                        "Training and supplied test set headers do not match: "
                                + workingData.equalHeadersMsg(testData));
            }

            emitProgress(onProgress, runId, "BUILDING_MODEL", 0.30,
                    "Building classifier on full training set");
            Classifier fullModel = AbstractClassifier.makeCopy(template);
            long buildStart = System.nanoTime();
            fullModel.buildClassifier(workingData);
            double buildSeconds = secondsSince(buildStart);

            checkNotInterrupted();
            emitProgress(onProgress, runId, "EVALUATING", 0.70, "Evaluating on supplied test set");
            long testStart = System.nanoTime();
            Evaluation eval = new Evaluation(workingData);
            eval.evaluateModel(fullModel, testData);
            double testSeconds = secondsSince(testStart);

            String fileLabel = evalConfig.suppliedTestSet().getFileName() != null
                    ? evalConfig.suppliedTestSet().getFileName().toString()
                    : evalConfig.suppliedTestSet().toString();
            return new EvaluationOutcome(
                    eval,
                    fullModel,
                    "user supplied test set (" + fileLabel + ")",
                    "=== Classifier model (full training set) ===",
                    "=== Evaluation on test set ===",
                    buildSeconds,
                    testSeconds,
                    "supplied test set");
        }

        if (upper.contains("TRAINING")) {
            emitProgress(onProgress, runId, "BUILDING_MODEL", 0.30,
                    "Building classifier on training set");
            Classifier fullModel = AbstractClassifier.makeCopy(template);
            long buildStart = System.nanoTime();
            fullModel.buildClassifier(workingData);
            double buildSeconds = secondsSince(buildStart);

            checkNotInterrupted();
            emitProgress(onProgress, runId, "EVALUATING", 0.70, "Evaluating on training data");
            long testStart = System.nanoTime();
            Evaluation eval = new Evaluation(workingData);
            eval.evaluateModel(fullModel, workingData);

            return new EvaluationOutcome(
                    eval,
                    fullModel,
                    "evaluate on training data",
                    "=== Classifier model (full training set) ===",
                    "=== Evaluation on training set ===",
                    buildSeconds,
                    secondsSince(testStart),
                    "training data");
        }

        if (upper.contains("SPLIT")) {
            double splitPercent = evalConfig.splitPercent();
            if (!Double.isFinite(splitPercent) || splitPercent <= 0.0 || splitPercent >= 100.0) {
                throw new IllegalArgumentException(
                        "Percentage split must be strictly between 0 and 100, got " + splitPercent);
            }
            if (workingData.numInstances() < 2) {
                throw new IllegalArgumentException(
                        "Percentage split requires at least 2 instances");
            }
            Instances shuffled = new Instances(workingData);
            shuffled.randomize(new Random(evalConfig.seed()));
            int trainSize = (int) Math.round(shuffled.numInstances() * (splitPercent / 100.0));
            trainSize = Math.max(1, Math.min(shuffled.numInstances() - 1, trainSize));
            int testSize = shuffled.numInstances() - trainSize;

            Instances train = new Instances(shuffled, 0, trainSize);
            Instances test = new Instances(shuffled, trainSize, testSize);

            // Like Explorer: the model shown is built on the full training set, and a
            // separate copy built on the training split is the one evaluated.
            emitProgress(onProgress, runId, "BUILDING_MODEL", 0.20,
                    "Building classifier on full training set");
            Classifier fullModel = AbstractClassifier.makeCopy(template);
            long buildStart = System.nanoTime();
            fullModel.buildClassifier(workingData);
            double buildSeconds = secondsSince(buildStart);

            checkNotInterrupted();
            emitProgress(onProgress, runId, "BUILDING_MODEL", 0.45,
                    "Building classifier on training split");
            Classifier splitModel = AbstractClassifier.makeCopy(template);
            splitModel.buildClassifier(train);

            checkNotInterrupted();
            emitProgress(onProgress, runId, "EVALUATING", 0.70, "Evaluating on test split");
            long testStart = System.nanoTime();
            Evaluation eval = new Evaluation(train);
            eval.evaluateModel(splitModel, test);

            String modeLabel = String.format(
                    Locale.ROOT, "split %.1f%% train, remainder test", splitPercent);
            return new EvaluationOutcome(
                    eval,
                    fullModel,
                    modeLabel,
                    "=== Classifier model (full training set) ===",
                    "=== Evaluation on test split ===",
                    buildSeconds,
                    secondsSince(testStart),
                    "test split");
        }

        int folds = evalConfig.folds() > 0 ? evalConfig.folds() : 10;
        if (folds < 2 || folds > workingData.numInstances()) {
            throw new IllegalArgumentException(
                    "Cross-validation folds (" + folds
                            + ") must be between 2 and number of instances ("
                            + workingData.numInstances() + ")");
        }

        emitProgress(onProgress, runId, "EVALUATING", 0.25,
                "Running " + folds + "-fold cross-validation");
        Evaluation eval = new Evaluation(workingData);
        eval.crossValidateModel(
                AbstractClassifier.makeCopy(template),
                workingData,
                folds,
                new Random(evalConfig.seed()));

        checkNotInterrupted();
        emitProgress(onProgress, runId, "BUILDING_MODEL", 0.80,
                "Building classifier model on full training set");
        Classifier fullModel = AbstractClassifier.makeCopy(template);
        long buildStart = System.nanoTime();
        fullModel.buildClassifier(workingData);
        double buildSeconds = secondsSince(buildStart);

        String modeLabel = folds + "-fold cross-validation";
        String cvHeader = workingData.classAttribute().isNominal()
                ? "=== Stratified cross-validation ==="
                : "=== Cross-validation ===";
        return new EvaluationOutcome(
                eval,
                fullModel,
                modeLabel,
                "=== Classifier model (full training set) ===",
                cvHeader,
                buildSeconds,
                -1.0,
                "");
    }

    private static Classifier instantiateClassifier(String className, String optionString)
            throws Exception {
        Class<?> clazz;
        try {
            clazz = WekaPackageClassLoaderManager.forName(className);
        } catch (ClassNotFoundException | LinkageError ex) {
            clazz = Class.forName(className);
        }
        if (!Classifier.class.isAssignableFrom(clazz)) {
            throw new IllegalArgumentException(className + " is not a weka.classifiers.Classifier");
        }
        Classifier classifier = (Classifier) clazz.getDeclaredConstructor().newInstance();
        if (optionString != null && !optionString.isBlank()) {
            if (!(classifier instanceof OptionHandler handler)) {
                throw new IllegalArgumentException(
                        "Classifier '" + className + "' does not accept CLI options");
            }
            handler.setOptions(Utils.splitOptions(optionString.trim()));
        }
        return classifier;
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
            if (idx == classIndex) {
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

    private static Map<String, Double> extractMetrics(Evaluation eval, Instances data) {
        Map<String, Double> metrics = new LinkedHashMap<>();
        if (data.classAttribute().isNominal()) {
            putIfFinite(metrics, "accuracyPct", eval.pctCorrect());
            putIfFinite(metrics, "incorrectPct", eval.pctIncorrect());
            putIfFinite(metrics, "kappa", eval.kappa());
            putIfFinite(metrics, "weightedPrecision", safeDouble(eval::weightedPrecision));
            putIfFinite(metrics, "weightedRecall", safeDouble(eval::weightedRecall));
            putIfFinite(metrics, "weightedFMeasure", safeDouble(eval::weightedFMeasure));
            putIfFinite(metrics, "weightedAreaUnderROC", safeDouble(eval::weightedAreaUnderROC));
        } else {
            putIfFinite(metrics, "correlationCoefficient", safeDouble(eval::correlationCoefficient));
        }
        putIfFinite(metrics, "mae", eval.meanAbsoluteError());
        putIfFinite(metrics, "rmse", eval.rootMeanSquaredError());
        metrics.put("numInstances", (double) data.numInstances());
        return metrics;
    }

    @FunctionalInterface
    private interface DoubleSupplierWithException {
        double get() throws Exception;
    }

    private static double safeDouble(DoubleSupplierWithException supplier) {
        try {
            return supplier.get();
        } catch (Exception ex) {
            return Double.NaN;
        }
    }

    private static void putIfFinite(Map<String, Double> map, String key, double value) {
        if (Double.isFinite(value)) {
            map.put(key, value);
        }
    }

    private static String buildEvalSummary(Evaluation eval, Instances data) {
        if (data.classAttribute().isNominal()) {
            return String.format(
                    Locale.ROOT,
                    "%.2f%% accuracy · %.4f kappa",
                    eval.pctCorrect(),
                    eval.kappa());
        }
        return String.format(
                Locale.ROOT,
                "RMSE %.4f · MAE %.4f",
                eval.rootMeanSquaredError(),
                eval.meanAbsoluteError());
    }

    private static String buildVerbatimOutput(
            String schemeClass,
            String canonicalOptions,
            Instances data,
            String modeLabel,
            String modelHeader,
            Classifier modelForOutput,
            EvaluationOutcome outcome) throws Exception {
        Evaluation eval = outcome.evaluation();
        StringBuilder sb = new StringBuilder(2048);
        sb.append("=== Run information ===\n\n");
        sb.append("Scheme:       ").append(schemeClass);
        if (!canonicalOptions.isBlank()) {
            sb.append(' ').append(canonicalOptions);
        }
        sb.append('\n');
        sb.append("Relation:     ").append(data.relationName()).append('\n');
        sb.append("Instances:    ").append(data.numInstances()).append('\n');
        sb.append("Attributes:   ").append(data.numAttributes()).append('\n');
        int printedAttrs = Math.min(data.numAttributes(), MAX_PRINTED_ATTRIBUTES);
        for (int i = 0; i < printedAttrs; i++) {
            sb.append("              ").append(data.attribute(i).name()).append('\n');
        }
        if (data.numAttributes() > MAX_PRINTED_ATTRIBUTES) {
            sb.append("              ... (")
                    .append(data.numAttributes() - MAX_PRINTED_ATTRIBUTES)
                    .append(" more)\n");
        }
        sb.append("Test mode:    ").append(modeLabel).append("\n\n");

        sb.append(modelHeader).append("\n\n");
        sb.append(modelForOutput.toString()).append('\n');
        // Same layout as Explorer's Classify panel: build time, optional test time, the
        // evaluation-mode header, then Weka's own summary.
        sb.append("\nTime taken to build model: ")
                .append(Utils.doubleToString(outcome.buildSeconds(), 2)).append(" seconds\n\n");
        if (outcome.testSeconds() >= 0) {
            sb.append("Time taken to test model on ").append(outcome.testTarget()).append(": ")
                    .append(Utils.doubleToString(outcome.testSeconds(), 2)).append(" seconds\n\n");
        }
        sb.append(outcome.evalHeader()).append('\n');
        sb.append(eval.toSummaryString(false));
        if (data.classAttribute().isNominal()) {
            sb.append('\n').append(eval.toClassDetailsString("=== Detailed Accuracy By Class ===\n"));
            sb.append('\n').append(eval.toMatrixString("=== Confusion Matrix ===\n"));
        }
        return sb.toString();
    }

    private static String extractTreeDotGraph(Classifier model) {
        if (model instanceof Drawable drawable && drawable.graphType() == Drawable.TREE) {
            try {
                String graph = drawable.graph();
                return graph == null ? "" : graph;
            } catch (Exception ignored) {
                return "";
            }
        }
        return "";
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
