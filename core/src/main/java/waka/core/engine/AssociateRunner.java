package waka.core.engine;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import weka.associations.Associator;
import weka.core.Instances;
import weka.core.OptionHandler;
import weka.core.UnsupportedAttributeTypeException;
import weka.core.Utils;
import weka.core.WekaPackageClassLoaderManager;
import weka.filters.Filter;
import weka.filters.unsupervised.attribute.Remove;

import waka.core.data.DatasetFingerprint;
import waka.core.options.OptionCatalog;

/**
 * Executes Weka association rule mining against an {@link Instances} snapshot.
 *
 * <p>Capability rejections such as running {@code Apriori} on numeric attributes are translated into
 * a clean {@link RunStatus#FAILED} {@link RunResult} recommending the {@code Discretize} filter.
 */
public final class AssociateRunner {

    private static final int MAX_PRINTED_ATTRIBUTES = 40;
    private static final Pattern NUMBERED_RULE_PATTERN = Pattern.compile(
            "^\\s*\\d+\\.\\s+.+", Pattern.MULTILINE);

    private AssociateRunner() {
    }

    /**
     * Runs the associator configured in {@code request} on {@code data} and returns an immutable
     * {@link RunResult}.
     *
     * @throws NullPointerException if {@code data} or {@code request} is null
     * @throws Exception if the scheme cannot be loaded/configured or an unexpected error occurs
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
            throw new IllegalArgumentException("Associator schemeClassName must not be blank");
        }

        emitProgress(onProgress, runId, "PREPARING", 0.10, "Preparing dataset and associator");
        checkNotInterrupted();

        Instances workingData = new Instances(data);
        if (request.classIndex() >= -1 && request.classIndex() < workingData.numAttributes()) {
            workingData.setClassIndex(request.classIndex());
        }

        List<Integer> ignoredIndices = normalizeIgnoredIndices(
                request.evalConfig().ignoredAttributeIndices(),
                workingData.numAttributes());
        if (ignoredIndices.size() >= workingData.numAttributes()) {
            throw new IllegalArgumentException("Cannot ignore all attributes in dataset");
        }
        if (!ignoredIndices.isEmpty()) {
            if (workingData.classIndex() >= 0 && ignoredIndices.contains(workingData.classIndex())) {
                workingData.setClassIndex(-1);
            }
            workingData = removeAttributes(workingData, ignoredIndices);
        }

        Associator associator = instantiateAssociator(schemeClass, request.optionString());
        String canonicalOptions = (associator instanceof OptionHandler handler)
                ? Utils.joinOptions(handler.getOptions())
                : "";
        String displayName = resolveDisplayName(schemeClass);
        String datasetName = data.relationName() == null ? "" : data.relationName();
        String datasetFingerprint = DatasetFingerprint.sha256(data);

        emitProgress(onProgress, runId, "BUILDING_MODEL", 0.40, "Mining association rules");
        try {
            associator.buildAssociations(workingData);
        } catch (UnsupportedAttributeTypeException ex) {
            return failedResult(
                    runId,
                    datasetName,
                    datasetFingerprint,
                    schemeClass,
                    displayName,
                    canonicalOptions,
                    startedAt,
                    startNanos,
                    buildNumericAttributeMessage(displayName, ex),
                    onProgress);
        } catch (Exception ex) {
            if (isNumericCapabilityError(ex)) {
                return failedResult(
                        runId,
                        datasetName,
                        datasetFingerprint,
                        schemeClass,
                        displayName,
                        canonicalOptions,
                        startedAt,
                        startNanos,
                        buildNumericAttributeMessage(displayName, ex),
                        onProgress);
            }
            throw ex;
        }

        checkNotInterrupted();
        emitProgress(onProgress, runId, "COMPLETED", 1.0, "Association rule mining completed");

        long durationMillis = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
        String modelText = associator.toString();
        int numRules = countRules(modelText);

        Map<String, Double> metrics = new LinkedHashMap<>();
        metrics.put("numRules", (double) numRules);
        metrics.put("numInstances", (double) workingData.numInstances());

        String evalSummary = numRules + (numRules == 1 ? " rule" : " rules");
        String verbatimOutput = buildVerbatimOutput(
                schemeClass,
                canonicalOptions,
                workingData,
                modelText);

        return new RunResult(
                runId,
                TaskKind.ASSOCIATE,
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

    private static RunResult failedResult(
            String runId,
            String datasetName,
            String datasetFingerprint,
            String schemeClass,
            String displayName,
            String canonicalOptions,
            Instant startedAt,
            long startNanos,
            String errorMessage,
            Consumer<RunProgress> onProgress) {
        emitProgress(onProgress, runId, "FAILED", 1.0, errorMessage);
        long durationMillis = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
        return new RunResult(
                runId,
                TaskKind.ASSOCIATE,
                RunStatus.FAILED,
                datasetName,
                datasetFingerprint,
                schemeClass,
                displayName,
                canonicalOptions,
                "",
                "",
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

    private static Associator instantiateAssociator(String className, String optionString)
            throws Exception {
        Class<?> clazz;
        try {
            clazz = WekaPackageClassLoaderManager.forName(className);
        } catch (ClassNotFoundException | LinkageError ex) {
            clazz = Class.forName(className);
        }
        if (!Associator.class.isAssignableFrom(clazz)) {
            throw new IllegalArgumentException(className + " is not a weka.associations.Associator");
        }
        Associator associator = (Associator) clazz.getDeclaredConstructor().newInstance();
        if (optionString != null && !optionString.isBlank()) {
            if (!(associator instanceof OptionHandler handler)) {
                throw new IllegalArgumentException(
                        "Associator '" + className + "' does not accept CLI options");
            }
            handler.setOptions(Utils.splitOptions(optionString.trim()));
        }
        return associator;
    }

    private static List<Integer> normalizeIgnoredIndices(
            List<Integer> rawIndices, int numAttributes) {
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

    private static int countRules(String modelText) {
        if (modelText == null || modelText.isBlank()) {
            return 0;
        }
        int count = 0;
        Matcher matcher = NUMBERED_RULE_PATTERN.matcher(modelText);
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    private static String buildVerbatimOutput(
            String schemeClass,
            String canonicalOptions,
            Instances data,
            String modelText) {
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
        sb.append('\n');
        sb.append("=== Associator model (full training set) ===\n\n");
        sb.append(modelText == null ? "" : modelText);
        return sb.toString();
    }

    private static boolean isNumericCapabilityError(Throwable ex) {
        for (Throwable cur = ex; cur != null; cur = cur.getCause()) {
            if (cur instanceof UnsupportedAttributeTypeException) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null && msg.toLowerCase(Locale.ROOT).contains("numeric attributes")) {
                return true;
            }
        }
        return false;
    }

    private static String buildNumericAttributeMessage(String displayName, Throwable ex) {
        String detail = ex.getMessage() == null ? "" : ex.getMessage().trim();
        if (detail.toLowerCase(Locale.ROOT).contains("numeric")) {
            return detail + " Apply the Discretize filter in Preprocess before running "
                    + displayName + ".";
        }
        return displayName + " cannot handle numeric attributes (" + detail
                + "). Apply the Discretize filter in Preprocess first.";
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
