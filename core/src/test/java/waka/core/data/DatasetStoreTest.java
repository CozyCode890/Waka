package waka.core.data;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import weka.core.Instances;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatasetStoreTest {

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @Test
    void loadsAsyncComputesSummaryHistogramAndScatterPlot(@TempDir Path tempDir) throws Exception {
        Path irisPath = copyIrisTo(tempDir);

        try (DatasetStore store = new DatasetStore();
             ExecutorService executor = Executors.newSingleThreadExecutor()) {
            DatasetSummary summary = store.loadAsync(irisPath, executor).get(15, TimeUnit.SECONDS);

            assertEquals("iris", summary.relationName());
            assertEquals("iris.arff", summary.displayName());
            assertEquals(irisPath, summary.sourcePath());
            assertEquals(150, summary.numInstances());
            assertEquals(5, summary.numAttributes());
            assertEquals(4, summary.classIndex());
            assertEquals(64, summary.fingerprint().length());
            assertEquals(5, summary.attributes().size());

            AttributeSummary sepalLength = summary.attributes().get(0);
            assertEquals("sepallength", sepalLength.name());
            assertEquals(AttributeType.NUMERIC, sepalLength.type());
            assertEquals(0, sepalLength.missingCount());
            assertEquals(0.0, sepalLength.missingPercent(), 1e-9);
            assertEquals(4.3, sepalLength.min(), 1e-6);
            assertEquals(7.9, sepalLength.max(), 1e-6);
            assertEquals(5.843333, sepalLength.mean(), 1e-4);
            assertTrue(sepalLength.stdDev() > 0.5);

            AttributeSummary classAttr = summary.attributes().get(4);
            assertEquals("class", classAttr.name());
            assertEquals(AttributeType.NOMINAL, classAttr.type());
            assertEquals(
                    List.of("Iris-setosa", "Iris-versicolor", "Iris-virginica"),
                    classAttr.nominalLabels());
            assertArrayEquals(new int[] { 50, 50, 50 }, classAttr.nominalCounts());

            AttributeHistogram numericHistogram = store.attributeHistogram(summary.id(), 0, 6);
            assertTrue(numericHistogram.numeric());
            assertEquals("sepallength", numericHistogram.attributeName());
            assertEquals(
                    List.of("Iris-setosa", "Iris-versicolor", "Iris-virginica"),
                    numericHistogram.classLabels());
            assertEquals(6, numericHistogram.bins().size());

            int totalSum = 0;
            int[] classTotals = new int[3];
            for (HistogramBin bin : numericHistogram.bins()) {
                assertEquals(3, bin.countsByClass().length);
                int binClassSum = 0;
                for (int c = 0; c < 3; c++) {
                    binClassSum += bin.countsByClass()[c];
                    classTotals[c] += bin.countsByClass()[c];
                }
                assertEquals(bin.totalCount(), binClassSum);
                totalSum += bin.totalCount();
            }
            assertEquals(150, totalSum);
            assertArrayEquals(new int[] { 50, 50, 50 }, classTotals);

            AttributeHistogram nominalHistogram = store.attributeHistogram(summary.id(), 4, 10);
            assertFalse(nominalHistogram.numeric());
            assertEquals(3, nominalHistogram.bins().size());
            assertArrayEquals(new int[] { 50, 0, 0 }, nominalHistogram.bins().get(0).countsByClass());
            assertArrayEquals(new int[] { 0, 50, 0 }, nominalHistogram.bins().get(1).countsByClass());
            assertArrayEquals(new int[] { 0, 0, 50 }, nominalHistogram.bins().get(2).countsByClass());

            ScatterPlotData scatter = store.scatterPlot(summary.id(), 0, 3, 4);
            assertEquals(4.3, scatter.xMin(), 1e-6);
            assertEquals(7.9, scatter.xMax(), 1e-6);
            assertEquals(0.1, scatter.yMin(), 1e-6);
            assertEquals(2.5, scatter.yMax(), 1e-6);
            assertEquals(150, scatter.xs().length);
            assertEquals(150, scatter.ys().length);
            assertEquals(150, scatter.colorIndices().length);
            assertEquals(150, scatter.instanceIndices().length);
            assertEquals(3, scatter.classLabels().size());
            assertNotNull(scatter.verbatimSummary());
            assertFalse(scatter.verbatimSummary().isBlank());
        }
    }

    @Test
    void appliesFilterRemovesAttributesAndUndoesToOriginalFingerprint(@TempDir Path tempDir) throws IOException {
        Path irisPath = copyIrisTo(tempDir);
        Instances iris = DatasetLoader.load(irisPath);

        try (DatasetStore store = new DatasetStore()) {
            DatasetSummary initial = store.register("iris.arff", irisPath, iris);
            DatasetId id = initial.id();
            String initialFingerprint = initial.fingerprint();
            assertEquals(5, initial.numAttributes());
            assertFalse(store.canUndo(id));

            DatasetSummary afterFilter = store.applyFilter(
                    id, "weka.filters.unsupervised.attribute.Remove", "-R 1");
            assertEquals(4, afterFilter.numAttributes());
            assertNotEquals(initialFingerprint, afterFilter.fingerprint());
            assertTrue(store.canUndo(id));

            DatasetSummary afterRemove = store.removeAttributes(id, new int[] { 0 });
            assertEquals(3, afterRemove.numAttributes());
            assertNotEquals(afterFilter.fingerprint(), afterRemove.fingerprint());
            assertNotEquals(initialFingerprint, afterRemove.fingerprint());

            DatasetSummary undoneOnce = store.undo(id).orElseThrow();
            assertEquals(4, undoneOnce.numAttributes());
            assertEquals(afterFilter.fingerprint(), undoneOnce.fingerprint());
            assertTrue(store.canUndo(id));

            DatasetSummary undoneTwice = store.undo(id).orElseThrow();
            assertEquals(5, undoneTwice.numAttributes());
            assertEquals(initialFingerprint, undoneTwice.fingerprint());
            assertFalse(store.canUndo(id));
            assertTrue(store.undo(id).isEmpty());
        }
    }

    @Test
    void enforcesBoundedUndoStackAndSupportsClassIndexExportAndCopy(@TempDir Path tempDir) throws IOException {
        Path irisPath = copyIrisTo(tempDir);
        Instances iris = DatasetLoader.load(irisPath);

        try (DatasetStore store = new DatasetStore(2)) {
            DatasetSummary initial = store.register("iris.arff", irisPath, iris);
            DatasetId id = initial.id();

            store.removeAttributes(id, new int[] { 0 }); // 5 -> 4 (stack: [5])
            store.removeAttributes(id, new int[] { 0 }); // 4 -> 3 (stack: [4, 5])
            store.removeAttributes(id, new int[] { 0 }); // 3 -> 2 (stack: [3, 4], oldest 5 evicted)

            assertEquals(2, store.summary(id).orElseThrow().numAttributes());
            assertEquals(3, store.undo(id).orElseThrow().numAttributes());
            assertEquals(4, store.undo(id).orElseThrow().numAttributes());
            assertEquals(Optional.empty(), store.undo(id));

            DatasetSummary withUnsetClass = store.setClassIndex(id, -1);
            assertEquals(-1, withUnsetClass.classIndex());

            Instances copy = store.copyInstances(id);
            assertEquals(150, copy.numInstances());
            assertEquals(4, copy.numAttributes());

            Path exported = tempDir.resolve("snapshot.arff");
            store.exportSnapshotArff(id, exported);
            Instances reloaded = DatasetLoader.load(exported);
            assertEquals(150, reloaded.numInstances());
            assertEquals(4, reloaded.numAttributes());

            Files.delete(exported);
            assertFalse(Files.exists(exported));
        }
    }

    @Test
    void handlesLargeRowAndWideColumnDatasetsViaTableModelAndReleasesOnClose(@TempDir Path tempDir)
            throws IOException {
        Path tallFile = tempDir.resolve("tall_100k_x_10.arff");
        writeSyntheticNumericArff(tallFile, "tall", 100_000, 10);

        Path wideFile = tempDir.resolve("wide_200_x_2000.arff");
        writeSyntheticNumericArff(wideFile, "wide", 200, 2_000);

        try (DatasetStore store = new DatasetStore()) {
            Instances tall = DatasetLoader.load(tallFile);
            DatasetSummary tallSummary = store.register("tall", tallFile, tall);
            assertEquals(100_000, tallSummary.numInstances());
            assertEquals(10, tallSummary.numAttributes());

            DatasetTableModel tallModel = store.tableModel(tallSummary.id());
            assertEquals(100_000, tallModel.rowCount());
            assertEquals(10, tallModel.columnCount());
            String lastRowFirstCol = tallModel.cellText(99_999, 0);
            assertNotNull(lastRowFirstCol);
            assertFalse(lastRowFirstCol.isBlank());
            assertEquals(99_999.0, tallModel.numericValue(99_999, 0), 1e-9);

            store.close(tallSummary.id());
            assertTrue(store.summary(tallSummary.id()).isEmpty());

            Instances wide = DatasetLoader.load(wideFile);
            DatasetSummary wideSummary = store.register("wide", wideFile, wide);
            assertEquals(200, wideSummary.numInstances());
            assertEquals(2_000, wideSummary.numAttributes());

            DatasetTableModel wideModel = store.tableModel(wideSummary.id());
            assertEquals(200, wideModel.rowCount());
            assertEquals(2_000, wideModel.columnCount());
            String lastCell = wideModel.cellText(199, 1_999);
            assertNotNull(lastCell);
            assertFalse(lastCell.isBlank());

            store.close(wideSummary.id());
            assertTrue(store.summary(wideSummary.id()).isEmpty());
        }
    }

    private static Path copyIrisTo(Path tempDir) throws IOException {
        Path target = tempDir.resolve("iris.arff");
        try (InputStream in = DatasetStoreTest.class.getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }

    private static void writeSyntheticNumericArff(Path file, String relation, int rows, int cols)
            throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write("@RELATION ");
            writer.write(relation);
            writer.newLine();
            for (int c = 0; c < cols; c++) {
                writer.write("@ATTRIBUTE a");
                writer.write(Integer.toString(c));
                writer.write(" NUMERIC");
                writer.newLine();
            }
            writer.write("@DATA");
            writer.newLine();
            StringBuilder line = new StringBuilder(cols * 8);
            for (int r = 0; r < rows; r++) {
                line.setLength(0);
                for (int c = 0; c < cols; c++) {
                    if (c > 0) {
                        line.append(',');
                    }
                    line.append(r + c);
                }
                writer.write(line.toString());
                writer.newLine();
            }
        }
    }
}
