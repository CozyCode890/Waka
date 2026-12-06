package waka.core.data;

import java.util.List;

/**
 * Immutable point-cloud payload for 2D scatter visualization without exposing {@code weka.*}.
 */
public record ScatterPlotData(
        int xAttributeIndex,
        int yAttributeIndex,
        int colorAttributeIndex,
        String xLabel,
        String yLabel,
        String colorLabel,
        double xMin,
        double xMax,
        double yMin,
        double yMax,
        List<String> classLabels,
        double[] xs,
        double[] ys,
        int[] colorIndices,
        int[] instanceIndices,
        String verbatimSummary) {

    public ScatterPlotData {
        xLabel = xLabel == null ? "" : xLabel;
        yLabel = yLabel == null ? "" : yLabel;
        colorLabel = colorLabel == null ? "" : colorLabel;
        classLabels = classLabels == null ? List.of() : List.copyOf(classLabels);
        xs = xs == null ? new double[0] : xs.clone();
        ys = ys == null ? new double[0] : ys.clone();
        colorIndices = colorIndices == null ? new int[0] : colorIndices.clone();
        instanceIndices = instanceIndices == null ? new int[0] : instanceIndices.clone();
        verbatimSummary = verbatimSummary == null ? "" : verbatimSummary;
    }
}
