package waka.app.runs;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;

import waka.app.Geometry;
import waka.core.history.RunHistoryStore;
import waka.core.history.RunRecord;
import waka.core.i18n.Strings;

/**
 * Side panel content for {@link waka.app.shell.RailMode#RUNS}, listing persisted runs with text and
 * dataset filtering, two-run selection for comparison, and non-modal deletion backed by Undo.
 */
public final class RunsSideView {

    private static final double DELETE_BUTTON_SIZE = 24;
    private static final DateTimeFormatter RUN_TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final RunHistoryStore store;
    private final Consumer<RunRecord> onInspectRun;
    private final BiConsumer<RunRecord, RunRecord> onCompareRuns;
    private final BiConsumer<RunRecord, String> onDeletedForUndo;

    private final VBox root = new VBox();
    private final TextField filterField = new TextField();
    private final Label compareHintLabel = new Label();
    private final Button compareButton = new Button(Strings.get("runs.compare.button"));
    private final VBox listBox = new VBox();
    private final ScrollPane scrollPane = new ScrollPane(listBox);
    private final Label emptyTitle = new Label();
    private final Label emptyBody = new Label();
    private final VBox emptyState = new VBox();
    private final StackPane contentSlot = new StackPane();

    private final List<RunRecord> visibleRecords = new ArrayList<>();
    private final List<String> selectedCompareIds = new ArrayList<>(2);
    private final Map<String, Button> deleteButtonsByRunId = new LinkedHashMap<>();
    private final Map<String, CheckBox> compareBoxesByRunId = new LinkedHashMap<>();

    private String datasetFilter;
    private boolean syncingCheckboxes;

    public RunsSideView(
            RunHistoryStore store,
            Consumer<RunRecord> onInspectRun,
            BiConsumer<RunRecord, RunRecord> onCompareRuns,
            BiConsumer<RunRecord, String> onDeletedForUndo) {
        this.store = Objects.requireNonNull(store, "store");
        this.onInspectRun = onInspectRun;
        this.onCompareRuns = onCompareRuns;
        this.onDeletedForUndo = onDeletedForUndo;

        buildHeader();
        buildBody();

        root.getStyleClass().add("waka-runs-side");
        root.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);

        refresh();
    }

    /** Root container placed inside {@link waka.app.shell.SidePanel}. */
    public Region region() {
        return root;
    }

    /** Reloads runs from {@link RunHistoryStore}, applies active filters, and rebuilds the list. */
    public void refresh() {
        List<RunRecord> base = (datasetFilter == null || datasetFilter.isBlank())
                ? store.listAll()
                : store.listForDataset(datasetFilter);

        String query = filterField.getText() == null
                ? ""
                : filterField.getText().trim().toLowerCase(Locale.ROOT);

        visibleRecords.clear();
        for (RunRecord record : base) {
            if (query.isEmpty() || matchesQuery(record, query)) {
                visibleRecords.add(record);
            }
        }

        selectedCompareIds.removeIf(id -> visibleRecords.stream().noneMatch(r -> r.runId().equals(id)));

        rebuildRows(base.isEmpty());
        updateCompareControls();
    }

    /** Returns an immutable snapshot of the currently visible (filtered) run records. */
    public List<RunRecord> records() {
        return List.copyOf(visibleRecords);
    }

    /** Restricts the displayed runs to {@code datasetFingerprintOrNull}, or shows all when null/blank. */
    public void setDatasetFilter(String datasetFingerprintOrNull) {
        this.datasetFilter = (datasetFingerprintOrNull == null || datasetFingerprintOrNull.isBlank())
                ? null
                : datasetFingerprintOrNull.trim();
        refresh();
    }

    /** Programmatically selects two run IDs for side-by-side comparison. */
    public void selectForCompare(String leftRunId, String rightRunId) {
        selectedCompareIds.clear();
        if (leftRunId != null
                && !leftRunId.isBlank()
                && rightRunId != null
                && !rightRunId.isBlank()
                && !leftRunId.equals(rightRunId)
                && store.findById(leftRunId).isPresent()
                && store.findById(rightRunId).isPresent()) {
            selectedCompareIds.add(leftRunId);
            selectedCompareIds.add(rightRunId);
        }
        refresh();
    }

    /** Action button that opens {@link RunComparisonView} for the two selected runs. */
    public Button compareButton() {
        return compareButton;
    }

    /** Search/filter text input in the side panel header. */
    public TextField filterField() {
        return filterField;
    }

    /** Returns the delete icon button for {@code runId}, if currently displayed. */
    public Button deleteButtonFor(String runId) {
        return deleteButtonsByRunId.get(runId);
    }

    /** Returns the comparison selection checkbox for {@code runId}, if currently displayed. */
    public CheckBox compareCheckBoxFor(String runId) {
        return compareBoxesByRunId.get(runId);
    }

    private void buildHeader() {
        filterField.getStyleClass().add("waka-runs-filter");
        filterField.setPromptText(Strings.get("runs.filter.prompt"));
        filterField.setAccessibleText(Strings.get("runs.filter.accessible"));
        filterField.setMaxWidth(Double.MAX_VALUE);
        filterField.textProperty().addListener((obs, oldText, newText) -> refresh());

        compareHintLabel.getStyleClass().addAll("waka-caption", "waka-runs-compare-hint");
        compareHintLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(compareHintLabel, Priority.ALWAYS);

        FontIcon compareIcon = new FontIcon(Feather.COLUMNS);
        compareButton.setGraphic(compareIcon);
        compareButton.setGraphicTextGap(6);
        compareButton.getStyleClass().addAll("waka-toolbar-button", "waka-runs-compare-btn");
        compareButton.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        compareButton.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        compareButton.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        compareButton.setOnAction(event -> triggerCompare());

        HBox compareBar = new HBox(Geometry.SPACING * 2, compareHintLabel, compareButton);
        compareBar.getStyleClass().add("waka-runs-compare-bar");
        compareBar.setAlignment(Pos.CENTER_LEFT);

        VBox header = new VBox(Geometry.SPACING * 2, filterField, compareBar);
        header.getStyleClass().add("waka-runs-head");
        root.getChildren().add(header);
    }

    private void buildBody() {
        FontIcon emptyIcon = new FontIcon(Feather.ACTIVITY);
        emptyIcon.getStyleClass().add("waka-side-empty-icon");

        emptyTitle.getStyleClass().addAll("waka-body-small", "waka-side-empty-title");
        emptyTitle.setWrapText(true);
        emptyTitle.setTextAlignment(TextAlignment.CENTER);
        emptyTitle.setAlignment(Pos.CENTER);

        emptyBody.getStyleClass().addAll("waka-caption", "waka-side-empty-body");
        emptyBody.setWrapText(true);
        emptyBody.setTextAlignment(TextAlignment.CENTER);
        emptyBody.setAlignment(Pos.CENTER);

        emptyState.getStyleClass().add("waka-side-empty");
        emptyState.setAlignment(Pos.TOP_CENTER);
        emptyState.setSpacing(Geometry.SPACING * 2);
        emptyState.getChildren().setAll(emptyIcon, emptyTitle, emptyBody);

        listBox.getStyleClass().add("waka-runs-list");
        listBox.setMaxWidth(Double.MAX_VALUE);

        scrollPane.getStyleClass().add("waka-runs-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);

        contentSlot.getStyleClass().add("waka-runs-content");
        contentSlot.getChildren().setAll(emptyState, scrollPane);
        VBox.setVgrow(contentSlot, Priority.ALWAYS);

        root.getChildren().add(contentSlot);
    }

    private void rebuildRows(boolean storeOrDatasetEmpty) {
        listBox.getChildren().clear();
        deleteButtonsByRunId.clear();
        compareBoxesByRunId.clear();

        boolean empty = visibleRecords.isEmpty();
        if (empty) {
            if (storeOrDatasetEmpty && filterTextIsEmpty()) {
                emptyTitle.setText(Strings.get("sidePanel.runs.emptyTitle"));
                emptyBody.setText(Strings.get("sidePanel.runs.emptyBody"));
            } else {
                emptyTitle.setText(Strings.get("runs.filter.emptyTitle"));
                emptyBody.setText(Strings.get("runs.filter.emptyBody"));
            }
        }
        emptyState.setVisible(empty);
        emptyState.setManaged(empty);
        scrollPane.setVisible(!empty);
        scrollPane.setManaged(!empty);

        for (RunRecord record : visibleRecords) {
            listBox.getChildren().add(createRow(record));
        }
    }

    private HBox createRow(RunRecord record) {
        CheckBox selectBox = new CheckBox();
        selectBox.getStyleClass().add("waka-run-select-box");
        selectBox.setAccessibleText(Strings.get("runs.selectForCompare"));
        selectBox.setTooltip(new Tooltip(Strings.get("runs.selectForCompare")));

        boolean selected = selectedCompareIds.contains(record.runId());
        syncingCheckboxes = true;
        try {
            selectBox.setSelected(selected);
        } finally {
            syncingCheckboxes = false;
        }
        selectBox.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
            if (!syncingCheckboxes) {
                toggleCompareSelection(record.runId(), isSelected);
            }
        });
        compareBoxesByRunId.put(record.runId(), selectBox);

        String schemeLabel = record.schemeDisplayName().isBlank()
                ? record.schemeClassName()
                : record.schemeDisplayName();
        Label schemeTitle = new Label(schemeLabel);
        schemeTitle.getStyleClass().addAll("waka-body-small", "waka-run-item-scheme");
        HBox.setHgrow(schemeTitle, Priority.ALWAYS);

        Label timeLabel = new Label(RUN_TIME_FORMAT.format(record.startedAt()));
        timeLabel.getStyleClass().addAll("waka-caption", "waka-run-item-time");

        HBox topLine = new HBox(Geometry.SPACING, schemeTitle, timeLabel);
        topLine.setAlignment(Pos.CENTER_LEFT);

        String datasetLabel = record.datasetName().isBlank() ? record.taskKind().name() : record.datasetName();
        String metaText = record.evalSummary().isBlank()
                ? datasetLabel
                : Strings.format("runs.meta", datasetLabel, record.evalSummary());
        Label metaLabel = new Label(metaText);
        metaLabel.getStyleClass().addAll("waka-caption", "waka-run-item-summary");
        metaLabel.setWrapText(true);

        VBox infoColumn = new VBox(2, topLine, metaLabel);
        if (!record.canonicalOptionString().isBlank()) {
            Label optionsLabel = new Label(record.canonicalOptionString());
            optionsLabel.getStyleClass().addAll("waka-mono", "waka-run-item-options");
            optionsLabel.setWrapText(true);
            infoColumn.getChildren().add(optionsLabel);
        }
        HBox.setHgrow(infoColumn, Priority.ALWAYS);
        infoColumn.setOnMouseClicked(event -> {
            if (onInspectRun != null) {
                onInspectRun.accept(record);
            }
        });

        FontIcon deleteIcon = new FontIcon(Feather.TRASH_2);
        Button deleteButton = new Button();
        deleteButton.setGraphic(deleteIcon);
        deleteButton.getStyleClass().addAll("waka-icon-btn", "waka-run-delete-btn");
        deleteButton.setMinSize(DELETE_BUTTON_SIZE, DELETE_BUTTON_SIZE);
        deleteButton.setPrefSize(DELETE_BUTTON_SIZE, DELETE_BUTTON_SIZE);
        deleteButton.setMaxSize(DELETE_BUTTON_SIZE, DELETE_BUTTON_SIZE);
        deleteButton.setAccessibleText(Strings.get("runs.delete"));
        deleteButton.setTooltip(new Tooltip(Strings.get("runs.delete")));
        deleteButton.setOnAction(event -> deleteRun(record));
        deleteButtonsByRunId.put(record.runId(), deleteButton);

        HBox row = new HBox(Geometry.SPACING * 2, selectBox, infoColumn, deleteButton);
        row.getStyleClass().add("waka-run-item");
        if (selected) {
            row.getStyleClass().add("waka-run-item-selected");
        }
        row.setAlignment(Pos.TOP_LEFT);
        row.setMaxWidth(Double.MAX_VALUE);
        return row;
    }

    private void toggleCompareSelection(String runId, boolean selected) {
        if (selected) {
            if (!selectedCompareIds.contains(runId)) {
                if (selectedCompareIds.size() >= 2) {
                    selectedCompareIds.removeFirst();
                }
                selectedCompareIds.add(runId);
            }
        } else {
            selectedCompareIds.remove(runId);
        }
        syncCheckboxesAndRowStyles();
        updateCompareControls();
    }

    private void syncCheckboxesAndRowStyles() {
        syncingCheckboxes = true;
        try {
            for (int i = 0; i < visibleRecords.size(); i++) {
                RunRecord record = visibleRecords.get(i);
                boolean isSelected = selectedCompareIds.contains(record.runId());
                CheckBox box = compareBoxesByRunId.get(record.runId());
                if (box != null) {
                    box.setSelected(isSelected);
                }
                if (i < listBox.getChildren().size()) {
                    var node = listBox.getChildren().get(i);
                    node.getStyleClass().remove("waka-run-item-selected");
                    if (isSelected) {
                        node.getStyleClass().add("waka-run-item-selected");
                    }
                }
            }
        } finally {
            syncingCheckboxes = false;
        }
    }

    private void updateCompareControls() {
        int count = selectedCompareIds.size();
        compareButton.setDisable(count != 2);
        compareHintLabel.setText(count == 0
                ? Strings.get("runs.compare.hint")
                : Strings.format("runs.compare.selectedCount", Integer.toString(count)));
    }

    private void triggerCompare() {
        if (selectedCompareIds.size() != 2 || onCompareRuns == null) {
            return;
        }
        Optional<RunRecord> left = store.findById(selectedCompareIds.get(0));
        Optional<RunRecord> right = store.findById(selectedCompareIds.get(1));
        if (left.isPresent() && right.isPresent()) {
            onCompareRuns.accept(left.get(), right.get());
        }
    }

    private void deleteRun(RunRecord record) {
        String verbatim = store.loadVerbatimOutput(record.runId());
        Optional<RunRecord> deleted = store.delete(record.runId());
        selectedCompareIds.remove(record.runId());
        refresh();
        if (deleted.isPresent() && onDeletedForUndo != null) {
            onDeletedForUndo.accept(deleted.get(), verbatim);
        }
    }

    private boolean filterTextIsEmpty() {
        String text = filterField.getText();
        return text == null || text.isBlank();
    }

    private static boolean matchesQuery(RunRecord record, String query) {
        return containsIgnoreCase(record.schemeDisplayName(), query)
                || containsIgnoreCase(record.schemeClassName(), query)
                || containsIgnoreCase(record.canonicalOptionString(), query)
                || containsIgnoreCase(record.datasetName(), query)
                || containsIgnoreCase(record.evalSummary(), query);
    }

    private static boolean containsIgnoreCase(String value, String lowerQuery) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerQuery);
    }
}
