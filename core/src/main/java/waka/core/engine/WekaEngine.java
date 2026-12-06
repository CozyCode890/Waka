package waka.core.engine;

import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import waka.core.data.AttributeHistogram;
import waka.core.data.DatasetId;
import waka.core.data.DatasetSummary;
import waka.core.data.DatasetTableModel;
import waka.core.data.ScatterPlotData;

/**
 * Unified UI-free entry point for dataset management and Weka algorithm execution across both
 * in-process and subprocess backends.
 */
public interface WekaEngine extends AutoCloseable {

    CompletableFuture<DatasetSummary> loadDataset(Path file);

    Optional<DatasetSummary> datasetSummary(DatasetId id);

    DatasetTableModel tableModel(DatasetId id);

    AttributeHistogram attributeHistogram(DatasetId id, int attributeIndex, int numBins);

    ScatterPlotData scatterPlot(DatasetId id, int xAttr, int yAttr, int colorAttr);

    DatasetSummary setClassIndex(DatasetId id, int classIndex);

    CompletableFuture<DatasetSummary> applyFilter(
            DatasetId id, String filterClassName, String optionString);

    CompletableFuture<DatasetSummary> removeAttributes(DatasetId id, int[] attributeIndices);

    Optional<DatasetSummary> undoDatasetChange(DatasetId id);

    boolean canUndo(DatasetId id);

    void closeDataset(DatasetId id);

    RunHandle execute(RunRequest request, Consumer<RunProgress> onProgress);

    @Override
    void close();
}
