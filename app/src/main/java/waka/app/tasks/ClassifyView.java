package waka.app.tasks;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.Tooltip;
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
import waka.core.i18n.Strings;
import waka.core.options.SchemeDescriptor;

/**
 * Explorer Classify view providing evaluation mode configuration (cross-validation, percentage
 * split, training set, supplied test set), class attribute selection, and a {@link RunOutputPanel}
 * displaying verbatim Weka model and evaluation output.
 */
public final class ClassifyView implements TaskView {

    private static final int MODE_CROSS_VALIDATION = 0;
    private static final int MODE_PERCENTAGE_SPLIT = 1;
    private static final int MODE_TRAINING_SET = 2;
    private static final int MODE_SUPPLIED_TEST_SET = 3;

    private final Supplier<Optional<Path>> fileChooser;

    private final VBox root = new VBox();
    private final Label relationLabel = new Label();
    private final Label dimsLabel = new Label();
    private final ComboBox<String> classAttributeCombo = new ComboBox<>();

    private final ComboBox<String> evalModeCombo = new ComboBox<>();
    private final Spinner<Integer> foldsSpinner =
            new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(2, 100, 10));
    private final Spinner<Double> splitPercentSpinner =
            new Spinner<>(new SpinnerValueFactory.DoubleSpinnerValueFactory(1.0, 99.0, 66.0, 1.0));
    private final Spinner<Integer> seedSpinner =
            new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                    1, Integer.MAX_VALUE, 1));
    private final Label suppliedTestPathLabel = new Label(Strings.get("classify.suppliedTest.none"));
    private final Button chooseTestSetButton =
            new Button(Strings.get("classify.suppliedTest.choose"));

    private final RunOutputPanel outputPanel;

    private DatasetSummary currentSummary;
    private Path suppliedTestSetPath;
    private boolean syncingControls;

    public ClassifyView(HostedPanelHost hostedPanels) {
        this(hostedPanels, null);
    }

    public ClassifyView(HostedPanelHost hostedPanels, Supplier<Optional<Path>> fileChooser) {
        Objects.requireNonNull(hostedPanels, "hostedPanels");
        this.fileChooser = fileChooser;
        this.outputPanel = new RunOutputPanel(hostedPanels);

        buildLayout();
        configureControls();
        clearView();
    }

    @Override
    public ExplorerTask task() {
        return ExplorerTask.CLASSIFY;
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
        Optional<RunResult> lastResult = session.lastResultFor(ExplorerTask.CLASSIFY);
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
            for (AttributeSummary attr : summary.attributes()) {
                classItems.add(attr.name());
            }
            classAttributeCombo.setItems(FXCollections.observableArrayList(classItems));
            int comboIndex = summary.classIndex() >= 0
                    && summary.classIndex() < summary.attributes().size()
                    ? summary.classIndex() + 1
                    : 0;
            classAttributeCombo.getSelectionModel().select(comboIndex);
            classAttributeCombo.setDisable(summary.attributes().isEmpty());
        } finally {
            syncingControls = false;
        }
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

        int classIndex = classAttributeCombo.getSelectionModel().getSelectedIndex() - 1;
        if (classIndex < 0) {
            outputPanel.showError(Strings.get("classify.error.noClass"));
            return Optional.empty();
        }

        String modeKey = resolveEvalModeKey();
        if ("SUPPLIED_TEST_SET".equals(modeKey) && suppliedTestSetPath == null) {
            outputPanel.showError(Strings.get("classify.error.noTestSet"));
            return Optional.empty();
        }

        commitSpinnerValues();
        int folds = foldsSpinner.getValue() != null ? foldsSpinner.getValue() : 10;
        double splitPercent = splitPercentSpinner.getValue() != null
                ? splitPercentSpinner.getValue()
                : 66.0;
        int seed = seedSpinner.getValue() != null ? seedSpinner.getValue() : 1;

        EvalConfig evalConfig = new EvalConfig(
                modeKey,
                folds,
                splitPercent,
                seed,
                "SUPPLIED_TEST_SET".equals(modeKey) ? suppliedTestSetPath : null,
                List.of());

        return Optional.of(new RunRequest(
                null,
                TaskKindForClassify(),
                session.datasetId(),
                scheme.className(),
                optionString,
                "",
                "",
                classIndex,
                evalConfig,
                ExecutionMode.SUBPROCESS));
    }

    /** Combo box selecting the evaluation mode (cross-validation, split, training, supplied). */
    public ComboBox<String> evalModeCombo() {
        return evalModeCombo;
    }

    /** Spinner configuring the number of cross-validation folds. */
    public Spinner<Integer> foldsSpinner() {
        return foldsSpinner;
    }

    /** Spinner configuring the percentage split ratio. */
    public Spinner<Double> splitPercentSpinner() {
        return splitPercentSpinner;
    }

    /** Spinner configuring the random seed for cross-validation and percentage split. */
    public Spinner<Integer> seedSpinner() {
        return seedSpinner;
    }

    /** Combo box selecting the target class attribute for classification. */
    public ComboBox<String> classAttributeCombo() {
        return classAttributeCombo;
    }

    /** Shared output panel showing the latest verbatim classifier output. */
    public RunOutputPanel outputPanel() {
        return outputPanel;
    }

    /** Sets the ARFF/CSV file path used when evaluation mode is {@code Supplied test set}. */
    public void setSuppliedTestSet(Path path) {
        this.suppliedTestSetPath = path;
        if (path == null) {
            suppliedTestPathLabel.setText(Strings.get("classify.suppliedTest.none"));
            suppliedTestPathLabel.setTooltip(null);
        } else {
            String name = path.getFileName() != null
                    ? path.getFileName().toString()
                    : path.toString();
            suppliedTestPathLabel.setText(name);
            suppliedTestPathLabel.setTooltip(new Tooltip(path.toString()));
        }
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
        bodySplit.getStyleClass().add("waka-classify-split");
        VBox.setVgrow(bodySplit, Priority.ALWAYS);

        root.getStyleClass().add("waka-classify");
        root.setSpacing(Geometry.SPACING * 3);
        root.getChildren().setAll(headerRow, bodySplit);
    }

    private VBox buildConfigCard() {
        Label sectionTitle = new Label(Strings.get("classify.testOptionsTitle"));
        sectionTitle.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        Label modeLabel = new Label(Strings.get("classify.evalMode"));
        modeLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");
        evalModeCombo.getStyleClass().add("waka-option-combo");
        evalModeCombo.setMaxWidth(Double.MAX_VALUE);
        evalModeCombo.setAccessibleText(Strings.get("classify.evalMode"));

        GridPane paramsGrid = new GridPane();
        paramsGrid.getStyleClass().add("waka-classify-params-grid");
        paramsGrid.setHgap(Geometry.SPACING * 2);
        paramsGrid.setVgap(Geometry.SPACING * 2);
        ColumnConstraints keyCol = new ColumnConstraints();
        keyCol.setMinWidth(76);
        ColumnConstraints valCol = new ColumnConstraints();
        valCol.setHgrow(Priority.ALWAYS);
        paramsGrid.getColumnConstraints().setAll(keyCol, valCol);

        configureSpinner(foldsSpinner, Strings.get("classify.folds"));
        configureSpinner(splitPercentSpinner, Strings.get("classify.splitPercent"));
        configureSpinner(seedSpinner, Strings.get("classify.seed"));

        addParamRow(paramsGrid, 0, Strings.get("classify.folds"), foldsSpinner);
        addParamRow(paramsGrid, 1, Strings.get("classify.splitPercent"), splitPercentSpinner);
        addParamRow(paramsGrid, 2, Strings.get("classify.seed"), seedSpinner);

        Label suppliedLabel = new Label(Strings.get("classify.suppliedTest"));
        suppliedLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");

        suppliedTestPathLabel.getStyleClass().addAll("waka-caption", "waka-classify-test-path");
        HBox.setHgrow(suppliedTestPathLabel, Priority.ALWAYS);

        chooseTestSetButton.getStyleClass().addAll("waka-toolbar-button", "waka-classify-choose-btn");
        chooseTestSetButton.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        chooseTestSetButton.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);

        HBox suppliedRow = new HBox(
                Geometry.SPACING * 2,
                suppliedTestPathLabel,
                chooseTestSetButton);
        suppliedRow.setAlignment(Pos.CENTER_LEFT);
        paramsGrid.add(suppliedLabel, 0, 3);
        paramsGrid.add(suppliedRow, 1, 3);

        VBox card = new VBox(
                Geometry.SPACING * 2,
                sectionTitle,
                modeLabel,
                evalModeCombo,
                paramsGrid);
        card.getStyleClass().addAll("waka-preprocess-card", "waka-classify-config-card");
        card.setMinWidth(280);
        card.setPrefWidth(320);
        card.setMaxWidth(360);
        card.setMaxHeight(Double.MAX_VALUE);
        return card;
    }

    private void configureControls() {
        evalModeCombo.setItems(FXCollections.observableArrayList(
                Strings.get("classify.evalMode.crossValidation"),
                Strings.get("classify.evalMode.percentageSplit"),
                Strings.get("classify.evalMode.trainingSet"),
                Strings.get("classify.evalMode.suppliedTestSet")));
        evalModeCombo.getSelectionModel().select(MODE_CROSS_VALIDATION);
        evalModeCombo.getSelectionModel().selectedIndexProperty().addListener(
                (obs, oldIdx, newIdx) -> refreshEvalControlStates());

        chooseTestSetButton.setOnAction(event -> {
            if (fileChooser != null) {
                fileChooser.get().ifPresent(this::setSuppliedTestSet);
            }
        });

        refreshEvalControlStates();
    }

    private void refreshEvalControlStates() {
        int idx = evalModeCombo.getSelectionModel().getSelectedIndex();
        boolean isCv = idx == MODE_CROSS_VALIDATION;
        boolean isSplit = idx == MODE_PERCENTAGE_SPLIT;
        boolean isSupplied = idx == MODE_SUPPLIED_TEST_SET;

        foldsSpinner.setDisable(!isCv);
        splitPercentSpinner.setDisable(!isSplit);
        seedSpinner.setDisable(!(isCv || isSplit));
        suppliedTestPathLabel.setDisable(!isSupplied);
        chooseTestSetButton.setDisable(!isSupplied || fileChooser == null);
    }

    private String resolveEvalModeKey() {
        int idx = evalModeCombo.getSelectionModel().getSelectedIndex();
        return switch (idx) {
            case MODE_PERCENTAGE_SPLIT -> "PERCENTAGE_SPLIT";
            case MODE_TRAINING_SET -> "TRAINING_SET";
            case MODE_SUPPLIED_TEST_SET -> "SUPPLIED_TEST_SET";
            default -> "CROSS_VALIDATION";
        };
    }

    private void commitSpinnerValues() {
        commitSpinner(foldsSpinner);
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
        } finally {
            syncingControls = false;
        }
        outputPanel.clear();
    }

    private static waka.core.engine.TaskKind TaskKindForClassify() {
        return waka.core.engine.TaskKind.CLASSIFY;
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
