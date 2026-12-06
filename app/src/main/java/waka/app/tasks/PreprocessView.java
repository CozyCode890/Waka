package waka.app.tasks;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import javafx.animation.PauseTransition;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableBooleanValue;
import javafx.collections.FXCollections;
import javafx.event.EventHandler;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import waka.app.Geometry;
import waka.app.shell.ExplorerTask;
import waka.app.workspace.DatasetSession;
import waka.core.data.AttributeHistogram;
import waka.core.data.AttributeSummary;
import waka.core.data.AttributeType;
import waka.core.data.DatasetSummary;
import waka.core.data.DatasetTableModel;
import waka.core.engine.RunProgress;
import waka.core.engine.RunRequest;
import waka.core.engine.RunResult;
import waka.core.engine.WekaEngine;
import waka.core.i18n.Strings;
import waka.core.options.SchemeDescriptor;

/**
 * Explorer Preprocess view showing a 26px row-based attribute table, selected attribute statistics,
 * a stacked {@link HistogramCanvas}, class attribute selector, attribute removal, and a throttled
 * virtualized Data Preview table.
 */
public final class PreprocessView implements TaskView {

    private static final int DEFAULT_HISTOGRAM_BINS = 10;
    private static final int WIDE_PREVIEW_COLUMN_THRESHOLD = 200;
    private static final double DRAG_THROTTLE_MILLIS = 50.0;
    private static final double PREVIEW_COLUMN_WIDTH = 96.0;
    private static final int MAX_NOMINAL_LINES = 8;

    private final WekaEngine engine;
    private final Consumer<int[]> onRemoveAttributes;

    private final VBox root = new VBox();
    private final Label relationLabel = new Label();
    private final Label dimsLabel = new Label();
    private final ComboBox<String> classAttributeCombo = new ComboBox<>();
    private final Button removeSelectedButton = new Button(Strings.get("preprocess.removeSelected"));
    private final ToggleButton dataPreviewToggle = new ToggleButton(Strings.get("preprocess.dataPreview"));

    private final TableView<AttributeSummary> attributeTable = new TableView<>();
    private final HistogramCanvas histogramCanvas = new HistogramCanvas();

    private final Label selectedAttrNameLabel = new Label();
    private final Label selectedAttrEmptyLabel = new Label(Strings.get("preprocess.noAttributeSelected"));
    private final GridPane statsGrid = new GridPane();
    private final Label statTypeValue = new Label();
    private final Label statMissingValue = new Label();
    private final Label statDistinctValue = new Label();
    private final Label statUniqueValue = new Label();
    private final Label statMinTitle = new Label(Strings.get("preprocess.stat.min"));
    private final Label statMinValue = new Label();
    private final Label statMaxTitle = new Label(Strings.get("preprocess.stat.max"));
    private final Label statMaxValue = new Label();
    private final Label statMeanTitle = new Label(Strings.get("preprocess.stat.mean"));
    private final Label statMeanValue = new Label();
    private final Label statStdDevTitle = new Label(Strings.get("preprocess.stat.stdDev"));
    private final Label statStdDevValue = new Label();
    private final Label nominalHeaderLabel = new Label(Strings.get("preprocess.stat.labels"));
    private final VBox nominalSummaryBox = new VBox(2);

    private final HBox attributesSplit = new HBox();
    private final VBox dataPreviewCard = new VBox();
    private final TableView<Integer> dataPreviewTable = new TableView<>();
    private final StackPane bodyStack = new StackPane();

    private final Set<Integer> checkedIndices = new LinkedHashSet<>();
    private final PauseTransition dragThrottleTimer =
            new PauseTransition(Duration.millis(DRAG_THROTTLE_MILLIS));
    private final AtomicLong previewThrottleRefreshCount = new AtomicLong(0);

    private DatasetSession currentSession;
    private DatasetSummary currentSummary;
    private DatasetTableModel currentTableModel;
    private String builtPreviewFingerprint;
    private boolean syncingControls;

    private ScrollBar attachedVerticalScrollBar;
    private EventHandler<MouseEvent> scrollDragPressFilter;
    private EventHandler<MouseEvent> scrollDragReleaseFilter;
    private ChangeListener<Number> scrollValueListener;
    private boolean widePreviewThrottled;
    private boolean draggingWidePreview;
    private boolean dragTimerArmed;
    private boolean pendingWideScrollRefresh;
    private boolean flushingWideThrottle;

    public PreprocessView(
            WekaEngine engine,
            ObservableBooleanValue darkTheme,
            Consumer<int[]> onRemoveAttributes) {
        this.engine = Objects.requireNonNull(engine, "engine");
        Objects.requireNonNull(darkTheme, "darkTheme");
        this.onRemoveAttributes = Objects.requireNonNull(onRemoveAttributes, "onRemoveAttributes");

        histogramCanvas.setDarkTheme(darkTheme.get());
        darkTheme.addListener((obs, wasDark, isDark) -> histogramCanvas.setDarkTheme(isDark));

        buildLayout();
        configureAttributeTable();
        configureDataPreviewTable();
        configureInteractions();
        clearView();
    }

    @Override
    public ExplorerTask task() {
        return ExplorerTask.PREPROCESS;
    }

    @Override
    public Region region() {
        return root;
    }

    @Override
    public void bindSession(DatasetSession session) {
        this.currentSession = session;
        if (session == null) {
            clearView();
            return;
        }
        onDatasetUpdated(session.summary());
    }

    @Override
    public void onDatasetUpdated(DatasetSummary summary) {
        Objects.requireNonNull(summary, "summary");
        int previouslySelectedAttr = attributeTable.getSelectionModel().getSelectedItem() != null
                ? attributeTable.getSelectionModel().getSelectedItem().index()
                : 0;

        this.currentSummary = summary;
        this.currentTableModel = null;
        this.builtPreviewFingerprint = null;
        checkedIndices.clear();

        syncingControls = true;
        try {
            relationLabel.setText(summary.displayName());
            dimsLabel.setText(Strings.format(
                    "preprocess.dims",
                    Integer.toString(summary.numInstances()),
                    Integer.toString(summary.numAttributes())));

            List<String> classItems = new ArrayList<>(summary.attributes().size() + 1);
            classItems.add(Strings.get("preprocess.class.none"));
            for (AttributeSummary attr : summary.attributes()) {
                classItems.add(attr.name());
            }
            classAttributeCombo.setItems(FXCollections.observableArrayList(classItems));
            int comboIndex = summary.classIndex() >= 0 && summary.classIndex() < summary.attributes().size()
                    ? summary.classIndex() + 1
                    : 0;
            classAttributeCombo.getSelectionModel().select(comboIndex);
            classAttributeCombo.setDisable(summary.attributes().isEmpty());

            attributeTable.setItems(FXCollections.observableArrayList(summary.attributes()));
            attributeTable.refresh();

            if (!summary.attributes().isEmpty()) {
                int targetAttrIndex = Math.max(
                        0, Math.min(previouslySelectedAttr, summary.attributes().size() - 1));
                attributeTable.getSelectionModel().clearAndSelect(targetAttrIndex);
                showAttributeDetails(summary.attributes().get(targetAttrIndex));
            } else {
                showAttributeDetails(null);
            }
        } finally {
            syncingControls = false;
        }

        if (dataPreviewToggle.isSelected()) {
            rebuildDataPreview();
        } else {
            clearPreviewTableContent();
        }
        refreshRemoveButtonState();
    }

    @Override
    public void onRunStarted(String runId) {
        // Preprocessing uses WekaEngine filter and attribute removal methods directly.
    }

    @Override
    public void onRunProgress(RunProgress progress) {
        // Preprocessing filter operations complete asynchronously via CompletableFuture.
    }

    @Override
    public void onRunCompleted(RunResult result) {
        // Preprocessing has no separate RunResult output pane.
    }

    @Override
    public Optional<RunRequest> buildRunRequest(
            DatasetSession session, SchemeDescriptor scheme, String optionString) {
        return Optional.empty();
    }

    /** The 26px-row table listing one row per dataset attribute (max 6 columns). */
    public TableView<AttributeSummary> attributeTable() {
        return attributeTable;
    }

    /** The stacked histogram canvas for the currently selected attribute. */
    public HistogramCanvas histogramCanvas() {
        return histogramCanvas;
    }

    /** Combo box selecting the active class attribute (or No class). */
    public ComboBox<String> classAttributeCombo() {
        return classAttributeCombo;
    }

    /** Button removing all checked or selected attributes without a confirmation dialog. */
    public Button removeSelectedButton() {
        return removeSelectedButton;
    }

    /** Toggle switching between the attribute inspector and the virtualized Data Preview grid. */
    public ToggleButton dataPreviewToggle() {
        return dataPreviewToggle;
    }

    /** Virtualized {@code TableView<Integer>} displaying dataset cell values by row index. */
    public TableView<Integer> dataPreviewTable() {
        return dataPreviewTable;
    }

    /** Checks and selects the given 0-based attribute indices in {@link #attributeTable()}. */
    public void selectAttributeIndices(int... indices) {
        checkedIndices.clear();
        attributeTable.getSelectionModel().clearSelection();
        if (currentSummary != null && indices != null) {
            int count = currentSummary.attributes().size();
            int lastValid = -1;
            for (int index : indices) {
                if (index >= 0 && index < count) {
                    checkedIndices.add(index);
                    attributeTable.getSelectionModel().select(index);
                    lastValid = index;
                }
            }
            if (lastValid >= 0) {
                showAttributeDetails(currentSummary.attributes().get(lastValid));
            }
        }
        attributeTable.refresh();
        refreshRemoveButtonState();
    }

    /** Number of coalesced/throttled viewport refreshes executed during wide-table dragging. */
    public long previewThrottleRefreshCount() {
        return previewThrottleRefreshCount.get();
    }

    private void buildLayout() {
        relationLabel.getStyleClass().addAll("waka-body-small", "waka-preprocess-relation");
        dimsLabel.getStyleClass().addAll("waka-caption", "waka-preprocess-dims");
        VBox titleMeta = new VBox(2, relationLabel, dimsLabel);

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);

        Label classLabel = new Label(Strings.get("preprocess.classLabel"));
        classLabel.getStyleClass().addAll("waka-caption", "waka-preprocess-class-label");
        classAttributeCombo.getStyleClass().add("waka-option-combo");
        classAttributeCombo.setPrefWidth(180);
        classAttributeCombo.setAccessibleText(Strings.get("preprocess.classLabel"));

        removeSelectedButton.getStyleClass().addAll("waka-toolbar-button", "waka-preprocess-remove-btn");
        removeSelectedButton.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        removeSelectedButton.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        removeSelectedButton.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);

        dataPreviewToggle.getStyleClass().addAll("waka-settings-toggle", "waka-preprocess-preview-toggle");
        dataPreviewToggle.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        dataPreviewToggle.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        dataPreviewToggle.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);

        HBox headerRow = new HBox(
                Geometry.SPACING * 2,
                titleMeta,
                headerSpacer,
                classLabel,
                classAttributeCombo,
                removeSelectedButton,
                dataPreviewToggle);
        headerRow.getStyleClass().add("waka-preprocess-header");
        headerRow.setAlignment(Pos.CENTER_LEFT);

        Label attrTitle = new Label(Strings.get("preprocess.attributesTitle"));
        attrTitle.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        VBox.setVgrow(attributeTable, Priority.ALWAYS);
        VBox attributesCard = new VBox(Geometry.SPACING * 2, attrTitle, attributeTable);
        attributesCard.getStyleClass().add("waka-preprocess-card");
        HBox.setHgrow(attributesCard, Priority.ALWAYS);
        attributesCard.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);

        VBox inspectorCard = buildInspectorCard();
        attributesSplit.getStyleClass().add("waka-preprocess-split");
        attributesSplit.setSpacing(Geometry.SPACING * 3);
        attributesSplit.getChildren().setAll(attributesCard, inspectorCard);

        Label previewTitle = new Label(Strings.get("preprocess.previewTitle"));
        previewTitle.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");
        VBox.setVgrow(dataPreviewTable, Priority.ALWAYS);
        dataPreviewCard.getStyleClass().add("waka-preprocess-card");
        dataPreviewCard.setSpacing(Geometry.SPACING * 2);
        dataPreviewCard.getChildren().setAll(previewTitle, dataPreviewTable);
        dataPreviewCard.setVisible(false);
        dataPreviewCard.setManaged(false);

        bodyStack.getStyleClass().add("waka-preprocess-body");
        bodyStack.getChildren().setAll(attributesSplit, dataPreviewCard);
        VBox.setVgrow(bodyStack, Priority.ALWAYS);

        root.getStyleClass().add("waka-preprocess");
        root.setSpacing(Geometry.SPACING * 3);
        root.getChildren().setAll(headerRow, bodyStack);
    }

    private VBox buildInspectorCard() {
        Label inspectorTitle = new Label(Strings.get("preprocess.selectedAttributeTitle"));
        inspectorTitle.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        selectedAttrNameLabel.getStyleClass().addAll("waka-body-small", "waka-selected-attr-name");
        selectedAttrEmptyLabel.getStyleClass().addAll("waka-caption", "waka-preprocess-empty-stats");
        selectedAttrEmptyLabel.setWrapText(true);

        statsGrid.getStyleClass().add("waka-preprocess-stats-grid");
        statsGrid.setHgap(Geometry.SPACING * 3);
        statsGrid.setVgap(Geometry.SPACING);
        ColumnConstraints keyCol = new ColumnConstraints();
        keyCol.setMinWidth(76);
        ColumnConstraints valueCol = new ColumnConstraints();
        valueCol.setHgrow(Priority.ALWAYS);
        statsGrid.getColumnConstraints().setAll(keyCol, valueCol);

        statTypeValue.getStyleClass().addAll("waka-caption", "waka-stat-value", "waka-stat-type");
        statMissingValue.getStyleClass().addAll("waka-caption", "waka-stat-value", "waka-stat-missing");
        statDistinctValue.getStyleClass().addAll("waka-caption", "waka-stat-value", "waka-stat-distinct");
        statUniqueValue.getStyleClass().addAll("waka-caption", "waka-stat-value", "waka-stat-unique");
        statMinValue.getStyleClass().addAll("waka-caption", "waka-stat-value", "waka-stat-min");
        statMaxValue.getStyleClass().addAll("waka-caption", "waka-stat-value", "waka-stat-max");
        statMeanValue.getStyleClass().addAll("waka-caption", "waka-stat-value", "waka-stat-mean");
        statStdDevValue.getStyleClass().addAll("waka-caption", "waka-stat-value", "waka-stat-stddev");

        addStatRow(0, new Label(Strings.get("preprocess.stat.type")), statTypeValue);
        addStatRow(1, new Label(Strings.get("preprocess.stat.missing")), statMissingValue);
        addStatRow(2, new Label(Strings.get("preprocess.stat.distinct")), statDistinctValue);
        addStatRow(3, new Label(Strings.get("preprocess.stat.unique")), statUniqueValue);
        addStatRow(4, statMinTitle, statMinValue);
        addStatRow(5, statMaxTitle, statMaxValue);
        addStatRow(6, statMeanTitle, statMeanValue);
        addStatRow(7, statStdDevTitle, statStdDevValue);

        nominalHeaderLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");
        nominalSummaryBox.getStyleClass().add("waka-stat-nominal");

        Region divider = new Region();
        divider.getStyleClass().add("waka-divider");
        divider.setMinHeight(1);
        divider.setPrefHeight(1);
        divider.setMaxHeight(1);
        divider.setMaxWidth(Double.MAX_VALUE);

        Label histTitle = new Label(Strings.get("preprocess.histogramTitle"));
        histTitle.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        VBox.setVgrow(histogramCanvas.region(), Priority.ALWAYS);

        VBox card = new VBox(
                Geometry.SPACING * 2,
                inspectorTitle,
                selectedAttrNameLabel,
                selectedAttrEmptyLabel,
                statsGrid,
                nominalHeaderLabel,
                nominalSummaryBox,
                divider,
                histTitle,
                histogramCanvas.region());
        card.getStyleClass().add("waka-preprocess-card");
        card.setMinWidth(300);
        card.setPrefWidth(380);
        card.setMaxWidth(460);
        card.setMaxHeight(Double.MAX_VALUE);
        return card;
    }

    private void addStatRow(int row, Label keyLabel, Label valueLabel) {
        keyLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");
        statsGrid.add(keyLabel, 0, row);
        statsGrid.add(valueLabel, 1, row);
    }

    private void configureAttributeTable() {
        attributeTable.getStyleClass().add("waka-attr-table");
        attributeTable.setFixedCellSize(Geometry.ROW_HEIGHT);
        attributeTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        attributeTable.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);

        TableColumn<AttributeSummary, Boolean> selectCol =
                new TableColumn<>(Strings.get("preprocess.col.select"));
        selectCol.setPrefWidth(40);
        selectCol.setMinWidth(36);
        selectCol.setMaxWidth(44);
        selectCol.setResizable(false);
        selectCol.setSortable(false);
        selectCol.setCellValueFactory(cell ->
                new ReadOnlyObjectWrapper<>(checkedIndices.contains(cell.getValue().index())));
        selectCol.setCellFactory(col -> new AttributeSelectCell());

        TableColumn<AttributeSummary, Integer> numberCol =
                new TableColumn<>(Strings.get("preprocess.col.number"));
        numberCol.setPrefWidth(48);
        numberCol.setSortable(false);
        numberCol.setCellValueFactory(cell ->
                new ReadOnlyObjectWrapper<>(cell.getValue().index() + 1));

        TableColumn<AttributeSummary, String> nameCol =
                new TableColumn<>(Strings.get("preprocess.col.name"));
        nameCol.setPrefWidth(180);
        nameCol.setSortable(false);
        nameCol.setCellValueFactory(cell ->
                new ReadOnlyStringWrapper(cell.getValue().name()));

        TableColumn<AttributeSummary, String> typeCol =
                new TableColumn<>(Strings.get("preprocess.col.type"));
        typeCol.setPrefWidth(92);
        typeCol.setSortable(false);
        typeCol.setCellValueFactory(cell ->
                new ReadOnlyStringWrapper(formatAttributeType(cell.getValue().type())));

        TableColumn<AttributeSummary, String> missingCol =
                new TableColumn<>(Strings.get("preprocess.col.missing"));
        missingCol.setPrefWidth(92);
        missingCol.setSortable(false);
        missingCol.setCellValueFactory(cell ->
                new ReadOnlyStringWrapper(formatMissing(cell.getValue())));

        TableColumn<AttributeSummary, Integer> distinctCol =
                new TableColumn<>(Strings.get("preprocess.col.distinct"));
        distinctCol.setPrefWidth(76);
        distinctCol.setSortable(false);
        distinctCol.setCellValueFactory(cell ->
                new ReadOnlyObjectWrapper<>(cell.getValue().distinctCount()));

        attributeTable.getColumns().setAll(
                List.of(selectCol, numberCol, nameCol, typeCol, missingCol, distinctCol));

        attributeTable.getSelectionModel().selectedItemProperty().addListener((obs, oldAttr, newAttr) -> {
            if (!syncingControls) {
                showAttributeDetails(newAttr);
                refreshRemoveButtonState();
            }
        });
    }

    private void configureDataPreviewTable() {
        dataPreviewTable.getStyleClass().add("waka-preview-table");
        dataPreviewTable.setFixedCellSize(Geometry.ROW_HEIGHT);
        dataPreviewTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

        dragThrottleTimer.setOnFinished(event -> {
            dragTimerArmed = false;
            if (pendingWideScrollRefresh) {
                flushWidePreviewRefresh();
            }
        });

        dataPreviewTable.skinProperty().addListener((obs, oldSkin, newSkin) ->
                attachVerticalScrollThrottle());
        dataPreviewTable.needsLayoutProperty().addListener((obs, wasNeeded, isNeeded) -> {
            if (attachedVerticalScrollBar == null && dataPreviewToggle.isSelected()) {
                attachVerticalScrollThrottle();
            }
        });
    }

    private void configureInteractions() {
        classAttributeCombo.getSelectionModel().selectedIndexProperty().addListener(
                (obs, oldIdx, newIdx) -> {
                    if (syncingControls || currentSession == null || currentSummary == null
                            || newIdx == null) {
                        return;
                    }
                    int targetClassIndex = newIdx.intValue() - 1;
                    if (targetClassIndex < -1 || targetClassIndex >= currentSummary.numAttributes()) {
                        return;
                    }
                    if (targetClassIndex != currentSummary.classIndex()) {
                        DatasetSummary updated = engine.setClassIndex(
                                currentSession.datasetId(), targetClassIndex);
                        currentSession.setSummary(updated);
                        this.currentSummary = updated;
                        this.currentTableModel = null;
                        this.builtPreviewFingerprint = null;
                        AttributeSummary selectedAttr =
                                attributeTable.getSelectionModel().getSelectedItem();
                        if (selectedAttr != null
                                && selectedAttr.index() >= 0
                                && selectedAttr.index() < updated.attributes().size()) {
                            showAttributeDetails(updated.attributes().get(selectedAttr.index()));
                        } else if (!updated.attributes().isEmpty()) {
                            showAttributeDetails(updated.attributes().getFirst());
                        }
                    }
                });

        removeSelectedButton.setOnAction(event -> {
            int[] targets = targetRemovalIndices();
            if (currentSummary != null && targets.length > 0
                    && targets.length < currentSummary.numAttributes()) {
                onRemoveAttributes.accept(targets);
            }
        });

        dataPreviewToggle.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
            attributesSplit.setVisible(!isSelected);
            attributesSplit.setManaged(!isSelected);
            dataPreviewCard.setVisible(isSelected);
            dataPreviewCard.setManaged(isSelected);
            if (isSelected && currentSession != null && currentSummary != null) {
                String fp = currentSummary.fingerprint();
                if (!fp.equals(builtPreviewFingerprint)) {
                    rebuildDataPreview();
                }
            }
        });
    }

    private void showAttributeDetails(AttributeSummary attr) {
        if (attr == null || currentSession == null) {
            selectedAttrNameLabel.setText("");
            selectedAttrEmptyLabel.setVisible(true);
            selectedAttrEmptyLabel.setManaged(true);
            statsGrid.setVisible(false);
            statsGrid.setManaged(false);
            setNumericStatRowsVisible(false);
            nominalHeaderLabel.setVisible(false);
            nominalHeaderLabel.setManaged(false);
            nominalSummaryBox.setVisible(false);
            nominalSummaryBox.setManaged(false);
            nominalSummaryBox.getChildren().clear();
            histogramCanvas.setHistogram(null);
            return;
        }

        selectedAttrNameLabel.setText(attr.name());
        selectedAttrEmptyLabel.setVisible(false);
        selectedAttrEmptyLabel.setManaged(false);
        statsGrid.setVisible(true);
        statsGrid.setManaged(true);

        statTypeValue.setText(formatAttributeType(attr.type()));
        statMissingValue.setText(formatMissing(attr));
        statDistinctValue.setText(Integer.toString(attr.distinctCount()));
        statUniqueValue.setText(Integer.toString(attr.uniqueCount()));

        boolean numeric = attr.type() == AttributeType.NUMERIC;
        setNumericStatRowsVisible(numeric);
        if (numeric) {
            statMinValue.setText(formatNumber(attr.min()));
            statMaxValue.setText(formatNumber(attr.max()));
            statMeanValue.setText(formatNumber(attr.mean()));
            statStdDevValue.setText(formatNumber(attr.stdDev()));
        }

        boolean nominal = attr.type() == AttributeType.NOMINAL && !attr.nominalLabels().isEmpty();
        nominalHeaderLabel.setVisible(nominal);
        nominalHeaderLabel.setManaged(nominal);
        nominalSummaryBox.setVisible(nominal);
        nominalSummaryBox.setManaged(nominal);
        nominalSummaryBox.getChildren().clear();
        if (nominal) {
            int limit = Math.min(MAX_NOMINAL_LINES, attr.nominalLabels().size());
            int[] counts = attr.nominalCounts();
            for (int i = 0; i < limit; i++) {
                int count = i < counts.length ? counts[i] : 0;
                Label row = new Label(Strings.format(
                        "preprocess.stat.nominalItem", attr.nominalLabels().get(i), count));
                row.getStyleClass().addAll("waka-caption", "waka-stat-value");
                nominalSummaryBox.getChildren().add(row);
            }
        }

        AttributeHistogram histogram = engine.attributeHistogram(
                currentSession.datasetId(), attr.index(), DEFAULT_HISTOGRAM_BINS);
        histogramCanvas.setHistogram(histogram);
    }

    private void setNumericStatRowsVisible(boolean visible) {
        statMinTitle.setVisible(visible);
        statMinTitle.setManaged(visible);
        statMinValue.setVisible(visible);
        statMinValue.setManaged(visible);
        statMaxTitle.setVisible(visible);
        statMaxTitle.setManaged(visible);
        statMaxValue.setVisible(visible);
        statMaxValue.setManaged(visible);
        statMeanTitle.setVisible(visible);
        statMeanTitle.setManaged(visible);
        statMeanValue.setVisible(visible);
        statMeanValue.setManaged(visible);
        statStdDevTitle.setVisible(visible);
        statStdDevTitle.setManaged(visible);
        statStdDevValue.setVisible(visible);
        statStdDevValue.setManaged(visible);
    }

    private void rebuildDataPreview() {
        if (currentSession == null || currentSummary == null) {
            clearPreviewTableContent();
            return;
        }
        DatasetTableModel model = engine.tableModel(currentSession.datasetId());
        this.currentTableModel = model;
        this.builtPreviewFingerprint = currentSummary.fingerprint();

        resetThrottleState();
        int colCount = model.columnCount();
        this.widePreviewThrottled = colCount > WIDE_PREVIEW_COLUMN_THRESHOLD;

        List<TableColumn<Integer, String>> columns = new ArrayList<>(colCount);
        for (int c = 0; c < colCount; c++) {
            final int colIndex = c;
            TableColumn<Integer, String> column = new TableColumn<>(model.columnName(colIndex));
            column.setPrefWidth(PREVIEW_COLUMN_WIDTH);
            column.setSortable(false);
            column.setCellValueFactory(cell -> {
                if (widePreviewThrottled && draggingWidePreview && !flushingWideThrottle) {
                    return new ReadOnlyStringWrapper("");
                }
                Integer rowIndex = cell.getValue();
                if (rowIndex == null || currentTableModel == null
                        || rowIndex < 0 || rowIndex >= currentTableModel.rowCount()
                        || colIndex >= currentTableModel.columnCount()) {
                    return new ReadOnlyStringWrapper("");
                }
                return new ReadOnlyStringWrapper(currentTableModel.cellText(rowIndex, colIndex));
            });
            columns.add(column);
        }

        dataPreviewTable.getColumns().setAll(columns);
        int rowCount = model.rowCount();
        dataPreviewTable.setItems(FXCollections.observableList(new AbstractList<>() {
            @Override
            public Integer get(int index) {
                return index;
            }

            @Override
            public int size() {
                return rowCount;
            }
        }));
        attachVerticalScrollThrottle();
    }

    private void clearPreviewTableContent() {
        resetThrottleState();
        currentTableModel = null;
        builtPreviewFingerprint = null;
        dataPreviewTable.getColumns().clear();
        dataPreviewTable.setItems(FXCollections.emptyObservableList());
    }

    private void resetThrottleState() {
        dragThrottleTimer.stop();
        draggingWidePreview = false;
        dragTimerArmed = false;
        pendingWideScrollRefresh = false;
        flushingWideThrottle = false;
        previewThrottleRefreshCount.set(0);
    }

    private void attachVerticalScrollThrottle() {
        ScrollBar found = findVerticalScrollBar();
        if (found == null || found == attachedVerticalScrollBar) {
            return;
        }
        detachVerticalScrollThrottle();

        attachedVerticalScrollBar = found;
        scrollDragPressFilter = event -> {
            if (widePreviewThrottled) {
                draggingWidePreview = true;
            }
        };
        scrollDragReleaseFilter = event -> {
            draggingWidePreview = false;
            dragThrottleTimer.stop();
            dragTimerArmed = false;
            if (widePreviewThrottled) {
                // Cells may have been left blank mid-drag; always show real values on release.
                flushWidePreviewRefresh();
            }
        };
        scrollValueListener = (obs, oldVal, newVal) -> {
            if (!widePreviewThrottled || !draggingWidePreview || flushingWideThrottle) {
                return;
            }
            pendingWideScrollRefresh = true;
            if (!dragTimerArmed) {
                dragTimerArmed = true;
                dragThrottleTimer.playFromStart();
            }
        };
        attachedVerticalScrollBar.addEventFilter(MouseEvent.MOUSE_PRESSED, scrollDragPressFilter);
        attachedVerticalScrollBar.addEventFilter(MouseEvent.MOUSE_RELEASED, scrollDragReleaseFilter);
        attachedVerticalScrollBar.valueProperty().addListener(scrollValueListener);
    }

    private void detachVerticalScrollThrottle() {
        if (attachedVerticalScrollBar != null) {
            if (scrollDragPressFilter != null) {
                attachedVerticalScrollBar.removeEventFilter(
                        MouseEvent.MOUSE_PRESSED, scrollDragPressFilter);
            }
            if (scrollDragReleaseFilter != null) {
                attachedVerticalScrollBar.removeEventFilter(
                        MouseEvent.MOUSE_RELEASED, scrollDragReleaseFilter);
            }
            if (scrollValueListener != null) {
                attachedVerticalScrollBar.valueProperty().removeListener(scrollValueListener);
            }
            attachedVerticalScrollBar = null;
        }
    }

    private ScrollBar findVerticalScrollBar() {
        for (Node node : dataPreviewTable.lookupAll(".scroll-bar")) {
            if (node instanceof ScrollBar bar && bar.getOrientation() == Orientation.VERTICAL) {
                return bar;
            }
        }
        return null;
    }

    private void flushWidePreviewRefresh() {
        pendingWideScrollRefresh = false;
        flushingWideThrottle = true;
        // refresh() only marks cells dirty; they are re-filled in the next layout pass.
        // Keep real values switched on until that pass has run, then go back to cheap cells.
        dataPreviewTable.refresh();
        javafx.scene.Scene scene = dataPreviewTable.getScene();
        if (scene == null) {
            flushingWideThrottle = false;
        } else {
            Runnable[] once = new Runnable[1];
            once[0] = () -> {
                flushingWideThrottle = false;
                scene.removePostLayoutPulseListener(once[0]);
            };
            scene.addPostLayoutPulseListener(once[0]);
        }
        previewThrottleRefreshCount.incrementAndGet();
    }

    private void clearView() {
        currentSummary = null;
        checkedIndices.clear();
        relationLabel.setText("");
        dimsLabel.setText("");
        syncingControls = true;
        try {
            classAttributeCombo.setItems(FXCollections.emptyObservableList());
            classAttributeCombo.setDisable(true);
            attributeTable.setItems(FXCollections.emptyObservableList());
            showAttributeDetails(null);
        } finally {
            syncingControls = false;
        }
        clearPreviewTableContent();
        if (dataPreviewToggle.isSelected()) {
            dataPreviewToggle.setSelected(false);
        }
        refreshRemoveButtonState();
    }

    private void setIndexChecked(int attrIndex, boolean checked) {
        if (checked) {
            checkedIndices.add(attrIndex);
        } else {
            checkedIndices.remove(attrIndex);
        }
        refreshRemoveButtonState();
    }

    private int[] targetRemovalIndices() {
        if (!checkedIndices.isEmpty()) {
            return checkedIndices.stream().mapToInt(Integer::intValue).sorted().toArray();
        }
        AttributeSummary selected = attributeTable.getSelectionModel().getSelectedItem();
        return selected != null ? new int[] { selected.index() } : new int[0];
    }

    private void refreshRemoveButtonState() {
        int[] targets = targetRemovalIndices();
        boolean disabled = currentSummary == null
                || targets.length == 0
                || targets.length >= currentSummary.numAttributes();
        removeSelectedButton.setDisable(disabled);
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

    private static String formatMissing(AttributeSummary attr) {
        String pct = String.format(Locale.ROOT, "%.1f", attr.missingPercent());
        return Strings.format("preprocess.missingValue", Integer.toString(attr.missingCount()), pct);
    }

    private static String formatNumber(double value) {
        if (!Double.isFinite(value)) {
            return Strings.get("preprocess.stat.na");
        }
        DecimalFormat format = new DecimalFormat("0.####", DecimalFormatSymbols.getInstance(Locale.ROOT));
        return format.format(value);
    }

    private final class AttributeSelectCell extends TableCell<AttributeSummary, Boolean> {

        private final CheckBox checkBox = new CheckBox();
        private boolean updating;

        private AttributeSelectCell() {
            checkBox.getStyleClass().add("waka-attr-checkbox");
            checkBox.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
                if (updating) {
                    return;
                }
                AttributeSummary row = getTableRow() != null ? getTableRow().getItem() : null;
                if (row != null) {
                    setIndexChecked(row.index(), Boolean.TRUE.equals(isSelected));
                }
            });
        }

        @Override
        protected void updateItem(Boolean item, boolean empty) {
            super.updateItem(item, empty);
            AttributeSummary row = getTableRow() != null ? getTableRow().getItem() : null;
            if (empty || row == null) {
                setGraphic(null);
                return;
            }
            updating = true;
            try {
                checkBox.setSelected(checkedIndices.contains(row.index()));
                checkBox.setAccessibleText(Strings.format("preprocess.selectAttribute", row.name()));
            } finally {
                updating = false;
            }
            setGraphic(checkBox);
            setAlignment(Pos.CENTER);
        }
    }
}
