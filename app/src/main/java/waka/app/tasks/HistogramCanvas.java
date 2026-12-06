package waka.app.tasks;

import java.util.List;

import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Background;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

import waka.core.data.AttributeHistogram;
import waka.core.data.HistogramBin;
import waka.core.i18n.Strings;

/**
 * Renders binned attribute distributions on a JavaFX {@link Canvas}, stacked by nominal class
 * values using the theme's {@code -waka-cls1..3} palette tokens.
 */
public final class HistogramCanvas {

    private static final double DEFAULT_CANVAS_WIDTH = 400;
    private static final double DEFAULT_CANVAS_HEIGHT = 200;
    private static final double MIN_HOST_WIDTH = 180;
    private static final double MIN_HOST_HEIGHT = 150;

    private static final Color DARK_CLS1 = Color.web("#5b8ff9");
    private static final Color DARK_CLS2 = Color.web("#e8684a");
    private static final Color DARK_CLS3 = Color.web("#5ad8a6");
    private static final Color LIGHT_CLS1 = Color.web("#3a6fd8");
    private static final Color LIGHT_CLS2 = Color.web("#c9502f");
    private static final Color LIGHT_CLS3 = Color.web("#2e9e74");

    private static final List<Color> EXTRA_SERIES = List.of(
            Color.web("#f6bd16"),
            Color.web("#6f5ef9"),
            Color.web("#6dc8ec"),
            Color.web("#945fb9"),
            Color.web("#ff9845"));

    private final StackPane container = new StackPane();
    private final Pane canvasHost = new Pane();
    private final Canvas canvas = new Canvas(DEFAULT_CANVAS_WIDTH, DEFAULT_CANVAS_HEIGHT);
    private final Region cls1Probe = createColorProbe("waka-cls1-probe");
    private final Region cls2Probe = createColorProbe("waka-cls2-probe");
    private final Region cls3Probe = createColorProbe("waka-cls3-probe");

    private AttributeHistogram histogram;
    private boolean darkTheme;

    public HistogramCanvas() {
        canvas.setManaged(false);
        canvasHost.getStyleClass().add("waka-histogram-canvas-host");
        canvasHost.setMinSize(MIN_HOST_WIDTH, MIN_HOST_HEIGHT);
        canvasHost.setPrefSize(DEFAULT_CANVAS_WIDTH, DEFAULT_CANVAS_HEIGHT);
        canvasHost.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        canvasHost.getChildren().add(canvas);

        canvasHost.widthProperty().addListener((obs, oldW, newW) -> resizeAndRedraw());
        canvasHost.heightProperty().addListener((obs, oldH, newH) -> resizeAndRedraw());

        cls1Probe.backgroundProperty().addListener((obs, oldBg, newBg) -> redraw());
        cls2Probe.backgroundProperty().addListener((obs, oldBg, newBg) -> redraw());
        cls3Probe.backgroundProperty().addListener((obs, oldBg, newBg) -> redraw());

        container.getStyleClass().add("waka-histogram-wrap");
        container.getChildren().setAll(cls1Probe, cls2Probe, cls3Probe, canvasHost);
        container.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                redraw();
            }
        });

        redraw();
    }

    /** Root container region holding the histogram canvas. */
    public Region region() {
        return container;
    }

    /** The underlying JavaFX {@link Canvas}. */
    public Canvas canvas() {
        return canvas;
    }

    /** Replaces the displayed histogram data and repaints. */
    public void setHistogram(AttributeHistogram histogram) {
        this.histogram = histogram;
        redraw();
    }

    /** Updates theme polarity for text, gridlines, and fallback series colors, then repaints. */
    public void setDarkTheme(boolean dark) {
        this.darkTheme = dark;
        redraw();
    }

    /** Returns the currently displayed {@link AttributeHistogram}, or {@code null}. */
    public AttributeHistogram histogram() {
        return histogram;
    }

    private void resizeAndRedraw() {
        double width = canvasHost.getWidth();
        double height = canvasHost.getHeight();
        if (width > 1 && height > 1) {
            canvas.setWidth(width);
            canvas.setHeight(height);
            canvas.relocate(0, 0);
        }
        redraw();
    }

    private void redraw() {
        double width = canvas.getWidth();
        double height = canvas.getHeight();
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, width, height);
        if (width <= 4 || height <= 4) {
            return;
        }

        Color fgMuted = darkTheme ? Color.rgb(255, 255, 255, 0.72) : Color.rgb(0, 0, 0, 0.62);
        Color fgSubtle = darkTheme ? Color.rgb(255, 255, 255, 0.48) : Color.rgb(0, 0, 0, 0.45);
        Color gridLine = darkTheme ? Color.rgb(255, 255, 255, 0.10) : Color.rgb(0, 0, 0, 0.09);

        if (histogram == null || histogram.bins().isEmpty()) {
            gc.setFill(fgSubtle);
            gc.setFont(Font.font("Segoe UI", 12));
            gc.setTextAlign(TextAlignment.CENTER);
            gc.setTextBaseline(VPos.CENTER);
            gc.fillText(Strings.get("preprocess.histogram.empty"), width / 2.0, height / 2.0);
            return;
        }

        Color[] palette = resolveSeriesPalette();
        List<HistogramBin> bins = histogram.bins();
        List<String> classLabels = histogram.classLabels();

        double leftPad = 36;
        double rightPad = 12;
        double topPad = classLabels.isEmpty() ? 14 : 30;
        double bottomPad = 26;
        double plotW = Math.max(20, width - leftPad - rightPad);
        double plotH = Math.max(20, height - topPad - bottomPad);

        int maxCount = 1;
        for (HistogramBin bin : bins) {
            maxCount = Math.max(maxCount, bin.totalCount());
        }

        if (!classLabels.isEmpty()) {
            drawLegend(gc, classLabels, palette, fgMuted, leftPad, width - rightPad);
        }

        gc.setStroke(gridLine);
        gc.setLineWidth(1.0);
        double baseLineY = Math.floor(topPad + plotH) + 0.5;
        double midLineY = Math.floor(topPad + plotH * 0.5) + 0.5;
        double topLineY = Math.floor(topPad) + 0.5;
        gc.strokeLine(leftPad, baseLineY, leftPad + plotW, baseLineY);
        gc.strokeLine(leftPad, midLineY, leftPad + plotW, midLineY);
        gc.strokeLine(leftPad, topLineY, leftPad + plotW, topLineY);

        gc.setFill(fgSubtle);
        gc.setFont(Font.font("Segoe UI", 11));
        gc.setTextAlign(TextAlignment.RIGHT);
        gc.setTextBaseline(VPos.CENTER);
        gc.fillText(Integer.toString(maxCount), leftPad - 6, topPad);
        gc.fillText("0", leftPad - 6, topPad + plotH);

        int binCount = bins.size();
        double slotWidth = plotW / binCount;
        double gap = Math.min(8.0, Math.max(2.0, slotWidth * 0.18));
        double barWidth = Math.max(2.0, slotWidth - gap);

        int labelStep = Math.max(1, (int) Math.ceil(binCount / Math.max(1.0, plotW / 64.0)));

        for (int i = 0; i < binCount; i++) {
            HistogramBin bin = bins.get(i);
            double barX = Math.floor(leftPad + i * slotWidth + gap * 0.5);
            double drawBarWidth = Math.max(2.0, Math.floor(barWidth));
            int[] byClass = bin.countsByClass();
            int classSum = sum(byClass);

            if (byClass.length > 0 && classSum > 0) {
                double currentBottom = topPad + plotH;
                for (int c = 0; c < byClass.length; c++) {
                    int count = byClass[c];
                    if (count <= 0) {
                        continue;
                    }
                    double segHeight = Math.max(1.0, (count / (double) maxCount) * plotH);
                    double segTop = currentBottom - segHeight;
                    gc.setFill(colorForClass(c, palette));
                    gc.fillRect(barX, segTop, drawBarWidth, segHeight);
                    currentBottom = segTop;
                }
            } else if (bin.totalCount() > 0) {
                double barHeight = Math.max(1.0, (bin.totalCount() / (double) maxCount) * plotH);
                gc.setFill(colorForClass(0, palette));
                gc.fillRect(barX, topPad + plotH - barHeight, drawBarWidth, barHeight);
            }

            if (i % labelStep == 0 || i == binCount - 1) {
                gc.setFill(fgSubtle);
                gc.setFont(Font.font("Segoe UI", 11));
                gc.setTextAlign(TextAlignment.CENTER);
                gc.setTextBaseline(VPos.TOP);
                String label = abbreviateLabel(bin.label(), Math.max(6, (int) ((slotWidth * labelStep) / 6.5)));
                gc.fillText(label, barX + drawBarWidth / 2.0, topPad + plotH + 6);
            }
        }
    }

    private void drawLegend(
            GraphicsContext gc,
            List<String> classLabels,
            Color[] palette,
            Color textColor,
            double startX,
            double maxX) {
        double x = startX;
        double y = 10;
        gc.setFont(Font.font("Segoe UI", 11));
        gc.setTextAlign(TextAlignment.LEFT);
        gc.setTextBaseline(VPos.CENTER);

        for (int i = 0; i < classLabels.size(); i++) {
            String label = abbreviateLabel(classLabels.get(i), 16);
            double itemWidth = 14 + label.length() * 6.5 + 12;
            if (x + itemWidth > maxX && i > 0) {
                break;
            }
            gc.setFill(colorForClass(i, palette));
            gc.fillRect(x, y - 4, 8, 8);
            gc.setFill(textColor);
            gc.fillText(label, x + 12, y);
            x += itemWidth;
        }
    }

    private Color[] resolveSeriesPalette() {
        Color fallback1 = darkTheme ? DARK_CLS1 : LIGHT_CLS1;
        Color fallback2 = darkTheme ? DARK_CLS2 : LIGHT_CLS2;
        Color fallback3 = darkTheme ? DARK_CLS3 : LIGHT_CLS3;
        return new Color[] {
                readProbeColor(cls1Probe, fallback1),
                readProbeColor(cls2Probe, fallback2),
                readProbeColor(cls3Probe, fallback3)
        };
    }

    private static Color readProbeColor(Region probe, Color fallback) {
        if (probe.getScene() != null) {
            probe.applyCss();
            Background bg = probe.getBackground();
            if (bg != null && !bg.getFills().isEmpty()
                    && bg.getFills().getFirst().getFill() instanceof Color color) {
                return color;
            }
        }
        return fallback;
    }

    private static Color colorForClass(int classIndex, Color[] primaryPalette) {
        if (classIndex >= 0 && classIndex < primaryPalette.length) {
            return primaryPalette[classIndex];
        }
        int extraIdx = Math.max(0, classIndex - primaryPalette.length) % EXTRA_SERIES.size();
        return EXTRA_SERIES.get(extraIdx);
    }

    private static int sum(int[] counts) {
        int total = 0;
        for (int value : counts) {
            total += value;
        }
        return total;
    }

    private static String abbreviateLabel(String raw, int maxChars) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() <= maxChars || maxChars <= 3) {
            return trimmed;
        }
        return trimmed.substring(0, maxChars - 1) + "\u2026";
    }

    private static Region createColorProbe(String styleClass) {
        Region probe = new Region();
        probe.getStyleClass().add(styleClass);
        probe.setMinSize(0, 0);
        probe.setPrefSize(0, 0);
        probe.setMaxSize(0, 0);
        probe.setVisible(false);
        probe.setManaged(false);
        return probe;
    }
}
