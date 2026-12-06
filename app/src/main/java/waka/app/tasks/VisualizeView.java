package waka.app.tasks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import javafx.beans.property.BooleanProperty;
import javafx.beans.value.ObservableBooleanValue;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

import waka.app.Geometry;
import waka.app.shell.ExplorerTask;
import waka.app.workspace.DatasetSession;
import waka.core.data.AttributeSummary;
import waka.core.data.AttributeType;
import waka.core.data.DatasetId;
import waka.core.data.DatasetSummary;
import waka.core.data.ScatterPlotData;
import waka.core.engine.RunProgress;
import waka.core.engine.RunRequest;
import waka.core.engine.RunResult;
import waka.core.engine.WekaEngine;
import waka.core.i18n.Strings;
import waka.core.options.SchemeDescriptor;

/**
 * Explorer Visualize view providing X/Y/Color attribute selectors, a Jitter slider, an interactive
 * 2D {@link ScatterPlotCanvas}, a compact {@code <= 6x6} scatter-plot matrix toggle, and a
 * monospace verbatim summary panel.
 */
public final class VisualizeView implements TaskView {

    private static final double JITTER_MAX_FRACTION = 0.25;
    private static final int MAX_MATRIX_DIMENSION = 6;
    private static final int MAX_MATRIX_POINTS_PER_CELL = 500;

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

    private final WekaEngine engine;
    private final ObservableBooleanValue darkTheme;

    private final VBox root = new VBox();
    private final Label relationLabel = new Label();
    private final Label dimsLabel = new Label();
    private final ToggleButton matrixToggle = new ToggleButton(Strings.get("visualize.matrixToggle"));

    private final ComboBox<String> xAxisCombo = new ComboBox<>();
    private final ComboBox<String> yAxisCombo = new ComboBox<>();
    private final ComboBox<String> colorAxisCombo = new ComboBox<>();
    private final Slider jitterSlider = new Slider(0.0, JITTER_MAX_FRACTION, 0.0);
    private final Label jitterValueLabel = new Label();

    private final ScatterPlotCanvas plotCanvas = new ScatterPlotCanvas();
    private final Pane matrixHost = new Pane();
    private final Canvas matrixCanvas = new Canvas(480, 320);

    private final TextArea verbatimSummaryArea = new TextArea();
    private final Label summaryEmptyLabel = new Label(Strings.get("visualize.summary.empty"));

    private DatasetSummary currentSummary;
    private DatasetId lastDatasetId;
    private boolean syncingControls;

    private List<Integer> cachedMatrixAttrIndices = List.of();
    private String cachedMatrixFingerprint = "";
    private int cachedMatrixColorAttr = Integer.MIN_VALUE;
    private ScatterPlotData[][] cachedMatrixCells = new ScatterPlotData[0][0];

    public VisualizeView(WekaEngine engine, ObservableBooleanValue darkTheme) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.darkTheme = Objects.requireNonNull(darkTheme, "darkTheme");

        plotCanvas.setDarkTheme(darkTheme.get());
        darkTheme.addListener((obs, wasDark, isDark) -> {
            plotCanvas.setDarkTheme(isDark);
            if (matrixToggle.isSelected()) {
                redrawMatrix();
            }
        });

        buildLayout();
        configureControls();
        clearView();
    }

    public VisualizeView(WekaEngine engine, BooleanProperty darkTheme) {
        this(engine, (ObservableBooleanValue) darkTheme);
    }

    @Override
    public ExplorerTask task() {
        return ExplorerTask.VISUALIZE;
    }

    @Override
    public Region region() {
        return root;
    }

    @Override
    public void bindSession(DatasetSession session) {
        if (session == null) {
            clearView();
            return;
        }
        onDatasetUpdated(session.summary());
    }

    @Override
    public void onDatasetUpdated(DatasetSummary summary) {
        Objects.requireNonNull(summary, "summary");
        boolean sameDataset = lastDatasetId != null && lastDatasetId.equals(summary.id());
        int prevX = xAxisCombo.getSelectionModel().getSelectedIndex();
        int prevY = yAxisCombo.getSelectionModel().getSelectedIndex();
        int prevColor = colorAxisCombo.getSelectionModel().getSelectedIndex() - 1;

        this.currentSummary = summary;
        this.lastDatasetId = summary.id();
        invalidateMatrixCache();

        syncingControls = true;
        try {
            relationLabel.setText(summary.displayName());
            dimsLabel.setText(Strings.format(
                    "preprocess.dims",
                    Integer.toString(summary.numInstances()),
                    Integer.toString(summary.numAttributes())));

            List<AttributeSummary> attrs = summary.attributes();
            List<String> attrNames = new ArrayList<>(attrs.size());
            List<String> colorItems = new ArrayList<>(attrs.size() + 1);
            colorItems.add(Strings.get("visualize.color.none"));
            for (AttributeSummary attr : attrs) {
                attrNames.add(attr.name());
                colorItems.add(attr.name());
            }

            xAxisCombo.setItems(FXCollections.observableArrayList(attrNames));
            yAxisCombo.setItems(FXCollections.observableArrayList(attrNames));
            colorAxisCombo.setItems(FXCollections.observableArrayList(colorItems));

            boolean empty = attrs.isEmpty();
            xAxisCombo.setDisable(empty);
            yAxisCombo.setDisable(empty);
            colorAxisCombo.setDisable(empty);
            jitterSlider.setDisable(empty);
            matrixToggle.setDisable(empty);

            if (!empty) {
                int targetX = sameDataset && prevX >= 0 && prevX < attrs.size()
                        ? prevX
                        : defaultFirstNumericIndex(attrs);
                int targetY = sameDataset && prevY >= 0 && prevY < attrs.size()
                        ? prevY
                        : defaultSecondNumericIndex(attrs, targetX);
                int targetColor;
                if (sameDataset && prevColor >= -1 && prevColor < attrs.size()) {
                    targetColor = prevColor;
                } else {
                    targetColor = summary.classIndex() >= 0 && summary.classIndex() < attrs.size()
                            ? summary.classIndex()
                            : -1;
                }

                xAxisCombo.getSelectionModel().select(targetX);
                yAxisCombo.getSelectionModel().select(targetY);
                colorAxisCombo.getSelectionModel().select(targetColor + 1);
            }
        } finally {
            syncingControls = false;
        }

        refreshPlot();
        if (matrixToggle.isSelected()) {
            redrawMatrix();
        }
    }

    @Override
    public void onRunStarted(String runId) {
        // Visualize updates directly on axis/jitter interaction without background runs.
    }

    @Override
    public void onRunProgress(RunProgress progress) {
        // Visualize updates directly on axis/jitter interaction without background runs.
    }

    @Override
    public void onRunCompleted(RunResult result) {
        // Visualize has no separate RunResult output pane.
    }

    @Override
    public Optional<RunRequest> buildRunRequest(
            DatasetSession session, SchemeDescriptor scheme, String optionString) {
        return Optional.empty();
    }

    /** Combo box selecting the X-axis attribute. */
    public ComboBox<String> xAxisCombo() {
        return xAxisCombo;
    }

    /** Combo box selecting the Y-axis attribute. */
    public ComboBox<String> yAxisCombo() {
        return yAxisCombo;
    }

    /** Combo box selecting the point coloring attribute (or {@code (None)}). */
    public ComboBox<String> colorAxisCombo() {
        return colorAxisCombo;
    }

    /** Slider controlling deterministic point jitter fraction. */
    public Slider jitterSlider() {
        return jitterSlider;
    }

    /** Canvas component rendering the 2D scatter plot. */
    public ScatterPlotCanvas plotCanvas() {
        return plotCanvas;
    }

    /** Monospace read-only text area showing the scatter plot verbatim statistical summary. */
    public TextArea verbatimSummaryArea() {
        return verbatimSummaryArea;
    }

    private void buildLayout() {
        relationLabel.getStyleClass().addAll("waka-body-small", "waka-preprocess-relation");
        dimsLabel.getStyleClass().addAll("waka-caption", "waka-preprocess-dims");
        VBox titleMeta = new VBox(2, relationLabel, dimsLabel);

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);

        matrixToggle.getStyleClass().addAll("waka-settings-toggle", "waka-visualize-matrix-toggle");
        matrixToggle.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        matrixToggle.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        matrixToggle.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);

        HBox headerRow = new HBox(
                Geometry.SPACING * 2,
                titleMeta,
                headerSpacer,
                matrixToggle);
        headerRow.getStyleClass().add("waka-preprocess-header");
        headerRow.setAlignment(Pos.CENTER_LEFT);

        Label xLabel = new Label(Strings.get("visualize.xAxis"));
        xLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");
        xAxisCombo.getStyleClass().add("waka-option-combo");
        xAxisCombo.setPrefWidth(138);
        xAxisCombo.setAccessibleText(Strings.get("visualize.xAxis"));

        Label yLabel = new Label(Strings.get("visualize.yAxis"));
        yLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");
        yAxisCombo.getStyleClass().add("waka-option-combo");
        yAxisCombo.setPrefWidth(138);
        yAxisCombo.setAccessibleText(Strings.get("visualize.yAxis"));

        Label colorLabel = new Label(Strings.get("visualize.colorAxis"));
        colorLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");
        colorAxisCombo.getStyleClass().add("waka-option-combo");
        colorAxisCombo.setPrefWidth(138);
        colorAxisCombo.setAccessibleText(Strings.get("visualize.colorAxis"));

        Label jitterLabel = new Label(Strings.get("visualize.jitter"));
        jitterLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");
        jitterSlider.getStyleClass().add("waka-visualize-jitter-slider");
        jitterSlider.setPrefWidth(110);
        jitterSlider.setMinWidth(80);
        jitterSlider.setBlockIncrement(0.02);
        jitterSlider.setMajorTickUnit(0.05);
        jitterSlider.setAccessibleText(Strings.get("visualize.jitter"));
        jitterValueLabel.getStyleClass().addAll("waka-caption", "waka-visualize-jitter-value");
        jitterValueLabel.setMinWidth(34);
        updateJitterLabel(0.0);

        // Labels never shrink to "..."; each label stays glued to its control, and the
        // groups wrap onto a second line when the plot card is narrow.
        for (Label label : new Label[] {xLabel, yLabel, colorLabel, jitterLabel}) {
            label.setMinWidth(Region.USE_PREF_SIZE);
        }
        FlowPane controlsBar = new FlowPane(
                Geometry.SPACING * 3, Geometry.SPACING,
                selectorGroup(xLabel, xAxisCombo),
                selectorGroup(yLabel, yAxisCombo),
                selectorGroup(colorLabel, colorAxisCombo),
                selectorGroup(jitterLabel, jitterSlider, jitterValueLabel));
        controlsBar.getStyleClass().add("waka-visualize-controls");
        controlsBar.setAlignment(Pos.CENTER_LEFT);

        matrixCanvas.setManaged(false);
        matrixHost.getStyleClass().add("waka-scatter-canvas-host");
        matrixHost.setMinSize(180, 180);
        matrixHost.setPrefSize(480, 320);
        matrixHost.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        matrixHost.getChildren().add(matrixCanvas);
        matrixHost.setVisible(false);
        matrixHost.setManaged(false);

        StackPane canvasStack = new StackPane(plotCanvas.region(), matrixHost);
        VBox.setVgrow(canvasStack, Priority.ALWAYS);

        VBox plotCard = new VBox(Geometry.SPACING * 2, controlsBar, canvasStack);
        plotCard.getStyleClass().addAll("waka-preprocess-card", "waka-visualize-plot-card");
        plotCard.setMinWidth(420);
        plotCard.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        HBox.setHgrow(plotCard, Priority.ALWAYS);

        Label summaryTitle = new Label(Strings.get("visualize.summaryTitle"));
        summaryTitle.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        verbatimSummaryArea.setEditable(false);
        verbatimSummaryArea.setWrapText(true);
        verbatimSummaryArea.getStyleClass().addAll(
                "waka-mono", "waka-run-output-area", "waka-visualize-summary");
        verbatimSummaryArea.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);

        summaryEmptyLabel.getStyleClass().addAll("waka-caption", "waka-preprocess-empty-stats");
        summaryEmptyLabel.setWrapText(true);

        StackPane summaryStack = new StackPane(verbatimSummaryArea, summaryEmptyLabel);
        VBox.setVgrow(summaryStack, Priority.ALWAYS);

        VBox summaryCard = new VBox(Geometry.SPACING * 2, summaryTitle, summaryStack);
        summaryCard.getStyleClass().addAll("waka-preprocess-card", "waka-visualize-summary-card");
        summaryCard.setMinWidth(260);
        summaryCard.setPrefWidth(320);
        summaryCard.setMaxWidth(380);
        summaryCard.setMaxHeight(Double.MAX_VALUE);

        HBox bodySplit = new HBox(Geometry.SPACING * 3, plotCard, summaryCard);
        bodySplit.getStyleClass().add("waka-visualize-split");
        VBox.setVgrow(bodySplit, Priority.ALWAYS);

        root.getStyleClass().add("waka-visualize");
        root.setSpacing(Geometry.SPACING * 3);
        root.getChildren().setAll(headerRow, bodySplit);
    }

    private void configureControls() {
        xAxisCombo.getSelectionModel().selectedIndexProperty().addListener((obs, oldIdx, newIdx) -> {
            if (!syncingControls) {
                refreshPlot();
            }
        });
        yAxisCombo.getSelectionModel().selectedIndexProperty().addListener((obs, oldIdx, newIdx) -> {
            if (!syncingControls) {
                refreshPlot();
            }
        });
        colorAxisCombo.getSelectionModel().selectedIndexProperty().addListener(
                (obs, oldIdx, newIdx) -> {
                    if (!syncingControls) {
                        invalidateMatrixCache();
                        refreshPlot();
                        if (matrixToggle.isSelected()) {
                            redrawMatrix();
                        }
                    }
                });

        jitterSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            double jitter = newVal == null ? 0.0 : newVal.doubleValue();
            updateJitterLabel(jitter);
            plotCanvas.setJitter(jitter);
        });

        matrixToggle.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
            plotCanvas.region().setVisible(!isSelected);
            plotCanvas.region().setManaged(!isSelected);
            matrixHost.setVisible(isSelected);
            matrixHost.setManaged(isSelected);
            if (isSelected) {
                redrawMatrix();
            }
        });

        matrixHost.widthProperty().addListener((obs, oldW, newW) -> resizeAndRedrawMatrix());
        matrixHost.heightProperty().addListener((obs, oldH, newH) -> resizeAndRedrawMatrix());
        matrixHost.setOnMouseClicked(this::handleMatrixClick);
    }

    private void refreshPlot() {
        if (currentSummary == null || currentSummary.attributes().isEmpty()) {
            plotCanvas.setData(null);
            setSummaryText("");
            return;
        }
        int xIdx = xAxisCombo.getSelectionModel().getSelectedIndex();
        int yIdx = yAxisCombo.getSelectionModel().getSelectedIndex();
        if (xIdx < 0 || xIdx >= currentSummary.numAttributes()
                || yIdx < 0 || yIdx >= currentSummary.numAttributes()) {
            plotCanvas.setData(null);
            setSummaryText("");
            return;
        }
        int colorIdx = colorAxisCombo.getSelectionModel().getSelectedIndex() - 1;
        if (colorIdx < -1 || colorIdx >= currentSummary.numAttributes()) {
            colorIdx = -1;
        }

        ScatterPlotData data = engine.scatterPlot(currentSummary.id(), xIdx, yIdx, colorIdx);
        plotCanvas.setData(data);
        setSummaryText(buildDetailedSummary(currentSummary, data, xIdx, yIdx, colorIdx));
    }

    private String buildDetailedSummary(
            DatasetSummary summary,
            ScatterPlotData data,
            int xIdx,
            int yIdx,
            int colorIdx) {
        StringBuilder sb = new StringBuilder();
        sb.append(data.verbatimSummary());
        AttributeSummary xAttr = summary.attributes().get(xIdx);
        AttributeSummary yAttr = summary.attributes().get(yIdx);
        appendAttributeBlock(sb, Strings.get("visualize.xAxis"), xAttr);
        appendAttributeBlock(sb, Strings.get("visualize.yAxis"), yAttr);

        if (colorIdx >= 0 && colorIdx < summary.attributes().size()) {
            AttributeSummary colorAttr = summary.attributes().get(colorIdx);
            sb.append("\n\n").append(Strings.get("visualize.colorAxis"))
                    .append(' ').append(colorAttr.name());
            List<String> labels = colorAttr.nominalLabels();
            int[] counts = colorAttr.nominalCounts();
            for (int i = 0; i < labels.size(); i++) {
                int count = i < counts.length ? counts[i] : 0;
                sb.append("\n  ")
                        .append(Strings.format("preprocess.stat.nominalItem", labels.get(i), count));
            }
        }
        return sb.toString();
    }

    private static void appendAttributeBlock(
            StringBuilder sb, String axisLabel, AttributeSummary attr) {
        sb.append("\n\n").append(axisLabel).append(' ').append(attr.name())
                .append(" (").append(formatAttributeType(attr.type())).append(')');
        sb.append("\n  ").append(Strings.get("preprocess.stat.missing")).append(": ")
                .append(Strings.format(
                        "preprocess.missingValue",
                        Integer.toString(attr.missingCount()),
                        String.format(Locale.ROOT, "%.1f", attr.missingPercent())));
        if (attr.type() == AttributeType.NUMERIC) {
            sb.append("\n  ").append(Strings.get("preprocess.stat.min")).append(": ")
                    .append(formatNumber(attr.min()));
            sb.append("\n  ").append(Strings.get("preprocess.stat.max")).append(": ")
                    .append(formatNumber(attr.max()));
            sb.append("\n  ").append(Strings.get("preprocess.stat.mean")).append(": ")
                    .append(formatNumber(attr.mean()));
            sb.append("\n  ").append(Strings.get("preprocess.stat.stdDev")).append(": ")
                    .append(formatNumber(attr.stdDev()));
        }
    }

    private void resizeAndRedrawMatrix() {
        double width = matrixHost.getWidth();
        double height = matrixHost.getHeight();
        if (width > 1 && height > 1) {
            matrixCanvas.setWidth(width);
            matrixCanvas.setHeight(height);
            matrixCanvas.relocate(0, 0);
        }
        if (matrixToggle.isSelected()) {
            redrawMatrix();
        }
    }

    private void redrawMatrix() {
        double width = matrixCanvas.getWidth();
        double height = matrixCanvas.getHeight();
        GraphicsContext gc = matrixCanvas.getGraphicsContext2D();
        gc.clearRect(0, 0, width, height);
        if (width <= 4 || height <= 4) {
            return;
        }

        boolean dark = darkTheme.get();
        Color fgMuted = dark ? Color.rgb(255, 255, 255, 0.78) : Color.rgb(0, 0, 0, 0.65);
        Color fgSubtle = dark ? Color.rgb(255, 255, 255, 0.48) : Color.rgb(0, 0, 0, 0.45);
        Color cellBorder = dark ? Color.rgb(255, 255, 255, 0.14) : Color.rgb(0, 0, 0, 0.14);
        Color diagFill = dark ? Color.rgb(255, 255, 255, 0.04) : Color.rgb(0, 0, 0, 0.04);

        if (currentSummary == null || currentSummary.attributes().isEmpty()) {
            gc.setFill(fgSubtle);
            gc.setFont(Font.font("Segoe UI", 12));
            gc.setTextAlign(TextAlignment.CENTER);
            gc.setTextBaseline(VPos.CENTER);
            gc.fillText(Strings.get("visualize.matrix.empty"), width / 2.0, height / 2.0);
            return;
        }

        ensureMatrixCache();
        int dim = cachedMatrixAttrIndices.size();
        if (dim == 0) {
            return;
        }

        double pad = 8;
        double gap = 6;
        double cellW = Math.max(20, (width - 2 * pad - (dim - 1) * gap) / dim);
        double cellH = Math.max(20, (height - 2 * pad - (dim - 1) * gap) / dim);

        Color[] palette = dark
                ? new Color[] {DARK_CLS1, DARK_CLS2, DARK_CLS3}
                : new Color[] {LIGHT_CLS1, LIGHT_CLS2, LIGHT_CLS3};

        for (int r = 0; r < dim; r++) {
            for (int c = 0; c < dim; c++) {
                double cx = pad + c * (cellW + gap);
                double cy = pad + r * (cellH + gap);

                if (r == c) {
                    gc.setFill(diagFill);
                    gc.fillRect(cx, cy, cellW, cellH);
                    gc.setStroke(cellBorder);
                    gc.strokeRect(Math.floor(cx) + 0.5, Math.floor(cy) + 0.5, Math.floor(cellW), Math.floor(cellH));

                    String name = currentSummary.attributes().get(cachedMatrixAttrIndices.get(r)).name();
                    gc.setFill(fgMuted);
                    gc.setFont(Font.font("Segoe UI", 11));
                    gc.setTextAlign(TextAlignment.CENTER);
                    gc.setTextBaseline(VPos.CENTER);
                    gc.fillText(abbreviateLabel(name, 14), cx + cellW / 2.0, cy + cellH / 2.0);
                    continue;
                }

                gc.setStroke(cellBorder);
                gc.strokeRect(Math.floor(cx) + 0.5, Math.floor(cy) + 0.5, Math.floor(cellW), Math.floor(cellH));

                ScatterPlotData cellData = cachedMatrixCells[r][c];
                if (cellData == null || cellData.xs().length == 0) {
                    continue;
                }
                double xMin = normalizeBound(cellData.xMin(), 0.0);
                double xMax = normalizeBound(cellData.xMax(), 1.0);
                if (xMax <= xMin) {
                    xMin -= 0.5;
                    xMax += 0.5;
                }
                double yMin = normalizeBound(cellData.yMin(), 0.0);
                double yMax = normalizeBound(cellData.yMax(), 1.0);
                if (yMax <= yMin) {
                    yMin -= 0.5;
                    yMax += 0.5;
                }

                double inner = 4;
                double uw = Math.max(4, cellW - 2 * inner);
                double uh = Math.max(4, cellH - 2 * inner);
                double[] xs = cellData.xs();
                double[] ys = cellData.ys();
                int[] colors = cellData.colorIndices();
                int total = Math.min(xs.length, ys.length);
                int step = Math.max(1, total / MAX_MATRIX_POINTS_PER_CELL);

                for (int i = 0; i < total; i += step) {
                    double px = cx + inner + ((xs[i] - xMin) / (xMax - xMin)) * uw;
                    double py = cy + cellH - inner - ((ys[i] - yMin) / (yMax - yMin)) * uh;
                    int colorIdx = i < colors.length ? colors[i] : -1;
                    gc.setFill(colorIdx >= 0 ? colorForClass(colorIdx, palette) : palette[0]);
                    gc.fillOval(px - 1.5, py - 1.5, 3.0, 3.0);
                }
            }
        }
    }

    private void handleMatrixClick(MouseEvent event) {
        if (!matrixToggle.isSelected() || currentSummary == null || cachedMatrixAttrIndices.isEmpty()) {
            return;
        }
        int dim = cachedMatrixAttrIndices.size();
        double width = matrixCanvas.getWidth();
        double height = matrixCanvas.getHeight();
        double pad = 8;
        double gap = 6;
        double cellW = Math.max(20, (width - 2 * pad - (dim - 1) * gap) / dim);
        double cellH = Math.max(20, (height - 2 * pad - (dim - 1) * gap) / dim);

        int col = (int) Math.floor((event.getX() - pad) / (cellW + gap));
        int row = (int) Math.floor((event.getY() - pad) / (cellH + gap));
        if (row < 0 || row >= dim || col < 0 || col >= dim || row == col) {
            return;
        }

        int xAttr = cachedMatrixAttrIndices.get(col);
        int yAttr = cachedMatrixAttrIndices.get(row);
        syncingControls = true;
        try {
            xAxisCombo.getSelectionModel().select(xAttr);
            yAxisCombo.getSelectionModel().select(yAttr);
        } finally {
            syncingControls = false;
        }
        matrixToggle.setSelected(false);
        refreshPlot();
    }

    private void ensureMatrixCache() {
        int colorAttr = colorAxisCombo.getSelectionModel().getSelectedIndex() - 1;
        if (colorAttr < -1 || colorAttr >= currentSummary.numAttributes()) {
            colorAttr = -1;
        }
        if (currentSummary.fingerprint().equals(cachedMatrixFingerprint)
                && colorAttr == cachedMatrixColorAttr
                && !cachedMatrixAttrIndices.isEmpty()) {
            return;
        }
        List<Integer> indices = collectMatrixAttributeIndices(currentSummary);
        int dim = indices.size();
        ScatterPlotData[][] cells = new ScatterPlotData[dim][dim];
        for (int r = 0; r < dim; r++) {
            for (int c = 0; c < dim; c++) {
                if (r == c) {
                    continue;
                }
                cells[r][c] = engine.scatterPlot(
                        currentSummary.id(), indices.get(c), indices.get(r), colorAttr);
            }
        }
        this.cachedMatrixAttrIndices = indices;
        this.cachedMatrixFingerprint = currentSummary.fingerprint();
        this.cachedMatrixColorAttr = colorAttr;
        this.cachedMatrixCells = cells;
    }

    private void invalidateMatrixCache() {
        cachedMatrixAttrIndices = List.of();
        cachedMatrixFingerprint = "";
        cachedMatrixColorAttr = Integer.MIN_VALUE;
        cachedMatrixCells = new ScatterPlotData[0][0];
    }

    private void updateJitterLabel(double jitterFraction) {
        int percent = (int) Math.round(jitterFraction * 100.0);
        jitterValueLabel.setText(Strings.format("visualize.jitterPercent", Integer.toString(percent)));
    }

    private void setSummaryText(String text) {
        String safe = text == null ? "" : text;
        verbatimSummaryArea.setText(safe);
        boolean empty = safe.isEmpty();
        summaryEmptyLabel.setVisible(empty);
        summaryEmptyLabel.setManaged(empty);
    }

    private void clearView() {
        currentSummary = null;
        lastDatasetId = null;
        invalidateMatrixCache();
        syncingControls = true;
        try {
            relationLabel.setText("");
            dimsLabel.setText("");
            xAxisCombo.getItems().clear();
            yAxisCombo.getItems().clear();
            colorAxisCombo.getItems().clear();
            xAxisCombo.setDisable(true);
            yAxisCombo.setDisable(true);
            colorAxisCombo.setDisable(true);
            jitterSlider.setValue(0.0);
            jitterSlider.setDisable(true);
            matrixToggle.setSelected(false);
            matrixToggle.setDisable(true);
        } finally {
            syncingControls = false;
        }
        updateJitterLabel(0.0);
        plotCanvas.setJitter(0.0);
        plotCanvas.setData(null);
        setSummaryText("");
    }

    private static List<Integer> collectMatrixAttributeIndices(DatasetSummary summary) {
        List<Integer> selected = new ArrayList<>(MAX_MATRIX_DIMENSION);
        for (AttributeSummary attr : summary.attributes()) {
            if (attr.type() == AttributeType.NUMERIC) {
                selected.add(attr.index());
                if (selected.size() >= MAX_MATRIX_DIMENSION) {
                    return List.copyOf(selected);
                }
            }
        }
        for (AttributeSummary attr : summary.attributes()) {
            if (attr.type() != AttributeType.NUMERIC) {
                selected.add(attr.index());
                if (selected.size() >= MAX_MATRIX_DIMENSION) {
                    break;
                }
            }
        }
        return List.copyOf(selected);
    }

    private static int defaultFirstNumericIndex(List<AttributeSummary> attrs) {
        for (AttributeSummary attr : attrs) {
            if (attr.type() == AttributeType.NUMERIC) {
                return attr.index();
            }
        }
        return 0;
    }

    private static int defaultSecondNumericIndex(List<AttributeSummary> attrs, int firstIndex) {
        for (AttributeSummary attr : attrs) {
            if (attr.index() != firstIndex && attr.type() == AttributeType.NUMERIC) {
                return attr.index();
            }
        }
        return attrs.size() > 1 && firstIndex == 0 ? 1 : 0;
    }

    private static Color colorForClass(int classIndex, Color[] primaryPalette) {
        if (classIndex >= 0 && classIndex < primaryPalette.length) {
            return primaryPalette[classIndex];
        }
        int extraIdx = Math.max(0, classIndex - primaryPalette.length) % EXTRA_SERIES.size();
        return EXTRA_SERIES.get(extraIdx);
    }

    private static double normalizeBound(double value, double fallback) {
        return Double.isFinite(value) ? value : fallback;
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

    private static String formatAttributeType(AttributeType type) {
        return switch (type) {
            case NUMERIC -> Strings.get("preprocess.type.numeric");
            case NOMINAL -> Strings.get("preprocess.type.nominal");
            case STRING -> Strings.get("preprocess.type.string");
            case DATE -> Strings.get("preprocess.type.date");
            case RELATIONAL -> Strings.get("preprocess.type.relational");
        };
    }

    private static String formatNumber(double value) {
        if (!Double.isFinite(value)) {
            return Strings.get("preprocess.stat.na");
        }
        if (Math.abs(value - Math.rint(value)) < 1e-9 && Math.abs(value) < 1e12) {
            return Long.toString(Math.round(value));
        }
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static HBox selectorGroup(javafx.scene.Node... nodes) {
        HBox group = new HBox(Geometry.SPACING, nodes);
        group.setAlignment(Pos.CENTER_LEFT);
        return group;
    }
}
