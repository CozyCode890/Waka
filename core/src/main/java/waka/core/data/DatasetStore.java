package waka.core.data;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;

import weka.core.Attribute;
import weka.core.AttributeStats;
import weka.core.Instance;
import weka.core.Instances;
import weka.core.OptionHandler;
import weka.core.Utils;
import weka.core.WekaPackageClassLoaderManager;
import weka.core.converters.ArffSaver;
import weka.filters.Filter;
import weka.filters.unsupervised.attribute.Remove;

/**
 * Thread-safe, UI-free repository owning loaded Weka {@link Instances} behind opaque
 * {@link DatasetId} handles.
 *
 * <p>Every mutation produces a fresh {@link Instances} snapshot while pushing the previous state
 * onto a bounded per-dataset undo stack so table views and summaries remain consistent.
 */
public final class DatasetStore implements AutoCloseable {

    private static final int DEFAULT_MAX_UNDO_DEPTH = 10;

    private final AtomicLong idSequence = new AtomicLong(0);
    private final Map<DatasetId, DatasetEntry> entries = new ConcurrentHashMap<>();
    private final int maxUndoDepth;

    private record Snapshot(Instances instances, DatasetSummary summary) {
    }

    private static final class DatasetEntry {
        final DatasetId id;
        final String displayName;
        final Path sourcePath;
        Instances currentInstances;
        DatasetSummary currentSummary;
        final ArrayDeque<Snapshot> undoStack = new ArrayDeque<>();

        DatasetEntry(
                DatasetId id,
                String displayName,
                Path sourcePath,
                Instances currentInstances,
                DatasetSummary currentSummary) {
            this.id = id;
            this.displayName = displayName;
            this.sourcePath = sourcePath;
            this.currentInstances = currentInstances;
            this.currentSummary = currentSummary;
        }
    }

    /** Creates a {@link DatasetStore} with the default bounded undo depth. */
    public DatasetStore() {
        this(DEFAULT_MAX_UNDO_DEPTH);
    }

    DatasetStore(int maxUndoDepth) {
        if (maxUndoDepth < 0) {
            throw new IllegalArgumentException("maxUndoDepth must be >= 0");
        }
        this.maxUndoDepth = maxUndoDepth;
    }

    /**
     * Loads a dataset file asynchronously on {@code executor} and registers it in this store.
     *
     * @throws NullPointerException if {@code file} or {@code executor} is null
     */
    public CompletableFuture<DatasetSummary> loadAsync(Path file, Executor executor) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(executor, "executor");
        return CompletableFuture.supplyAsync(() -> {
            try {
                Instances instances = DatasetLoader.load(file);
                Path fileName = file.getFileName();
                String displayName = fileName != null ? fileName.toString() : file.toString();
                return register(displayName, file, instances);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }, executor);
    }

    /**
     * Registers an in-memory {@link Instances} copy in this store and returns its summary.
     *
     * @throws NullPointerException if {@code instances} is null
     */
    public DatasetSummary register(String displayName, Path sourcePath, Instances instances) {
        Objects.requireNonNull(instances, "instances");
        Instances copy = new Instances(instances);
        if (copy.classIndex() < 0 && copy.numAttributes() > 0) {
            copy.setClassIndex(copy.numAttributes() - 1);
        }

        String resolvedDisplayName = resolveDisplayName(displayName, sourcePath, copy);
        DatasetId id = new DatasetId("ds-" + idSequence.incrementAndGet());
        DatasetSummary summary = buildSummary(id, resolvedDisplayName, sourcePath, copy);
        DatasetEntry entry = new DatasetEntry(id, resolvedDisplayName, sourcePath, copy, summary);
        entries.put(id, entry);
        return summary;
    }

    /** Returns the current {@link DatasetSummary} for {@code id}, or empty if closed or unknown. */
    public Optional<DatasetSummary> summary(DatasetId id) {
        Objects.requireNonNull(id, "id");
        DatasetEntry entry = entries.get(id);
        if (entry == null) {
            return Optional.empty();
        }
        synchronized (entry) {
            return Optional.of(entry.currentSummary);
        }
    }

    /** Returns a random-access {@link DatasetTableModel} backed by the dataset's current snapshot. */
    public DatasetTableModel tableModel(DatasetId id) {
        DatasetEntry entry = requireEntry(id);
        Instances snapshot;
        synchronized (entry) {
            snapshot = entry.currentInstances;
        }
        return new InstancesTableModel(snapshot);
    }

    /**
     * Computes a histogram for {@code attributeIndex}, stacked by nominal class values when present.
     *
     * @throws IllegalArgumentException if {@code id} is unknown or {@code numBins < 1} for numeric attributes
     * @throws IndexOutOfBoundsException if {@code attributeIndex} is out of bounds
     */
    public AttributeHistogram attributeHistogram(DatasetId id, int attributeIndex, int numBins) {
        DatasetEntry entry = requireEntry(id);
        Instances instances;
        synchronized (entry) {
            instances = entry.currentInstances;
        }
        Objects.checkIndex(attributeIndex, instances.numAttributes());

        Attribute attr = instances.attribute(attributeIndex);
        Attribute classAttr = instances.classIndex() >= 0 && instances.classAttribute().isNominal()
                ? instances.classAttribute()
                : null;
        List<String> classLabels = nominalLabelsOf(classAttr);
        int classCount = classLabels.size();

        if (attr.isNominal()) {
            return buildNominalHistogram(instances, attributeIndex, attr, classAttr, classLabels, classCount);
        }
        if (attr.isNumeric()) {
            if (numBins < 1) {
                throw new IllegalArgumentException("numBins must be >= 1, got " + numBins);
            }
            return buildNumericHistogram(
                    instances, attributeIndex, attr, numBins, classAttr, classLabels, classCount);
        }
        return new AttributeHistogram(attributeIndex, attr.name(), false, classLabels, List.of());
    }

    /**
     * Extracts 2D scatter coordinates for non-missing {@code (xAttributeIndex, yAttributeIndex)}
     * pairs, colored by {@code colorAttributeIndex} (or {@code -1} for uncolored points).
     */
    public ScatterPlotData scatterPlot(
            DatasetId id, int xAttributeIndex, int yAttributeIndex, int colorAttributeIndex) {
        DatasetEntry entry = requireEntry(id);
        Instances instances;
        synchronized (entry) {
            instances = entry.currentInstances;
        }

        int numAttributes = instances.numAttributes();
        Objects.checkIndex(xAttributeIndex, numAttributes);
        Objects.checkIndex(yAttributeIndex, numAttributes);
        if (colorAttributeIndex < -1 || colorAttributeIndex >= numAttributes) {
            throw new IndexOutOfBoundsException(
                    "colorAttributeIndex out of range [-1, " + (numAttributes - 1) + "]: " + colorAttributeIndex);
        }

        Attribute xAttr = instances.attribute(xAttributeIndex);
        Attribute yAttr = instances.attribute(yAttributeIndex);
        Attribute colorAttr = colorAttributeIndex >= 0 ? instances.attribute(colorAttributeIndex) : null;
        boolean nominalColor = colorAttr != null && colorAttr.isNominal();
        List<String> classLabels = nominalColor ? nominalLabelsOf(colorAttr) : List.of();

        int numInstances = instances.numInstances();
        double[] rawXs = new double[numInstances];
        double[] rawYs = new double[numInstances];
        int[] rawColors = new int[numInstances];
        int[] rawIndices = new int[numInstances];
        int pointCount = 0;

        double xMin = Double.POSITIVE_INFINITY;
        double xMax = Double.NEGATIVE_INFINITY;
        double yMin = Double.POSITIVE_INFINITY;
        double yMax = Double.NEGATIVE_INFINITY;

        for (int row = 0; row < numInstances; row++) {
            Instance inst = instances.instance(row);
            if (inst.isMissing(xAttributeIndex) || inst.isMissing(yAttributeIndex)) {
                continue;
            }
            double xVal = inst.value(xAttributeIndex);
            double yVal = inst.value(yAttributeIndex);
            if (!Double.isFinite(xVal) || !Double.isFinite(yVal)) {
                continue;
            }

            rawXs[pointCount] = xVal;
            rawYs[pointCount] = yVal;
            rawIndices[pointCount] = row;
            rawColors[pointCount] = (nominalColor && !inst.isMissing(colorAttributeIndex))
                    ? (int) inst.value(colorAttributeIndex)
                    : -1;
            pointCount++;

            if (xVal < xMin) {
                xMin = xVal;
            }
            if (xVal > xMax) {
                xMax = xVal;
            }
            if (yVal < yMin) {
                yMin = yVal;
            }
            if (yVal > yMax) {
                yMax = yVal;
            }
        }

        if (pointCount == 0) {
            xMin = Double.NaN;
            xMax = Double.NaN;
            yMin = Double.NaN;
            yMax = Double.NaN;
        }

        double[] xs = shrinkDouble(rawXs, pointCount);
        double[] ys = shrinkDouble(rawYs, pointCount);
        int[] colorIndices = shrinkInt(rawColors, pointCount);
        int[] instanceIndices = shrinkInt(rawIndices, pointCount);

        String colorLabel = colorAttr != null ? colorAttr.name() : "";
        String verbatimSummary = buildScatterSummary(
                xAttr.name(), yAttr.name(), colorLabel, xMin, xMax, yMin, yMax, pointCount, numInstances);

        return new ScatterPlotData(
                xAttributeIndex,
                yAttributeIndex,
                colorAttributeIndex,
                xAttr.name(),
                yAttr.name(),
                colorLabel,
                xMin,
                xMax,
                yMin,
                yMax,
                classLabels,
                xs,
                ys,
                colorIndices,
                instanceIndices,
                verbatimSummary);
    }

    /** Updates the class attribute index ({@code -1} to unset) and returns the refreshed summary. */
    public DatasetSummary setClassIndex(DatasetId id, int classIndex) {
        DatasetEntry entry = requireEntry(id);
        synchronized (entry) {
            int numAttributes = entry.currentInstances.numAttributes();
            if (classIndex < -1 || classIndex >= numAttributes) {
                throw new IndexOutOfBoundsException(
                        "classIndex out of range [-1, " + (numAttributes - 1) + "]: " + classIndex);
            }
            Instances updated = new Instances(entry.currentInstances);
            updated.setClassIndex(classIndex);
            entry.currentInstances = updated;
            entry.currentSummary = buildSummary(entry.id, entry.displayName, entry.sourcePath, updated);
            return entry.currentSummary;
        }
    }

    /**
     * Applies a Weka {@link Filter} configured with {@code optionString}, pushing the previous state
     * onto the undo stack.
     */
    public DatasetSummary applyFilter(DatasetId id, String filterClassName, String optionString) {
        Objects.requireNonNull(filterClassName, "filterClassName");
        String trimmedClass = filterClassName.trim();
        if (trimmedClass.isEmpty()) {
            throw new IllegalArgumentException("Filter class name must not be blank");
        }

        DatasetEntry entry = requireEntry(id);
        Filter filter = instantiateFilter(trimmedClass, optionString);

        synchronized (entry) {
            Instances current = entry.currentInstances;
            Instances input = new Instances(current);
            Instances output;
            try {
                filter.setInputFormat(input);
                output = Filter.useFilter(input, filter);
            } catch (Exception ex) {
                throw new IllegalArgumentException(
                        "Failed to apply filter '" + trimmedClass + "': " + cleanMessage(ex), ex);
            }
            if (output == null) {
                throw new IllegalStateException("Filter '" + trimmedClass + "' returned null Instances");
            }
            if (output.classIndex() < 0 && current.classIndex() >= 0 && output.numAttributes() > 0) {
                output.setClassIndex(output.numAttributes() - 1);
            }
            pushUndoSnapshot(entry);
            entry.currentInstances = output;
            entry.currentSummary = buildSummary(entry.id, entry.displayName, entry.sourcePath, output);
            return entry.currentSummary;
        }
    }

    /**
     * Removes the specified 0-based attribute indices and pushes the previous state onto the undo
     * stack.
     */
    public DatasetSummary removeAttributes(DatasetId id, int[] attributeIndices) {
        Objects.requireNonNull(attributeIndices, "attributeIndices");
        DatasetEntry entry = requireEntry(id);

        synchronized (entry) {
            Instances current = entry.currentInstances;
            int numAttributes = current.numAttributes();
            if (attributeIndices.length == 0) {
                return entry.currentSummary;
            }

            boolean[] toRemove = new boolean[numAttributes];
            int uniqueCount = 0;
            for (int index : attributeIndices) {
                Objects.checkIndex(index, numAttributes);
                if (!toRemove[index]) {
                    toRemove[index] = true;
                    uniqueCount++;
                }
            }
            if (uniqueCount >= numAttributes) {
                throw new IllegalArgumentException("Cannot remove all attributes from dataset");
            }

            int oldClassIndex = current.classIndex();
            boolean removingClass = oldClassIndex >= 0 && toRemove[oldClassIndex];
            int removedBeforeClass = 0;
            StringBuilder oneBasedList = new StringBuilder(uniqueCount * 4);
            for (int i = 0; i < numAttributes; i++) {
                if (toRemove[i]) {
                    if (oneBasedList.length() > 0) {
                        oneBasedList.append(',');
                    }
                    oneBasedList.append(i + 1);
                    if (oldClassIndex >= 0 && i < oldClassIndex) {
                        removedBeforeClass++;
                    }
                }
            }

            Instances input = new Instances(current);
            // Clear classIndex temporarily so Weka's Remove permits dropping the current class column.
            input.setClassIndex(-1);
            Remove remove = new Remove();
            Instances output;
            try {
                remove.setAttributeIndices(oneBasedList.toString());
                remove.setInputFormat(input);
                output = Filter.useFilter(input, remove);
            } catch (Exception ex) {
                throw new IllegalArgumentException(
                        "Failed to remove attributes: " + cleanMessage(ex), ex);
            }

            if (oldClassIndex >= 0 && output.numAttributes() > 0) {
                int nextClassIndex = removingClass
                        ? output.numAttributes() - 1
                        : oldClassIndex - removedBeforeClass;
                output.setClassIndex(nextClassIndex);
            }

            pushUndoSnapshot(entry);
            entry.currentInstances = output;
            entry.currentSummary = buildSummary(entry.id, entry.displayName, entry.sourcePath, output);
            return entry.currentSummary;
        }
    }

    /** Reverts the most recent filter or attribute-removal edit if available. */
    public Optional<DatasetSummary> undo(DatasetId id) {
        DatasetEntry entry = requireEntry(id);
        synchronized (entry) {
            Snapshot previous = entry.undoStack.pollFirst();
            if (previous == null) {
                return Optional.empty();
            }
            entry.currentInstances = previous.instances();
            entry.currentSummary = previous.summary();
            return Optional.of(entry.currentSummary);
        }
    }

    /** Returns {@code true} if {@code id} exists in this store and has an undoable snapshot. */
    public boolean canUndo(DatasetId id) {
        Objects.requireNonNull(id, "id");
        DatasetEntry entry = entries.get(id);
        if (entry == null) {
            return false;
        }
        synchronized (entry) {
            return !entry.undoStack.isEmpty();
        }
    }

    /** Writes a snapshot of the dataset's current state as an ARFF file without leaking handles. */
    public void exportSnapshotArff(DatasetId id, Path targetFile) throws IOException {
        Objects.requireNonNull(targetFile, "targetFile");
        DatasetEntry entry = requireEntry(id);
        Instances snapshot;
        synchronized (entry) {
            snapshot = new Instances(entry.currentInstances);
        }

        Path parent = targetFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        ArffSaver saver = new ArffSaver();
        saver.setInstances(snapshot);
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(targetFile))) {
            saver.setDestination(out);
            saver.writeBatch();
        }
    }

    /** Returns an independent copy of the current {@link Instances} for {@code id}. */
    public Instances copyInstances(DatasetId id) {
        DatasetEntry entry = requireEntry(id);
        synchronized (entry) {
            return new Instances(entry.currentInstances);
        }
    }

    /** Removes {@code id} and clears its retained snapshots so memory can be reclaimed. */
    public void close(DatasetId id) {
        Objects.requireNonNull(id, "id");
        DatasetEntry removed = entries.remove(id);
        if (removed != null) {
            synchronized (removed) {
                removed.undoStack.clear();
            }
        }
    }

    /** Releases all registered datasets and undo histories from this store. */
    @Override
    public void close() {
        List<DatasetId> ids = new ArrayList<>(entries.keySet());
        for (DatasetId id : ids) {
            close(id);
        }
    }

    private DatasetEntry requireEntry(DatasetId id) {
        Objects.requireNonNull(id, "id");
        DatasetEntry entry = entries.get(id);
        if (entry == null) {
            throw new IllegalArgumentException("Unknown dataset id: " + id.value());
        }
        return entry;
    }

    private void pushUndoSnapshot(DatasetEntry entry) {
        if (maxUndoDepth == 0) {
            return;
        }
        while (entry.undoStack.size() >= maxUndoDepth) {
            entry.undoStack.removeLast();
        }
        entry.undoStack.addFirst(new Snapshot(entry.currentInstances, entry.currentSummary));
    }

    private static String resolveDisplayName(String displayName, Path sourcePath, Instances instances) {
        if (displayName != null && !displayName.isBlank()) {
            return displayName.trim();
        }
        if (sourcePath != null && sourcePath.getFileName() != null) {
            return sourcePath.getFileName().toString();
        }
        String relation = instances.relationName();
        return relation == null || relation.isBlank() ? "dataset" : relation;
    }

    private static DatasetSummary buildSummary(
            DatasetId id, String displayName, Path sourcePath, Instances instances) {
        int numInstances = instances.numInstances();
        int numAttributes = instances.numAttributes();
        List<AttributeSummary> attributeSummaries = new ArrayList<>(numAttributes);

        for (int i = 0; i < numAttributes; i++) {
            Attribute attr = instances.attribute(i);
            AttributeType type = mapAttributeType(attr);
            AttributeStats stats = instances.attributeStats(i);
            int missingCount = stats.missingCount;
            double missingPercent = numInstances == 0 ? 0.0 : (missingCount * 100.0) / numInstances;

            double min = Double.NaN;
            double max = Double.NaN;
            double mean = Double.NaN;
            double stdDev = Double.NaN;
            if (attr.isNumeric() && stats.numericStats != null && stats.numericStats.count > 0) {
                min = stats.numericStats.min;
                max = stats.numericStats.max;
                mean = stats.numericStats.mean;
                stdDev = Double.isNaN(stats.numericStats.stdDev) ? 0.0 : stats.numericStats.stdDev;
            }

            List<String> nominalLabels = List.of();
            int[] nominalCounts = new int[0];
            if (attr.isNominal()) {
                nominalLabels = nominalLabelsOf(attr);
                nominalCounts = stats.nominalCounts != null
                        ? stats.nominalCounts.clone()
                        : new int[nominalLabels.size()];
            }

            attributeSummaries.add(new AttributeSummary(
                    i,
                    attr.name(),
                    type,
                    missingCount,
                    missingPercent,
                    stats.distinctCount,
                    stats.uniqueCount,
                    min,
                    max,
                    mean,
                    stdDev,
                    nominalLabels,
                    nominalCounts));
        }

        String fingerprint = DatasetFingerprint.sha256(instances);
        return new DatasetSummary(
                id,
                instances.relationName(),
                displayName,
                sourcePath,
                fingerprint,
                numInstances,
                numAttributes,
                instances.classIndex(),
                attributeSummaries);
    }

    private static AttributeType mapAttributeType(Attribute attr) {
        return switch (attr.type()) {
            case Attribute.NUMERIC -> AttributeType.NUMERIC;
            case Attribute.NOMINAL -> AttributeType.NOMINAL;
            case Attribute.STRING -> AttributeType.STRING;
            case Attribute.DATE -> AttributeType.DATE;
            case Attribute.RELATIONAL -> AttributeType.RELATIONAL;
            default -> throw new IllegalStateException("Unsupported Weka attribute type: " + attr.type());
        };
    }

    private static List<String> nominalLabelsOf(Attribute nominalAttr) {
        if (nominalAttr == null || !nominalAttr.isNominal()) {
            return List.of();
        }
        int count = nominalAttr.numValues();
        List<String> labels = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            labels.add(nominalAttr.value(i));
        }
        return List.copyOf(labels);
    }

    private static AttributeHistogram buildNominalHistogram(
            Instances instances,
            int attributeIndex,
            Attribute attr,
            Attribute classAttr,
            List<String> classLabels,
            int classCount) {
        int numValues = attr.numValues();
        int[] totals = new int[numValues];
        int[][] byClass = new int[numValues][classCount];

        int numInstances = instances.numInstances();
        for (int r = 0; r < numInstances; r++) {
            Instance inst = instances.instance(r);
            if (inst.isMissing(attributeIndex)) {
                continue;
            }
            int valueIndex = (int) inst.value(attributeIndex);
            if (valueIndex < 0 || valueIndex >= numValues) {
                continue;
            }
            totals[valueIndex]++;
            if (classAttr != null && !inst.classIsMissing()) {
                int cls = (int) inst.classValue();
                if (cls >= 0 && cls < classCount) {
                    byClass[valueIndex][cls]++;
                }
            }
        }

        List<HistogramBin> bins = new ArrayList<>(numValues);
        for (int v = 0; v < numValues; v++) {
            bins.add(new HistogramBin(attr.value(v), v, v, totals[v], byClass[v]));
        }
        return new AttributeHistogram(attributeIndex, attr.name(), false, classLabels, bins);
    }

    private static AttributeHistogram buildNumericHistogram(
            Instances instances,
            int attributeIndex,
            Attribute attr,
            int numBins,
            Attribute classAttr,
            List<String> classLabels,
            int classCount) {
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        int nonMissing = 0;

        int numInstances = instances.numInstances();
        for (int r = 0; r < numInstances; r++) {
            Instance inst = instances.instance(r);
            if (inst.isMissing(attributeIndex)) {
                continue;
            }
            double val = inst.value(attributeIndex);
            if (!Double.isFinite(val)) {
                continue;
            }
            nonMissing++;
            if (val < min) {
                min = val;
            }
            if (val > max) {
                max = val;
            }
        }

        if (nonMissing == 0) {
            return new AttributeHistogram(attributeIndex, attr.name(), true, classLabels, List.of());
        }

        int effectiveBins = (min == max) ? 1 : numBins;
        double width = (min == max) ? 0.0 : (max - min) / effectiveBins;
        int[] totals = new int[effectiveBins];
        int[][] byClass = new int[effectiveBins][classCount];

        for (int r = 0; r < numInstances; r++) {
            Instance inst = instances.instance(r);
            if (inst.isMissing(attributeIndex)) {
                continue;
            }
            double val = inst.value(attributeIndex);
            if (!Double.isFinite(val)) {
                continue;
            }
            int binIndex = effectiveBins == 1
                    ? 0
                    : Math.min(effectiveBins - 1, Math.max(0, (int) Math.floor((val - min) / width)));
            totals[binIndex]++;
            if (classAttr != null && !inst.classIsMissing()) {
                int cls = (int) inst.classValue();
                if (cls >= 0 && cls < classCount) {
                    byClass[binIndex][cls]++;
                }
            }
        }

        List<HistogramBin> bins = new ArrayList<>(effectiveBins);
        for (int b = 0; b < effectiveBins; b++) {
            double start = effectiveBins == 1 ? min : min + b * width;
            double end = effectiveBins == 1 ? max : (b == effectiveBins - 1 ? max : min + (b + 1) * width);
            String label = effectiveBins == 1
                    ? formatNumber(min)
                    : String.format(Locale.ROOT, "[%s, %s]", formatNumber(start), formatNumber(end));
            bins.add(new HistogramBin(label, start, end, totals[b], byClass[b]));
        }
        return new AttributeHistogram(attributeIndex, attr.name(), true, classLabels, bins);
    }

    private static String formatNumber(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-9 && Math.abs(value) < 1e12) {
            return Long.toString(Math.round(value));
        }
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static String buildScatterSummary(
            String xName,
            String yName,
            String colorName,
            double xMin,
            double xMax,
            double yMin,
            double yMax,
            int plottedPoints,
            int totalInstances) {
        if (plottedPoints == 0) {
            return String.format(
                    Locale.ROOT,
                    "X: %s | Y: %s | Points: 0 / %d (no complete numeric pairs)",
                    xName,
                    yName,
                    totalInstances);
        }
        String colorPart = colorName.isEmpty() ? "none" : colorName;
        return String.format(
                Locale.ROOT,
                "X: %s [%s, %s] | Y: %s [%s, %s] | Color: %s | Points: %d / %d",
                xName,
                formatNumber(xMin),
                formatNumber(xMax),
                yName,
                formatNumber(yMin),
                formatNumber(yMax),
                colorPart,
                plottedPoints,
                totalInstances);
    }

    private static Filter instantiateFilter(String className, String optionString) {
        Class<?> clazz;
        try {
            clazz = loadClass(className);
        } catch (ClassNotFoundException ex) {
            throw new IllegalArgumentException("Unknown Weka filter class: " + className, ex);
        }
        if (!Filter.class.isAssignableFrom(clazz)) {
            throw new IllegalArgumentException(className + " is not a weka.filters.Filter");
        }
        Filter filter;
        try {
            filter = (Filter) clazz.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            throw new IllegalArgumentException(
                    "Failed to instantiate filter '" + className + "': " + cleanMessage(ex), ex);
        }

        if (optionString != null && !optionString.isBlank()) {
            if (!(filter instanceof OptionHandler handler)) {
                throw new IllegalArgumentException(
                        "Filter '" + className + "' does not accept options");
            }
            try {
                handler.setOptions(Utils.splitOptions(optionString.trim()));
            } catch (Exception ex) {
                throw new IllegalArgumentException(
                        "Invalid options for filter '" + className + "': " + cleanMessage(ex), ex);
            }
        }
        return filter;
    }

    private static Class<?> loadClass(String className) throws ClassNotFoundException {
        try {
            return WekaPackageClassLoaderManager.forName(className);
        } catch (ClassNotFoundException | LinkageError ex) {
            return Class.forName(className);
        }
    }

    private static double[] shrinkDouble(double[] source, int length) {
        if (length == source.length) {
            return source;
        }
        double[] copy = new double[length];
        System.arraycopy(source, 0, copy, 0, length);
        return copy;
    }

    private static int[] shrinkInt(int[] source, int length) {
        if (length == source.length) {
            return source;
        }
        int[] copy = new int[length];
        System.arraycopy(source, 0, copy, 0, length);
        return copy;
    }

    private static String cleanMessage(Throwable ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? ex.getClass().getSimpleName() : message.trim();
    }

    private static final class InstancesTableModel implements DatasetTableModel {

        private final Instances instances;
        private final int rowCount;
        private final int columnCount;
        private final String[] columnNames;
        private final AttributeType[] columnTypes;
        private final boolean nominalClass;

        InstancesTableModel(Instances instances) {
            this.instances = instances;
            this.rowCount = instances.numInstances();
            this.columnCount = instances.numAttributes();
            this.columnNames = new String[columnCount];
            this.columnTypes = new AttributeType[columnCount];
            for (int c = 0; c < columnCount; c++) {
                Attribute attr = instances.attribute(c);
                columnNames[c] = attr.name();
                columnTypes[c] = mapAttributeType(attr);
            }
            this.nominalClass = instances.classIndex() >= 0 && instances.classAttribute().isNominal();
        }

        @Override
        public int rowCount() {
            return rowCount;
        }

        @Override
        public int columnCount() {
            return columnCount;
        }

        @Override
        public String columnName(int columnIndex) {
            Objects.checkIndex(columnIndex, columnCount);
            return columnNames[columnIndex];
        }

        @Override
        public AttributeType columnType(int columnIndex) {
            Objects.checkIndex(columnIndex, columnCount);
            return columnTypes[columnIndex];
        }

        @Override
        public String cellText(int rowIndex, int columnIndex) {
            Objects.checkIndex(rowIndex, rowCount);
            Objects.checkIndex(columnIndex, columnCount);
            Instance inst = instances.instance(rowIndex);
            if (inst.isMissing(columnIndex)) {
                return "?";
            }
            if (columnTypes[columnIndex] == AttributeType.NUMERIC) {
                return Double.toString(inst.value(columnIndex));
            }
            return inst.stringValue(columnIndex);
        }

        @Override
        public double numericValue(int rowIndex, int columnIndex) {
            Objects.checkIndex(rowIndex, rowCount);
            Objects.checkIndex(columnIndex, columnCount);
            Instance inst = instances.instance(rowIndex);
            return inst.isMissing(columnIndex) ? Double.NaN : inst.value(columnIndex);
        }

        @Override
        public int classValueIndex(int rowIndex) {
            Objects.checkIndex(rowIndex, rowCount);
            if (!nominalClass) {
                return -1;
            }
            Instance inst = instances.instance(rowIndex);
            return inst.classIsMissing() ? -1 : (int) inst.classValue();
        }

        @Override
        public boolean isMissing(int rowIndex, int columnIndex) {
            Objects.checkIndex(rowIndex, rowCount);
            Objects.checkIndex(columnIndex, columnCount);
            return instances.instance(rowIndex).isMissing(columnIndex);
        }
    }
}
