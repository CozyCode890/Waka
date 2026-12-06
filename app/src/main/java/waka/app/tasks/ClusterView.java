package waka.app.tasks;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import waka.app.Geometry;
import waka.app.shell.ExplorerTask;
import waka.app.shell.HostedPanelHost;
import waka.app.workspace.DatasetSession;
import waka.core.data.AttributeSummary;
import waka.core.data.DatasetSummary;
import waka.core.engine.EvalConfig;
import waka.core.engine.ExecutionMode;
import waka.core.engine.RunProgress;
import waka.core.engine.RunRequest;
import waka.core.engine.RunResult;
import waka.core.engine.TaskKind;
import waka.core.i18n.Strings;
import waka.core.options.SchemeDescriptor;

/**
 * Explorer Cluster view providing cluster mode configuration (training set, percentage split,
 * classes-to-clusters evaluation), optional ignored-attribute selection, and a
 * {@link RunOutputPanel} displaying verbatim Weka clustering output.
 */
public final class ClusterView implements TaskView {

    private static final int MODE_TRAINING_SET = 0;
    private static final int MODE_PERCENTAGE_SPLIT = 1;
    private static final int MODE_CLASSES_TO_CLUSTERS = 2;

    private final VBox root = new VBox();
    private final Label relationLabel = new Label();
    private final Label dimsLabel = new Label();
    private final ComboBox<String> classAttributeCombo = new ComboBox<>();

    private final ComboBox<String> evalModeCombo = new ComboBox<>();
    private final Spinner<Double> splitPercentSpinner =
            new Spinner<>(new SpinnerValueFactory.DoubleSpinnerValueFactory(1.0, 99.0, 66.0, 1.0));
    private final Spinner<Integer> seedSpinner =
            new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                    1, Integer.MAX_VALUE, 1));
    private final ListView<String> ignoredAttributesList = new ListView<>();

    private final RunOutputPanel outputPanel;

    private DatasetSummary currentSummary;
    private boolean syncingControls;

    public ClusterView(HostedPanelHost hostedPanels) {
        Objects.requireNonNull(hostedPanels, "hostedPanels");
        this.outputPanel = new RunOutputPanel(hostedPanels);

        buildLayout();
        configureControls();
        clearView();
    }

    @Override
    public ExplorerTask task() {
        return ExplorerTask.CLUSTER;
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
        Optional<RunResult> lastResult = session.lastResultFor(ExplorerTask.CLUSTER);
        if (lastResult.isPresent()) {
            outputPanel.showResult(lastResult.get());
        } else {
            outputPanel.clear();
        }
    }

    @Override
    public void onDatasetUpdated(DatasetSummary summary) {
        Objects.requireNonNull(summary, "summary");
        this.currentSummary = summary;

        syncingControls = true;
        try {
            relationLabel.setText(summary.displayName());
            dimsLabel.setText(Strings.format(
                    "preprocess.dims",
                    Integer.toString(summary.numInstances()),
                    Integer.toString(summary.numAttributes())));

            List<String> classItems = new ArrayList<>(summary.attributes().size() + 1);
            classItems.add(Strings.get("preprocess.class.none"));
            List<String> attrNames = new ArrayList<>(summary.attributes().size());
            for (AttributeSummary attr : summary.attributes()) {
                classItems.add(attr.name());
                attrNames.add((attr.index() + 1) + ". " + attr.name());
            }
            classAttributeCombo.setItems(FXCollections.observableArrayList(classItems));
            int comboIndex = summary.classIndex() >= 0
                    && summary.classIndex() < summary.attributes().size()
                    ? summary.classIndex() + 1
                    : 0;
            classAttributeCombo.getSelectionModel().select(comboIndex);

            ignoredAttributesList.setItems(FXCollections.observableArrayList(attrNames));
            ignoredAttributesList.getSelectionModel().clearSelection();
            ignoredAttributesList.setDisable(summary.attributes().isEmpty());
        } finally {
            syncingControls = false;
        }
        refreshEvalControlStates();
    }

    @Override
    public void onRunStarted(String runId) {
        outputPanel.showRunning(Strings.get("runOutput.status.running"));
    }

    @Override
    public void onRunProgress(RunProgress progress) {
        if (progress != null && !progress.message().isBlank()) {
            outputPanel.showRunning(progress.message());
        }
    }

    @Override
    public void onRunCompleted(RunResult result) {
        outputPanel.showResult(result);
    }

    @Override
    public Optional<RunRequest> buildRunRequest(
            DatasetSession session, SchemeDescriptor scheme, String optionString) {
        if (session == null || scheme == null || scheme.className().isBlank()) {
            return Optional.empty();
        }

        String modeKey = resolveEvalModeKey();
        int classIndex = classAttributeCombo.getSelectionModel().getSelectedIndex() - 1;
        if ("CLASSES_TO_CLUSTERS".equals(modeKey) && classIndex < 0) {
            outputPanel.showError(Strings.get("cluster.error.noClass"));
            return Optional.empty();
        }

        commitSpinnerValues();
        double splitPercent = splitPercentSpinner.getValue() != null
                ? splitPercentSpinner.getValue()
                : 66.0;
        int seed = seedSpinner.getValue() != null ? seedSpinner.getValue() : 1;

        List<Integer> ignoredIndices = new ArrayList<>();
        for (Integer idx : ignoredAttributesList.getSelectionModel().getSelectedIndices()) {
            if (idx != null && idx >= 0) {
                ignoredIndices.add(idx);
            }
        }

        EvalConfig evalConfig = new EvalConfig(
                modeKey,
                10,
                splitPercent,
                seed,
                null,
                ignoredIndices);

        return Optional.of(new RunRequest(
                null,
                TaskKind.CLUSTER,
                session.datasetId(),
                scheme.className(),
                optionString,
                "",
                "",
                "CLASSES_TO_CLUSTERS".equals(modeKey) ? classIndex : -1,
                evalConfig,
                ExecutionMode.SUBPROCESS));
    }

    /** Combo box selecting the cluster evaluation mode. */
    public ComboBox<String> evalModeCombo() {
        return evalModeCombo;
    }

    /** Shared output panel showing the latest verbatim clustering output. */
    public RunOutputPanel outputPanel() {
        return outputPanel;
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

        HBox headerRow = new HBox(
                Geometry.SPACING * 2,
                titleMeta,
                headerSpacer,
                classLabel,
                classAttributeCombo);
        headerRow.getStyleClass().add("waka-preprocess-header");
        headerRow.setAlignment(Pos.CENTER_LEFT);

        VBox configCard = buildConfigCard();
        Region outputRegion = outputPanel.region();
        HBox.setHgrow(outputRegion, Priority.ALWAYS);

        HBox bodySplit = new HBox(Geometry.SPACING * 3, configCard, outputRegion);
        bodySplit.getStyleClass().add("waka-cluster-split");
        VBox.setVgrow(bodySplit, Priority.ALWAYS);

        root.getStyleClass().add("waka-cluster");
        root.setSpacing(Geometry.SPACING * 3);
        root.getChildren().setAll(headerRow, bodySplit);
    }

    private VBox buildConfigCard() {
        Label sectionTitle = new Label(Strings.get("cluster.modeTitle"));
        sectionTitle.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        Label modeLabel = new Label(Strings.get("cluster.evalMode"));
        modeLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");
        evalModeCombo.getStyleClass().add("waka-option-combo");
        evalModeCombo.setMaxWidth(Double.MAX_VALUE);
        evalModeCombo.setAccessibleText(Strings.get("cluster.evalMode"));

        GridPane paramsGrid = new GridPane();
        paramsGrid.getStyleClass().add("waka-cluster-params-grid");
        paramsGrid.setHgap(Geometry.SPACING * 2);
        paramsGrid.setVgap(Geometry.SPACING * 2);
        ColumnConstraints keyCol = new ColumnConstraints();
        keyCol.setMinWidth(76);
        ColumnConstraints valCol = new ColumnConstraints();
        valCol.setHgrow(Priority.ALWAYS);
        paramsGrid.getColumnConstraints().setAll(keyCol, valCol);

        configureSpinner(splitPercentSpinner, Strings.get("cluster.splitPercent"));
        configureSpinner(seedSpinner, Strings.get("cluster.seed"));

        addParamRow(paramsGrid, 0, Strings.get("cluster.splitPercent"), splitPercentSpinner);
        addParamRow(paramsGrid, 1, Strings.get("cluster.seed"), seedSpinner);

        Label ignoreLabel = new Label(Strings.get("cluster.ignoreAttributes"));
        ignoreLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");

        ignoredAttributesList.getStyleClass().add("waka-cluster-ignore-list");
        ignoredAttributesList.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        ignoredAttributesList.setMinHeight(80);
        ignoredAttributesList.setPrefHeight(140);
        ignoredAttributesList.setAccessibleText(Strings.get("cluster.ignoreAttributes"));
        VBox.setVgrow(ignoredAttributesList, Priority.ALWAYS);

        VBox card = new VBox(
                Geometry.SPACING * 2,
                sectionTitle,
                modeLabel,
                evalModeCombo,
                paramsGrid,
                ignoreLabel,
                ignoredAttributesList);
        card.getStyleClass().addAll("waka-preprocess-card", "waka-cluster-config-card");
        card.setMinWidth(280);
        card.setPrefWidth(320);
        card.setMaxWidth(360);
        card.setMaxHeight(Double.MAX_VALUE);
        return card;
    }

    private void configureControls() {
        evalModeCombo.setItems(FXCollections.observableArrayList(
                Strings.get("cluster.evalMode.trainingSet"),
                Strings.get("cluster.evalMode.percentageSplit"),
                Strings.get("cluster.evalMode.classesToClusters")));
        evalModeCombo.getSelectionModel().select(MODE_TRAINING_SET);
        evalModeCombo.getSelectionModel().selectedIndexProperty().addListener(
                (obs, oldIdx, newIdx) -> refreshEvalControlStates());
        refreshEvalControlStates();
    }

    private void refreshEvalControlStates() {
        int idx = evalModeCombo.getSelectionModel().getSelectedIndex();
        boolean isSplit = idx == MODE_PERCENTAGE_SPLIT;
        boolean isClassesToClusters = idx == MODE_CLASSES_TO_CLUSTERS;
        boolean hasAttributes = currentSummary != null && !currentSummary.attributes().isEmpty();

        splitPercentSpinner.setDisable(!isSplit);
        seedSpinner.setDisable(!isSplit);
        classAttributeCombo.setDisable(!hasAttributes || !isClassesToClusters);
    }

    private String resolveEvalModeKey() {
        int idx = evalModeCombo.getSelectionModel().getSelectedIndex();
        return switch (idx) {
            case MODE_PERCENTAGE_SPLIT -> "PERCENTAGE_SPLIT";
            case MODE_CLASSES_TO_CLUSTERS -> "CLASSES_TO_CLUSTERS";
            default -> "TRAINING_SET";
        };
    }

    private void commitSpinnerValues() {
        commitSpinner(splitPercentSpinner);
        commitSpinner(seedSpinner);
    }

    private static <T> void commitSpinner(Spinner<T> spinner) {
        if (spinner.isEditable() && spinner.getValueFactory() != null) {
            String text = spinner.getEditor().getText();
            if (text != null) {
                try {
                    T parsed = spinner.getValueFactory().getConverter().fromString(text);
                    if (parsed != null) {
                        spinner.getValueFactory().setValue(parsed);
                    }
                } catch (RuntimeException ignored) {
                    // Keep the existing valid spinner value when the editor contains transient text.
                }
            }
        }
    }

    private void clearView() {
        currentSummary = null;
        syncingControls = true;
        try {
            relationLabel.setText("");
            dimsLabel.setText("");
            classAttributeCombo.getItems().clear();
            classAttributeCombo.setDisable(true);
            ignoredAttributesList.getItems().clear();
            ignoredAttributesList.setDisable(true);
        } finally {
            syncingControls = false;
        }
        outputPanel.clear();
    }

    private static void addParamRow(GridPane grid, int row, String labelText, Region control) {
        Label label = new Label(labelText);
        label.getStyleClass().addAll("waka-caption", "waka-stat-key");
        grid.add(label, 0, row);
        grid.add(control, 1, row);
    }

    private static <T> void configureSpinner(Spinner<T> spinner, String accessibleName) {
        spinner.setEditable(true);
        spinner.setMaxWidth(Double.MAX_VALUE);
        spinner.getStyleClass().add("waka-classify-spinner");
        spinner.setAccessibleText(accessibleName);
    }
}
