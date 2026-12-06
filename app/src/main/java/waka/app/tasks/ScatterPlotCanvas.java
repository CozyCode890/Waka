package waka.app.tasks;

import java.util.List;
import java.util.Locale;

import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Background;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

import waka.core.data.ScatterPlotData;
import waka.core.i18n.Strings;

/**
 * Renders a 2D scatter plot on a JavaFX {@link Canvas} using the theme's {@code -waka-cls1..3}
 * palette tokens, with deterministic jitter and an in-scene hover tooltip.
 */
public final class ScatterPlotCanvas {

    private static final double DEFAULT_CANVAS_WIDTH = 480;
    private static final double DEFAULT_CANVAS_HEIGHT = 320;
    private static final double MIN_HOST_WIDTH = 180;
    private static final double MIN_HOST_HEIGHT = 180;

    private static final double POINT_RADIUS = 3.5;
    private static final double DENSE_POINT_RADIUS = 2.0;
    private static final int DENSE_POINT_THRESHOLD = 4000;
    private static final double HOVER_HIT_RADIUS_SQ = 10.0 * 10.0;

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
    private final Label hoverTooltip = new Label();

    private ScatterPlotData data;
    private double jitterFraction;
    private boolean darkTheme;

    private double[] plottedScreenXs = new double[0];
    private double[] plottedScreenYs = new double[0];
    private int hoveredPointIndex = -1;

    public ScatterPlotCanvas() {
        canvas.setManaged(false);
        canvasHost.getStyleClass().add("waka-scatter-canvas-host");
        canvasHost.setMinSize(MIN_HOST_WIDTH, MIN_HOST_HEIGHT);
        canvasHost.setPrefSize(DEFAULT_CANVAS_WIDTH, DEFAULT_CANVAS_HEIGHT);
        canvasHost.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        canvasHost.getChildren().add(canvas);

        canvasHost.widthProperty().addListener((obs, oldW, newW) -> resizeAndRedraw());
        canvasHost.heightProperty().addListener((obs, oldH, newH) -> resizeAndRedraw());
        canvasHost.setOnMouseMoved(this::handleMouseMoved);
        canvasHost.setOnMouseExited(event -> clearHover());

        cls1Probe.backgroundProperty().addListener((obs, oldBg, newBg) -> redraw());
        cls2Probe.backgroundProperty().addListener((obs, oldBg, newBg) -> redraw());
        cls3Probe.backgroundProperty().addListener((obs, oldBg, newBg) -> redraw());

        hoverTooltip.getStyleClass().addAll("waka-caption", "waka-scatter-tooltip");
        hoverTooltip.setMouseTransparent(true);
        hoverTooltip.setManaged(false);
        hoverTooltip.setVisible(false);

        container.getStyleClass().add("waka-scatter-wrap");
        container.getChildren().setAll(cls1Probe, cls2Probe, cls3Probe, canvasHost, hoverTooltip);
        container.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                redraw();
            }
        });

        redraw();
    }

    /** Root container region holding the scatter plot canvas and hover callout. */
    public Region region() {
        return container;
    }

    /** The underlying JavaFX {@link Canvas}. */
    public Canvas canvas() {
        return canvas;
    }

    /** Replaces the plotted scatter dataset and repaints. */
    public void setData(ScatterPlotData data) {
        this.data = data;
        this.hoveredPointIndex = -1;
        hideTooltip();
        redraw();
    }

    /** Sets deterministic point jitter as a fraction in {@code [0, 1]} and repaints. */
    public void setJitter(double jitterFraction) {
        double clamped = Double.isFinite(jitterFraction)
                ? Math.max(0.0, Math.min(1.0, jitterFraction))
                : 0.0;
        if (Double.compare(this.jitterFraction, clamped) == 0) {
            return;
        }
        this.jitterFraction = clamped;
        this.hoveredPointIndex = -1;
        hideTooltip();
        redraw();
    }

    /** Updates theme polarity for axes, gridlines, labels, and fallback series colors. */
    public void setDarkTheme(boolean dark) {
        if (this.darkTheme == dark) {
            return;
        }
        this.darkTheme = dark;
        redraw();
    }

    /** Returns the active jitter fraction in {@code [0, 1]}. */
    public double jitter() {
        return jitterFraction;
    }

    /** Returns the currently displayed {@link ScatterPlotData}, or {@code null}. */
    public ScatterPlotData data() {
        return data;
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
            plottedScreenXs = new double[0];
            plottedScreenYs = new double[0];
            return;
        }

        Color fgMuted = darkTheme ? Color.rgb(255, 255, 255, 0.78) : Color.rgb(0, 0, 0, 0.65);
        Color fgSubtle = darkTheme ? Color.rgb(255, 255, 255, 0.50) : Color.rgb(0, 0, 0, 0.45);
        Color gridLine = darkTheme ? Color.rgb(255, 255, 255, 0.10) : Color.rgb(0, 0, 0, 0.09);
        Color axisBorder = darkTheme ? Color.rgb(255, 255, 255, 0.22) : Color.rgb(0, 0, 0, 0.20);

        if (data == null || data.xs().length == 0 || data.ys().length == 0) {
            plottedScreenXs = new double[0];
            plottedScreenYs = new double[0];
            gc.setFill(fgSubtle);
            gc.setFont(Font.font("Segoe UI", 12));
            gc.setTextAlign(TextAlignment.CENTER);
            gc.setTextBaseline(VPos.CENTER);
            gc.fillText(Strings.get("visualize.plot.empty"), width / 2.0, height / 2.0);
            return;
        }

        Color[] palette = resolveSeriesPalette();
        List<String> classLabels = data.classLabels();

        double leftPad = 56;
        double rightPad = 16;
        double topPad = classLabels.isEmpty() ? 16 : 32;
        double bottomPad = 40;
        double plotW = Math.max(24, width - leftPad - rightPad);
        double plotH = Math.max(24, height - topPad - bottomPad);
        double innerPad = Math.min(10.0, Math.min(plotW, plotH) * 0.08);
        double usableW = Math.max(4.0, plotW - 2.0 * innerPad);
        double usableH = Math.max(4.0, plotH - 2.0 * innerPad);

        if (!classLabels.isEmpty()) {
            drawLegend(gc, classLabels, palette, fgMuted, leftPad, width - rightPad);
        }

        double xMin = normalizeBound(data.xMin(), 0.0);
        double xMax = normalizeBound(data.xMax(), 1.0);
        if (xMax <= xMin) {
            xMin -= 0.5;
            xMax += 0.5;
        }
        double yMin = normalizeBound(data.yMin(), 0.0);
        double yMax = normalizeBound(data.yMax(), 1.0);
        if (yMax <= yMin) {
            yMin -= 0.5;
            yMax += 0.5;
        }

        drawAxesAndGrid(
                gc,
                leftPad,
                topPad,
                plotW,
                plotH,
                innerPad,
                usableW,
                usableH,
                xMin,
                xMax,
                yMin,
                yMax,
                gridLine,
                axisBorder,
                fgSubtle,
                fgMuted);

        double[] xs = data.xs();
        double[] ys = data.ys();
        int[] colorIndices = data.colorIndices();
        int[] instanceIndices = data.instanceIndices();
        int count = Math.min(xs.length, ys.length);

        if (plottedScreenXs.length != count) {
            plottedScreenXs = new double[count];
            plottedScreenYs = new double[count];
        }

        double pointRadius = count > DENSE_POINT_THRESHOLD ? DENSE_POINT_RADIUS : POINT_RADIUS;
        double diameter = pointRadius * 2.0;
        double xSpan = xMax - xMin;
        double ySpan = yMax - yMin;
        double jitterSpanX = jitterFraction * usableW * 0.5;
        double jitterSpanY = jitterFraction * usableH * 0.5;
        boolean hasClasses = !classLabels.isEmpty();
        Color uncolored = palette[0];
        Color missingClassColor = darkTheme
                ? Color.rgb(190, 190, 190, 0.8)
                : Color.rgb(90, 90, 90, 0.8);

        for (int i = 0; i < count; i++) {
            double nx = (xs[i] - xMin) / xSpan;
            double ny = (ys[i] - yMin) / ySpan;
            double px = leftPad + innerPad + nx * usableW;
            double py = topPad + plotH - innerPad - ny * usableH;

            if (jitterFraction > 0.0) {
                int seed = i < instanceIndices.length ? instanceIndices[i] : i;
                px += deterministicUnitOffset(seed, 1) * jitterSpanX;
                py += deterministicUnitOffset(seed, 2) * jitterSpanY;
                px = Math.max(leftPad + pointRadius, Math.min(leftPad + plotW - pointRadius, px));
                py = Math.max(topPad + pointRadius, Math.min(topPad + plotH - pointRadius, py));
            }

            plottedScreenXs[i] = px;
            plottedScreenYs[i] = py;

            int colorIdx = i < colorIndices.length ? colorIndices[i] : -1;
            Color fill;
            if (colorIdx >= 0) {
                fill = colorForClass(colorIdx, palette);
            } else {
                fill = hasClasses ? missingClassColor : uncolored;
            }
            gc.setFill(fill);
            gc.fillOval(px - pointRadius, py - pointRadius, diameter, diameter);
        }

        if (hoveredPointIndex >= 0 && hoveredPointIndex < count) {
            double hx = plottedScreenXs[hoveredPointIndex];
            double hy = plottedScreenYs[hoveredPointIndex];
            double ringRadius = pointRadius + 2.5;
            gc.setStroke(darkTheme ? Color.WHITE : Color.BLACK);
            gc.setLineWidth(1.5);
            gc.strokeOval(hx - ringRadius, hy - ringRadius, ringRadius * 2.0, ringRadius * 2.0);
        }
    }

    private void drawAxesAndGrid(
            GraphicsContext gc,
            double leftPad,
            double topPad,
            double plotW,
            double plotH,
            double innerPad,
            double usableW,
            double usableH,
            double xMin,
            double xMax,
            double yMin,
            double yMax,
            Color gridLine,
            Color axisBorder,
            Color fgSubtle,
            Color fgMuted) {
        double[] ticks = plotW < 240 ? new double[] {0.0, 0.5, 1.0}
                : new double[] {0.0, 0.25, 0.5, 0.75, 1.0};

        gc.setStroke(gridLine);
        gc.setLineWidth(1.0);
        gc.setFont(Font.font("Segoe UI", 11));

        gc.setTextAlign(TextAlignment.CENTER);
        gc.setTextBaseline(VPos.TOP);
        for (double frac : ticks) {
            double xPos = Math.floor(leftPad + innerPad + frac * usableW) + 0.5;
            gc.strokeLine(xPos, topPad, xPos, topPad + plotH);
            gc.setFill(fgSubtle);
            gc.fillText(formatTick(xMin + frac * (xMax - xMin)), xPos, topPad + plotH + 4);
        }

        double[] yTicks = plotH < 150 ? new double[] {0.0, 0.5, 1.0}
                : new double[] {0.0, 0.25, 0.5, 0.75, 1.0};
        gc.setTextAlign(TextAlignment.RIGHT);
        gc.setTextBaseline(VPos.CENTER);
        for (double frac : yTicks) {
            double yPos = Math.floor(topPad + plotH - innerPad - frac * usableH) + 0.5;
            gc.strokeLine(leftPad, yPos, leftPad + plotW, yPos);
            gc.setFill(fgSubtle);
            gc.fillText(formatTick(yMin + frac * (yMax - yMin)), leftPad - 6, yPos);
        }

        gc.setStroke(axisBorder);
        gc.strokeRect(
                Math.floor(leftPad) + 0.5,
                Math.floor(topPad) + 0.5,
                Math.floor(plotW),
                Math.floor(plotH));

        gc.setFill(fgMuted);
        gc.setFont(Font.font("Segoe UI", 11));
        gc.setTextAlign(TextAlignment.CENTER);
        gc.setTextBaseline(VPos.TOP);
        gc.fillText(
                abbreviateLabel(data.xLabel(), 32),
                leftPad + plotW / 2.0,
                topPad + plotH + 21);

        gc.save();
        gc.translate(12, topPad + plotH / 2.0);
        gc.rotate(-90);
        gc.setTextAlign(TextAlignment.CENTER);
        gc.setTextBaseline(VPos.CENTER);
        gc.fillText(abbreviateLabel(data.yLabel(), 26), 0, 0);
        gc.restore();
    }

    private void drawLegend(
            GraphicsContext gc,
            List<String> classLabels,
            Color[] palette,
            Color textColor,
            double startX,
            double maxX) {
        double x = startX;
        double y = 12;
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
            gc.fillOval(x, y - 4, 8, 8);
            gc.setFill(textColor);
            gc.fillText(label, x + 12, y);
            x += itemWidth;
        }
    }

    private void handleMouseMoved(MouseEvent event) {
        if (data == null || plottedScreenXs.length == 0) {
            clearHover();
            return;
        }
        double mx = event.getX();
        double my = event.getY();
        int bestIdx = -1;
        double bestDistSq = HOVER_HIT_RADIUS_SQ;

        for (int i = 0; i < plottedScreenXs.length; i++) {
            double dx = plottedScreenXs[i] - mx;
            double dy = plottedScreenYs[i] - my;
            double distSq = dx * dx + dy * dy;
            if (distSq <= bestDistSq) {
                bestDistSq = distSq;
                bestIdx = i;
            }
        }

        if (bestIdx < 0) {
            clearHover();
            return;
        }

        if (bestIdx != hoveredPointIndex) {
            hoveredPointIndex = bestIdx;
            updateHoverTooltip(bestIdx);
            redraw();
        } else {
            positionHoverTooltip(plottedScreenXs[bestIdx], plottedScreenYs[bestIdx]);
        }
    }

    private void clearHover() {
        if (hoveredPointIndex >= 0 || hoverTooltip.isVisible()) {
            hoveredPointIndex = -1;
            hideTooltip();
            redraw();
        }
    }

    private void updateHoverTooltip(int pointIdx) {
        int[] instanceIndices = data.instanceIndices();
        int instanceNumber = (pointIdx < instanceIndices.length ? instanceIndices[pointIdx] : pointIdx) + 1;
        String xText = formatTick(data.xs()[pointIdx]);
        String yText = formatTick(data.ys()[pointIdx]);
        int[] colorIndices = data.colorIndices();
        int colorIdx = pointIdx < colorIndices.length ? colorIndices[pointIdx] : -1;

        if (colorIdx >= 0 && colorIdx < data.classLabels().size()) {
            hoverTooltip.setText(Strings.format(
                    "visualize.tooltip.pointClass",
                    Integer.toString(instanceNumber),
                    xText,
                    yText,
                    data.classLabels().get(colorIdx)));
        } else {
            hoverTooltip.setText(Strings.format(
                    "visualize.tooltip.point",
                    Integer.toString(instanceNumber),
                    xText,
                    yText));
        }
        hoverTooltip.setVisible(true);
        positionHoverTooltip(plottedScreenXs[pointIdx], plottedScreenYs[pointIdx]);
    }

    private void positionHoverTooltip(double px, double py) {
        hoverTooltip.applyCss();
        hoverTooltip.autosize();
        double tipW = Math.max(40, hoverTooltip.prefWidth(-1));
        double tipH = Math.max(20, hoverTooltip.prefHeight(-1));
        double hostW = Math.max(100, canvasHost.getWidth());
        double hostH = Math.max(100, canvasHost.getHeight());

        double x = px + 10;
        if (x + tipW > hostW - 4) {
            x = px - tipW - 10;
        }
        x = Math.max(4, Math.min(x, hostW - tipW - 4));

        double y = py - tipH - 8;
        if (y < 4) {
            y = py + 12;
        }
        y = Math.max(4, Math.min(y, hostH - tipH - 4));

        hoverTooltip.relocate(x, y);
    }

    private void hideTooltip() {
        hoverTooltip.setVisible(false);
        hoverTooltip.setText("");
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

    private static double deterministicUnitOffset(int seed, int axisSalt) {
        long z = (seed * 0x9E3779B97F4A7C15L) ^ (axisSalt * 0xBF58476D1CE4E5B9L);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        double unit = ((z >>> 11) * (1.0 / (1L << 53)));
        return unit * 2.0 - 1.0;
    }

    private static double normalizeBound(double value, double fallback) {
        return Double.isFinite(value) ? value : fallback;
    }

    private static String formatTick(double value) {
        if (!Double.isFinite(value)) {
            return "";
        }
        if (Math.abs(value - Math.rint(value)) < 1e-9 && Math.abs(value) < 1e12) {
            return Long.toString(Math.round(value));
        }
        return String.format(Locale.ROOT, "%.2f", value);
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
