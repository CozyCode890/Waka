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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import weka.clusterers.AbstractClusterer;
import weka.clusterers.ClusterEvaluation;
import weka.clusterers.Clusterer;
import weka.clusterers.DensityBasedClusterer;
import weka.core.Instances;
import weka.core.OptionHandler;
import weka.core.Utils;
import weka.core.WekaPackageClassLoaderManager;
import weka.filters.Filter;
import weka.filters.unsupervised.attribute.Remove;

import waka.core.data.DatasetFingerprint;
import waka.core.options.OptionCatalog;

/**
 * Executes Weka clustering and cluster evaluation against an {@link Instances} snapshot.
 *
 * <p>Supports training-set evaluation, percentage split, and Explorer-style classes-to-clusters
 * evaluation (stripping the class column before building the clusterer and passing the labeled
 * instances to {@link ClusterEvaluation#evaluateClusterer(Instances)}).
 */
public final class ClusterRunner {

    private static final int MAX_PRINTED_ATTRIBUTES = 40;
    private static final Pattern INCORRECTLY_CLUSTERED_PATTERN = Pattern.compile(
            "Incorrectly clustered instances\\s*:\\s*\\S+\\s+([0-9]+(?:\\.[0-9]+)?)\\s*%");

    private ClusterRunner() {
    }

    /**
     * Runs the clusterer configured in {@code request} on {@code data} and returns an immutable
     * {@link RunResult}.
     *
     * @throws NullPointerException if {@code data} or {@code request} is null
     * @throws Exception if the scheme cannot be loaded/configured or Weka clustering fails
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
            throw new IllegalArgumentException("Clusterer schemeClassName must not be blank");
        }

        emitProgress(onProgress, runId, "PREPARING", 0.10, "Preparing dataset and clusterer");
        checkNotInterrupted();

        EvalConfig evalConfig = request.evalConfig();
        ClusterMode mode = resolveMode(evalConfig.mode());

        Instances workingData = new Instances(data);
        if (request.classIndex() >= 0) {
            Objects.checkIndex(request.classIndex(), workingData.numAttributes());
            workingData.setClassIndex(request.classIndex());
        } else {
            workingData.setClassIndex(-1);
        }

        int classIndexForIgnoreCheck = mode == ClusterMode.CLASSES_TO_CLUSTERS
                ? workingData.classIndex()
                : -1;
        if (mode == ClusterMode.CLASSES_TO_CLUSTERS) {
            if (workingData.classIndex() < 0) {
                throw new IllegalArgumentException(
                        "Class attribute must be selected for classes-to-clusters evaluation");
            }
            if (!workingData.classAttribute().isNominal()) {
                throw new IllegalArgumentException(
                        "Classes-to-clusters evaluation requires a nominal class attribute");
            }
        } else {
            // Clear the active class attribute before applying attribute removals so clusterers
            // with NO_CLASS capability accept the dataset and any attribute may be ignored.
            workingData.setClassIndex(-1);
        }

        List<Integer> ignoredIndices = normalizeIgnoredIndices(
                evalConfig.ignoredAttributeIndices(),
                workingData.numAttributes(),
                classIndexForIgnoreCheck);
        if (ignoredIndices.size() >= workingData.numAttributes()) {
            throw new IllegalArgumentException("Cannot ignore all attributes in dataset");
        }
        if (!ignoredIndices.isEmpty()) {
            workingData = removeAttributes(workingData, ignoredIndices);
        }
        if (mode == ClusterMode.CLASSES_TO_CLUSTERS && workingData.numAttributes() < 2) {
            throw new IllegalArgumentException(
                    "At least one non-class attribute is required for classes-to-clusters evaluation");
        }

        Clusterer template = instantiateClusterer(schemeClass, request.optionString());
        String canonicalOptions = (template instanceof OptionHandler handler)
                ? Utils.joinOptions(handler.getOptions())
                : "";
        String displayName = resolveDisplayName(schemeClass);

        ClusterOutcome outcome = evaluate(
                template, workingData, mode, evalConfig, runId, onProgress);

        checkNotInterrupted();
        emitProgress(onProgress, runId, "COMPLETED", 1.0, "Clustering completed");

        long durationMillis = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
        String datasetName = data.relationName() == null ? "" : data.relationName();
        String datasetFingerprint = DatasetFingerprint.sha256(data);

        String evalResultsText = outcome.evaluation().clusterResultsToString();
        Map<String, Double> metrics = extractMetrics(
                outcome.evaluation(), outcome.model(), workingData, mode, evalResultsText);
        String evalSummary = buildEvalSummary(metrics);
        String verbatimOutput = buildVerbatimOutput(
                schemeClass,
                canonicalOptions,
                workingData,
                outcome.modeLabel(),
                outcome.modelHeader(),
                outcome.model(),
                evalResultsText);

        return new RunResult(
                runId,
                TaskKind.CLUSTER,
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
                "",
                List.of());
    }

    private enum ClusterMode {
        TRAIN,
        SPLIT,
        CLASSES_TO_CLUSTERS
    }

    private record ClusterOutcome(
            ClusterEvaluation evaluation,
            Clusterer model,
            String modeLabel,
            String modelHeader) {
    }

    private static ClusterMode resolveMode(String rawMode) {
        String upper = rawMode == null ? "" : rawMode.trim().toUpperCase(Locale.ROOT);
        if (upper.contains("CLASSES")) {
            return ClusterMode.CLASSES_TO_CLUSTERS;
        }
        if (upper.contains("SPLIT")) {
            return ClusterMode.SPLIT;
        }
        return ClusterMode.TRAIN;
    }

    private static ClusterOutcome evaluate(
            Clusterer template,
            Instances workingData,
            ClusterMode mode,
            EvalConfig evalConfig,
            String runId,
            Consumer<RunProgress> onProgress) throws Exception {
        if (mode == ClusterMode.CLASSES_TO_CLUSTERS) {
            Instances trainWithoutClass = removeAttributes(
                    clearClassIndexCopy(workingData), List.of(workingData.classIndex()));

            emitProgress(onProgress, runId, "BUILDING_MODEL", 0.35,
                    "Building clusterer (class attribute excluded)");
            Clusterer model = AbstractClusterer.makeCopy(template);
            model.buildClusterer(trainWithoutClass);

            checkNotInterrupted();
            emitProgress(onProgress, runId, "EVALUATING", 0.75,
                    "Evaluating classes-to-clusters assignment");
            ClusterEvaluation eval = new ClusterEvaluation();
            eval.setClusterer(model);
            eval.evaluateClusterer(workingData);

            return new ClusterOutcome(
                    eval,
                    model,
                    "classes to clusters evaluation (class: "
                            + workingData.classAttribute().name() + ")",
                    "=== Clustering model (full training set, class ignored) ===");
        }

        if (mode == ClusterMode.SPLIT) {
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
            train.setClassIndex(-1);
            test.setClassIndex(-1);

            emitProgress(onProgress, runId, "BUILDING_MODEL", 0.35,
                    "Building clusterer on training split");
            Clusterer splitModel = AbstractClusterer.makeCopy(template);
            splitModel.buildClusterer(train);

            checkNotInterrupted();
            emitProgress(onProgress, runId, "EVALUATING", 0.75, "Evaluating on test split");
            ClusterEvaluation eval = new ClusterEvaluation();
            eval.setClusterer(splitModel);
            eval.evaluateClusterer(test);

            String modeLabel = String.format(
                    Locale.ROOT,
                    "split %.1f%% train, remainder test (seed %d)",
                    splitPercent,
                    evalConfig.seed());
            return new ClusterOutcome(
                    eval,
                    splitModel,
                    modeLabel,
                    "=== Clustering model (training split) ===");
        }

        workingData.setClassIndex(-1);
        emitProgress(onProgress, runId, "BUILDING_MODEL", 0.35,
                "Building clusterer on training set");
        Clusterer fullModel = AbstractClusterer.makeCopy(template);
        fullModel.buildClusterer(workingData);

        checkNotInterrupted();
        emitProgress(onProgress, runId, "EVALUATING", 0.75, "Evaluating on training data");
        ClusterEvaluation eval = new ClusterEvaluation();
        eval.setClusterer(fullModel);
        eval.evaluateClusterer(workingData);

        return new ClusterOutcome(
                eval,
                fullModel,
                "evaluate on training data",
                "=== Clustering model (full training set) ===");
    }

    private static Clusterer instantiateClusterer(String className, String optionString)
            throws Exception {
        Class<?> clazz;
        try {
            clazz = WekaPackageClassLoaderManager.forName(className);
        } catch (ClassNotFoundException | LinkageError ex) {
            clazz = Class.forName(className);
        }
        if (!Clusterer.class.isAssignableFrom(clazz)) {
            throw new IllegalArgumentException(className + " is not a weka.clusterers.Clusterer");
        }
        Clusterer clusterer = (Clusterer) clazz.getDeclaredConstructor().newInstance();
        if (optionString != null && !optionString.isBlank()) {
            if (!(clusterer instanceof OptionHandler handler)) {
                throw new IllegalArgumentException(
                        "Clusterer '" + className + "' does not accept CLI options");
            }
            handler.setOptions(Utils.splitOptions(optionString.trim()));
        }
        return clusterer;
    }

    private static Instances clearClassIndexCopy(Instances source) {
        Instances copy = new Instances(source);
        copy.setClassIndex(-1);
        return copy;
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
                throw new IllegalArgumentException(
                        "Cannot ignore the active class attribute in classes-to-clusters mode");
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

    private static Map<String, Double> extractMetrics(
            ClusterEvaluation eval,
            Clusterer model,
            Instances data,
            ClusterMode mode,
            String evalResultsText) {
        Map<String, Double> metrics = new LinkedHashMap<>();
        int numClusters = eval.getNumClusters();
        if (numClusters <= 0) {
            try {
                numClusters = model.numberOfClusters();
            } catch (Exception ignored) {
                numClusters = 0;
            }
        }
        metrics.put("numClusters", (double) numClusters);

        if (model instanceof DensityBasedClusterer) {
            putIfFinite(metrics, "logLikelihood", eval.getLogLikelihood());
        }
        if (mode == ClusterMode.CLASSES_TO_CLUSTERS) {
            Double incorrectPct = parseIncorrectlyClusteredPct(evalResultsText);
            if (incorrectPct != null) {
                putIfFinite(metrics, "incorrectlyClusteredPct", incorrectPct);
            }
        }
        metrics.put("numInstances", (double) data.numInstances());
        return metrics;
    }

    private static Double parseIncorrectlyClusteredPct(String evalResultsText) {
        if (evalResultsText == null || evalResultsText.isBlank()) {
            return null;
        }
        Matcher matcher = INCORRECTLY_CLUSTERED_PATTERN.matcher(evalResultsText);
        if (!matcher.find()) {
            return null;
        }
        try {
            return Double.parseDouble(matcher.group(1));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static void putIfFinite(Map<String, Double> map, String key, double value) {
        if (Double.isFinite(value)) {
            map.put(key, value);
        }
    }

    private static String buildEvalSummary(Map<String, Double> metrics) {
        int numClusters = (int) Math.round(metrics.getOrDefault("numClusters", 0.0));
        Double incorrectPct = metrics.get("incorrectlyClusteredPct");
        if (incorrectPct != null) {
            return String.format(
                    Locale.ROOT,
                    "%d clusters \u00B7 %.2f%% incorrect",
                    numClusters,
                    incorrectPct);
        }
        Double logLikelihood = metrics.get("logLikelihood");
        if (logLikelihood != null) {
            return String.format(
                    Locale.ROOT,
                    "%d clusters \u00B7 %.4f log-likelihood",
                    numClusters,
                    logLikelihood);
        }
        return numClusters + (numClusters == 1 ? " cluster" : " clusters");
    }

    private static String buildVerbatimOutput(
            String schemeClass,
            String canonicalOptions,
            Instances data,
            String modeLabel,
            String modelHeader,
            Clusterer model,
            String evalResultsText) {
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
        String modelText = model.toString();
        sb.append(modelText);
        if (!modelText.endsWith("\n")) {
            sb.append('\n');
        }
        sb.append(evalResultsText == null ? "" : evalResultsText);
        return sb.toString();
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
