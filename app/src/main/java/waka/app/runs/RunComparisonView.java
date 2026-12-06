package waka.app.runs;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import waka.app.Geometry;
import waka.app.shell.HostedPanel;
import waka.core.history.MetricDelta;
import waka.core.history.OptionDiff;
import waka.core.history.RunComparison;
import waka.core.history.RunRecord;
import waka.core.i18n.Strings;

/**
 * Side-by-side comparison view for two persisted runs, hosted inside
 * {@link waka.app.shell.HostedPanelHost} (Docked, Pop-out, or Document Tab).
 */
public final class RunComparisonView {

    private static final double VERBATIM_PREF_HEIGHT = 260;
    private static final double VERBATIM_MIN_HEIGHT = 160;
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private final ScrollPane scrollPane = new ScrollPane();
    private final VBox page = new VBox();
    private final HostedPanel hostedPanel;

    private final TextArea leftVerbatimArea = createVerbatimArea();
    private final TextArea rightVerbatimArea = createVerbatimArea();
    private final GridPane optionDiffGrid = new GridPane();
    private final GridPane metricDeltaGrid = new GridPane();

    private RunComparison currentComparison;

    public RunComparisonView() {
        page.getStyleClass().add("waka-compare-page");
        page.setMaxWidth(Double.MAX_VALUE);

        scrollPane.getStyleClass().add("waka-compare-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setContent(page);

        hostedPanel = new HostedPanel(
                "run-comparison",
                Strings.get("runs.compare.panelTitle"),
                scrollPane);

        showComparison(null);
    }

    /** The {@link HostedPanel} descriptor registered with {@link waka.app.shell.HostedPanelHost}. */
    public HostedPanel hostedPanel() {
        return hostedPanel;
    }

    /** The single root JavaFX node reparented across Docked, Pop-out, and Tab hosts. */
    public Region region() {
        return scrollPane;
    }

    /** Populates the comparison UI from {@code comparison}, or resets to the empty state when null. */
    public void showComparison(RunComparison comparison) {
        this.currentComparison = comparison;
        page.getChildren().clear();

        if (comparison == null) {
            leftVerbatimArea.clear();
            rightVerbatimArea.clear();
            optionDiffGrid.getChildren().clear();
            metricDeltaGrid.getChildren().clear();

            Label empty = new Label(Strings.get("runs.compare.empty"));
            empty.getStyleClass().addAll("waka-body-small", "waka-compare-empty");
            empty.setWrapText(true);
            page.getChildren().add(empty);
            return;
        }

        HBox summaryRow = new HBox(
                Geometry.SPACING * 3,
                buildSummaryCard(comparison.left(), "runs.compare.leftBadge", "waka-compare-badge-left"),
                buildSummaryCard(comparison.right(), "runs.compare.rightBadge", "waka-compare-badge-right"));
        summaryRow.setMaxWidth(Double.MAX_VALUE);

        HBox contextRow = buildContextBadges(comparison);
        VBox optionsSection = buildOptionDiffSection(comparison);
        VBox metricsSection = buildMetricDeltaSection(comparison);
        VBox verbatimSection = buildVerbatimSection(comparison);

        page.getChildren().setAll(
                summaryRow,
                contextRow,
                optionsSection,
                metricsSection,
                verbatimSection);
    }

    /** Returns the most recently displayed {@link RunComparison}, if any. */
    public Optional<RunComparison> currentComparison() {
        return Optional.ofNullable(currentComparison);
    }

    /** Read-only monospace {@link TextArea} showing the left run's verbatim output. */
    public TextArea leftVerbatimArea() {
        return leftVerbatimArea;
    }

    /** Read-only monospace {@link TextArea} showing the right run's verbatim output. */
    public TextArea rightVerbatimArea() {
        return rightVerbatimArea;
    }

    /** Grid displaying {@link OptionDiff} rows for the active comparison. */
    public GridPane optionDiffGrid() {
        return optionDiffGrid;
    }

    /** Grid displaying {@link MetricDelta} rows for the active comparison. */
    public GridPane metricDeltaGrid() {
        return metricDeltaGrid;
    }

    private VBox buildSummaryCard(RunRecord record, String badgeKey, String badgeStyleClass) {
        Label badge = new Label(Strings.get(badgeKey));
        badge.getStyleClass().addAll("waka-compare-badge", badgeStyleClass);

        String schemeLabel = record.schemeDisplayName().isBlank()
                ? record.schemeClassName()
                : record.schemeDisplayName();
        Label scheme = new Label(schemeLabel);
        scheme.getStyleClass().addAll("waka-body-small", "waka-run-item-scheme");

        HBox top = new HBox(Geometry.SPACING * 2, badge, scheme);
        top.setAlignment(Pos.CENTER_LEFT);

        String meta = Strings.format(
                "runs.meta",
                record.datasetName().isBlank() ? record.taskKind().name() : record.datasetName(),
                TIME_FORMAT.format(record.startedAt())
                        + " \u00B7 "
                        + Strings.format("runs.compare.duration", Long.toString(record.durationMillis())));
        Label metaLabel = new Label(meta);
        metaLabel.getStyleClass().addAll("waka-caption", "waka-run-item-meta");
        metaLabel.setWrapText(true);

        VBox card = new VBox(Geometry.SPACING, top, metaLabel);
        if (!record.evalSummary().isBlank()) {
            Label eval = new Label(record.evalSummary());
            eval.getStyleClass().addAll("waka-caption", "waka-run-item-summary");
            eval.setWrapText(true);
            card.getChildren().add(eval);
        }
        if (!record.canonicalOptionString().isBlank()) {
            Label options = new Label(record.canonicalOptionString());
            options.getStyleClass().addAll("waka-mono", "waka-run-item-options");
            options.setWrapText(true);
            card.getChildren().add(options);
        }

        card.getStyleClass().add("waka-compare-summary-card");
        card.setMinWidth(0);
        card.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(card, Priority.ALWAYS);
        return card;
    }

    private static HBox buildContextBadges(RunComparison comparison) {
        Label datasetBadge = new Label(comparison.sameDataset()
                ? Strings.get("runs.compare.sameDataset") : Strings.get("runs.compare.diffDataset"));
        datasetBadge.getStyleClass().addAll("waka-caption", "waka-compare-context-badge");
        if (!comparison.sameDataset()) {
            datasetBadge.getStyleClass().add("waka-compare-context-diff");
        }

        Label schemeBadge = new Label(comparison.sameScheme()
                ? Strings.get("runs.compare.sameScheme") : Strings.get("runs.compare.diffScheme"));
        schemeBadge.getStyleClass().addAll("waka-caption", "waka-compare-context-badge");
        if (!comparison.sameScheme()) {
            schemeBadge.getStyleClass().add("waka-compare-context-diff");
        }

        HBox row = new HBox(Geometry.SPACING * 2, datasetBadge, schemeBadge);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private VBox buildOptionDiffSection(RunComparison comparison) {
        Label header = new Label(Strings.get("runs.compare.optionsTitle"));
        header.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        VBox section = new VBox(Geometry.SPACING * 2, header);
        section.getStyleClass().add("waka-compare-section");

        optionDiffGrid.getChildren().clear();
        optionDiffGrid.getColumnConstraints().clear();

        if (comparison.optionDiffs().isEmpty()) {
            Label none = new Label(Strings.get("runs.compare.optionsEmpty"));
            none.getStyleClass().addAll("waka-caption", "waka-compare-grid-muted");
            section.getChildren().add(none);
            return section;
        }

        configureColumns(optionDiffGrid, 100, 1, 1);
        optionDiffGrid.setHgap(Geometry.SPACING * 3);
        optionDiffGrid.setVgap(Geometry.SPACING);

        addGridHeader(optionDiffGrid, 0, Strings.get("runs.compare.col.flag"));
        addGridHeader(optionDiffGrid, 1, Strings.get("runs.compare.col.left"));
        addGridHeader(optionDiffGrid, 2, Strings.get("runs.compare.col.right"));

        String unset = Strings.get("runs.compare.unset");
        for (int i = 0; i < comparison.optionDiffs().size(); i++) {
            OptionDiff diff = comparison.optionDiffs().get(i);
            int row = i + 1;
            addMonoGridCell(optionDiffGrid, 0, row, diff.flag(), false);
            addMonoGridCell(
                    optionDiffGrid,
                    1,
                    row,
                    diff.leftValue() == null ? unset : diff.leftValue(),
                    diff.leftValue() == null);
            addMonoGridCell(
                    optionDiffGrid,
                    2,
                    row,
                    diff.rightValue() == null ? unset : diff.rightValue(),
                    diff.rightValue() == null);
        }

        section.getChildren().add(optionDiffGrid);
        return section;
    }

    private VBox buildMetricDeltaSection(RunComparison comparison) {
        Label header = new Label(Strings.get("runs.compare.metricsTitle"));
        header.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        VBox section = new VBox(Geometry.SPACING * 2, header);
        section.getStyleClass().add("waka-compare-section");

        metricDeltaGrid.getChildren().clear();
        metricDeltaGrid.getColumnConstraints().clear();

        if (comparison.metricDeltas().isEmpty()) {
            Label none = new Label(Strings.get("runs.compare.metricsEmpty"));
            none.getStyleClass().addAll("waka-caption", "waka-compare-grid-muted");
            section.getChildren().add(none);
            return section;
        }

        configureColumns(metricDeltaGrid, 140, 1, 1, 1);
        metricDeltaGrid.setHgap(Geometry.SPACING * 3);
        metricDeltaGrid.setVgap(Geometry.SPACING);

        addGridHeader(metricDeltaGrid, 0, Strings.get("runs.compare.col.metric"));
        addGridHeader(metricDeltaGrid, 1, Strings.get("runs.compare.col.left"));
        addGridHeader(metricDeltaGrid, 2, Strings.get("runs.compare.col.right"));
        addGridHeader(metricDeltaGrid, 3, Strings.get("runs.compare.col.delta"));

        String unset = Strings.get("runs.compare.unset");
        for (int i = 0; i < comparison.metricDeltas().size(); i++) {
            MetricDelta metric = comparison.metricDeltas().get(i);
            int row = i + 1;
            Label nameCell = new Label(metric.metricKey());
            nameCell.getStyleClass().addAll("waka-caption", "waka-compare-grid-cell");
            metricDeltaGrid.add(nameCell, 0, row);

            addMonoGridCell(metricDeltaGrid, 1, row, formatMetric(metric.leftValue(), unset),
                    metric.leftValue() == null);
            addMonoGridCell(metricDeltaGrid, 2, row, formatMetric(metric.rightValue(), unset),
                    metric.rightValue() == null);

            Label deltaCell = new Label(formatDelta(metric.delta(), unset));
            deltaCell.getStyleClass().addAll("waka-mono", "waka-compare-grid-cell");
            if (metric.delta() != null) {
                if (metric.delta() > 0.0) {
                    deltaCell.getStyleClass().add("waka-compare-delta-pos");
                } else if (metric.delta() < 0.0) {
                    deltaCell.getStyleClass().add("waka-compare-delta-neg");
                } else {
                    deltaCell.getStyleClass().add("waka-compare-delta-zero");
                }
            } else {
                deltaCell.getStyleClass().add("waka-compare-grid-muted");
            }
            metricDeltaGrid.add(deltaCell, 3, row);
        }

        section.getChildren().add(metricDeltaGrid);
        return section;
    }

    private VBox buildVerbatimSection(RunComparison comparison) {
        Label header = new Label(Strings.get("runs.compare.verbatimTitle"));
        header.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        leftVerbatimArea.setText(comparison.leftVerbatim());
        rightVerbatimArea.setText(comparison.rightVerbatim());

        Label leftTitle = new Label(Strings.get("runs.compare.leftBadge"));
        leftTitle.getStyleClass().addAll("waka-caption", "waka-compare-verbatim-title");

        Label rightTitle = new Label(Strings.get("runs.compare.rightBadge"));
        rightTitle.getStyleClass().addAll("waka-caption", "waka-compare-verbatim-title");

        VBox leftCol = new VBox(Geometry.SPACING, leftTitle, leftVerbatimArea);
        leftCol.setMinWidth(0);
        HBox.setHgrow(leftCol, Priority.ALWAYS);

        VBox rightCol = new VBox(Geometry.SPACING, rightTitle, rightVerbatimArea);
        rightCol.setMinWidth(0);
        HBox.setHgrow(rightCol, Priority.ALWAYS);

        HBox split = new HBox(Geometry.SPACING * 3, leftCol, rightCol);
        split.setMaxWidth(Double.MAX_VALUE);

        VBox section = new VBox(Geometry.SPACING * 2, header, split);
        section.getStyleClass().add("waka-compare-section");
        return section;
    }

    private static void configureColumns(GridPane grid, double firstMinWidth, int... growWeights) {
        ColumnConstraints first = new ColumnConstraints();
        first.setMinWidth(firstMinWidth);
        grid.getColumnConstraints().add(first);
        for (int ignored : growWeights) {
            ColumnConstraints col = new ColumnConstraints();
            col.setMinWidth(0);
            col.setHgrow(Priority.ALWAYS);
            grid.getColumnConstraints().add(col);
        }
    }

    private static void addGridHeader(GridPane grid, int col, String text) {
        Label label = new Label(text);
        label.getStyleClass().addAll("waka-caption", "waka-compare-grid-header");
        grid.add(label, col, 0);
    }

    private static void addMonoGridCell(
            GridPane grid, int col, int row, String text, boolean muted) {
        Label cell = new Label(text);
        cell.getStyleClass().addAll("waka-mono", "waka-compare-grid-cell");
        if (muted) {
            cell.getStyleClass().add("waka-compare-grid-muted");
        }
        cell.setWrapText(true);
        grid.add(cell, col, row);
    }

    private static String formatMetric(Double value, String unset) {
        if (value == null || !Double.isFinite(value)) {
            return unset;
        }
        if (Math.rint(value) == value && Math.abs(value) < 1e9) {
            return Long.toString(Math.round(value));
        }
        return String.format(Locale.ROOT, "%.4f", value);
    }

    private static String formatDelta(Double delta, String unset) {
        if (delta == null || !Double.isFinite(delta)) {
            return unset;
        }
        if (delta == 0.0) {
            return "0.0000";
        }
        return String.format(Locale.ROOT, "%+.4f", delta);
    }

    private static TextArea createVerbatimArea() {
        TextArea area = new TextArea();
        area.setEditable(false);
        area.setWrapText(false);
        area.getStyleClass().addAll("waka-mono", "waka-run-output-area");
        area.setMinHeight(VERBATIM_MIN_HEIGHT);
        area.setPrefHeight(VERBATIM_PREF_HEIGHT);
        area.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        return area;
    }
}
