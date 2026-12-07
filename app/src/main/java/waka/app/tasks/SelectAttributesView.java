package waka.app.tasks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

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
import waka.core.engine.RunStatus;
import waka.core.engine.TaskKind;
import waka.core.i18n.Strings;
import waka.core.options.OptionApplyResult;
import waka.core.options.OptionCatalog;
import waka.core.options.OptionsModel;
import waka.core.options.SchemeCategory;
import waka.core.options.SchemeDescriptor;

/**
 * Explorer Select attributes view pairing an {@code ASEvaluation} scheme (in the toolbar) with an
 * {@code ASSearch} scheme, non-modal search options editing via {@code OptionsEditor}, Full and
 * Cross-validation modes, a selected-attributes table, and verbatim Weka output.
 */
public final class SelectAttributesView implements TaskView {

    private static final int MODE_FULL = 0;
    private static final int MODE_CV = 1;
    private static final String RANKER_CLASS = "weka.attributeSelection.Ranker";
    private static final String BEST_FIRST_CLASS = "weka.attributeSelection.BestFirst";

    private final BiConsumer<SchemeDescriptor, String> onEditSearchOptions;

    private final VBox root = new VBox();
    private final Label relationLabel = new Label();
    private final Label dimsLabel = new Label();
    private final ComboBox<String> classAttributeCombo = new ComboBox<>();

    private final HBox pairingBanner = new HBox();
    private final Label pairingHintLabel = new Label();
    private final Button applySuggestedSearchButton = new Button();

    private final ComboBox<SchemeDescriptor> searchSchemeCombo = new ComboBox<>();
    private final TextField searchOptionField = new TextField();
    private final Button editSearchOptionsButton =
            new Button(Strings.get("selectAttr.editOptions"));
    private final Label searchOptionErrorLabel = new Label();

    private final ComboBox<String> evalModeCombo = new ComboBox<>();
    private final Spinner<Integer> foldsSpinner =
            new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(2, 100, 10));
    private final Spinner<Integer> seedSpinner =
            new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                    1, Integer.MAX_VALUE, 1));

    private final TableView<String> selectedAttributesTable = new TableView<>();
    private final Map<String, Integer> attributeNumbersByName = new LinkedHashMap<>();
    private final RunOutputPanel outputPanel;

    private DatasetSession boundSession;
    private DatasetSummary currentSummary;
    private SchemeDescriptor currentEvaluatorScheme;
    private String suggestedSearchClass = "";
    private boolean syncingControls;
    private BiConsumer<SchemeDescriptor, String> onSearchSchemeChanged;
    private BiConsumer<SchemeDescriptor, String> onSearchOptionsCommitted;

    public SelectAttributesView(
            HostedPanelHost hostedPanels,
            BiConsumer<SchemeDescriptor, String> onEditSearchOptions) {
        Objects.requireNonNull(hostedPanels, "hostedPanels");
        this.onEditSearchOptions = onEditSearchOptions;
        this.outputPanel = new RunOutputPanel(hostedPanels);

        buildLayout();
        configureControls();
        configureSelectedAttributesTable();
        clearView();
    }

    @Override
    public ExplorerTask task() {
        return ExplorerTask.SELECT_ATTRIBUTES;
    }

    @Override
    public Region region() {
        return root;
    }

    @Override
    public void bindSession(DatasetSession session) {
        this.boundSession = session;
        if (session == null) {
            clearView();
            return;
        }

        onDatasetUpdated(session.summary());

        SchemeDescriptor evaluator = session.schemeFor(ExplorerTask.SELECT_ATTRIBUTES);
        if (evaluator == null) {
            evaluator = OptionCatalog.defaultSchemeFor(SchemeCategory.ATTRIBUTE_EVALUATOR);
        }
        this.currentEvaluatorScheme = evaluator;

        SchemeDescriptor search = session.secondarySchemeFor(ExplorerTask.SELECT_ATTRIBUTES);
        if (search == null) {
            search = OptionCatalog.defaultSchemeFor(SchemeCategory.ATTRIBUTE_SEARCH);
        }
        String searchOpts = session.secondaryOptionStringFor(ExplorerTask.SELECT_ATTRIBUTES);
        if (searchOpts.isBlank()) {
            searchOpts = new OptionsModel(search).toOptionString();
        }

        syncingControls = true;
        try {
            selectSearchSchemeInCombo(search);
            searchOptionField.setText(searchOpts);
            setSearchOptionError("");
        } finally {
            syncingControls = false;
        }
        refreshPairingBanner();

        Optional<RunResult> lastResult = session.lastResultFor(ExplorerTask.SELECT_ATTRIBUTES);
        if (lastResult.isPresent()) {
            onRunCompleted(lastResult.get());
        } else {
            outputPanel.clear();
            clearSelectedAttributesTable();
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
        clearSelectedAttributesTable();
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
        populateSelectedAttributes(result);
    }

    @Override
    public Optional<RunRequest> buildRunRequest(
            DatasetSession session, SchemeDescriptor scheme, String optionString) {
        if (session == null || scheme == null || scheme.className().isBlank()) {
            return Optional.empty();
        }
        SchemeDescriptor searchScheme = searchSchemeCombo.getValue();
        if (searchScheme == null || searchScheme.className().isBlank()) {
            return Optional.empty();
        }

        Optional<String> canonicalSearch = validateAndCommitSearchOptions(searchScheme);
        if (canonicalSearch.isEmpty()) {
            return Optional.empty();
        }

        int classIndex = classAttributeCombo.getSelectionModel().getSelectedIndex() - 1;
        String modeKey = evalModeCombo.getSelectionModel().getSelectedIndex() == MODE_CV
                ? "CV"
                : "FULL";

        commitSpinnerValues();
        int folds = foldsSpinner.getValue() != null ? foldsSpinner.getValue() : 10;
        int seed = seedSpinner.getValue() != null ? seedSpinner.getValue() : 1;

        EvalConfig evalConfig = new EvalConfig(
                modeKey,
                folds,
                66.0,
                seed,
                null,
                List.of());

        return Optional.of(new RunRequest(
                null,
                TaskKind.SELECT_ATTRIBUTES,
                session.datasetId(),
                scheme.className(),
                optionString,
                searchScheme.className(),
                canonicalSearch.get(),
                classIndex,
                evalConfig,
                ExecutionMode.SUBPROCESS));
    }

    /** Combo box selecting the {@code ASSearch} search method. */
    public ComboBox<SchemeDescriptor> searchSchemeCombo() {
        return searchSchemeCombo;
    }

    /** Editable monospace field displaying the CLI options for {@link #searchSchemeCombo()}. */
    public TextField searchOptionField() {
        return searchOptionField;
    }

    /** Button opening the non-modal {@code OptionsEditor} for the current search method. */
    public Button editSearchOptionsButton() {
        return editSearchOptionsButton;
    }

    /** Combo box selecting attribute selection mode ({@code FULL} vs {@code CV}). */
    public ComboBox<String> evalModeCombo() {
        return evalModeCombo;
    }

    /** Table listing the attributes selected by the latest completed run. */
    public TableView<String> selectedAttributesTable() {
        return selectedAttributesTable;
    }

    /** Shared output panel showing the latest verbatim Weka attribute selection output. */
    public RunOutputPanel outputPanel() {
        return outputPanel;
    }

    /** Synchronizes {@link #searchOptionField()} with edits made inside {@code OptionsEditor}. */
    public void updateSearchOptions(String canonicalOptionString) {
        String next = canonicalOptionString == null ? "" : canonicalOptionString;
        syncingControls = true;
        try {
            if (!next.equals(searchOptionField.getText())) {
                searchOptionField.setText(next);
            }
            setSearchOptionError("");
            if (boundSession != null && searchSchemeCombo.getValue() != null) {
                boundSession.setSecondarySchemeAndOptions(
                        ExplorerTask.SELECT_ATTRIBUTES,
                        searchSchemeCombo.getValue(),
                        next);
            }
        } finally {
            syncingControls = false;
        }
    }

    /** Spinner configuring the number of cross-validation folds. */
    public Spinner<Integer> foldsSpinner() {
        return foldsSpinner;
    }

    /** Spinner configuring the random seed for cross-validation. */
    public Spinner<Integer> seedSpinner() {
        return seedSpinner;
    }

    /** Combo box selecting the target class attribute. */
    public ComboBox<String> classAttributeCombo() {
        return classAttributeCombo;
    }

    /** One-click non-modal banner action applying the suggested compatible search method. */
    public Button applySuggestedSearchButton() {
        return applySuggestedSearchButton;
    }

    /** Notifies this view that the active {@code ASEvaluation} scheme changed in the toolbar. */
    public void onEvaluatorSchemeChanged(SchemeDescriptor evaluator) {
        this.currentEvaluatorScheme = evaluator;
        refreshPairingBanner();
    }

    /** Registers a listener invoked when the user changes {@link #searchSchemeCombo()}. */
    public void setOnSearchSchemeChanged(BiConsumer<SchemeDescriptor, String> listener) {
        this.onSearchSchemeChanged = listener;
    }

    /** Registers a listener invoked when {@link #searchOptionField()} commits valid options. */
    public void setOnSearchOptionsCommitted(BiConsumer<SchemeDescriptor, String> listener) {
        this.onSearchOptionsCommitted = listener;
    }

    /**
     * Reloads {@link #searchSchemeCombo()} from {@link OptionCatalog#schemesFor(SchemeCategory)}
     * while preserving the current selection if still available, or falling back to the default
     * search scheme when its providing package was unloaded or uninstalled.
     */
    public void refreshSearchSchemes() {
        List<SchemeDescriptor> latest = OptionCatalog.schemesFor(SchemeCategory.ATTRIBUTE_SEARCH);
        SchemeDescriptor previous = searchSchemeCombo.getValue();
        SchemeDescriptor matched = null;
        if (previous != null) {
            for (SchemeDescriptor candidate : latest) {
                if (candidate.className().equals(previous.className())) {
                    matched = candidate;
                    break;
                }
            }
        }

        boolean revertedToDefault = false;
        SchemeDescriptor effectiveSelection = matched;
        String nextSearchOptions = searchOptionField.getText();
        if (effectiveSelection == null) {
            effectiveSelection = OptionCatalog.defaultSchemeFor(SchemeCategory.ATTRIBUTE_SEARCH);
            nextSearchOptions = new OptionsModel(effectiveSelection).toOptionString();
            revertedToDefault = previous != null;
        }

        syncingControls = true;
        try {
            searchSchemeCombo.setItems(FXCollections.observableArrayList(latest));
            selectSearchSchemeInCombo(effectiveSelection);
            if (revertedToDefault || previous == null) {
                searchOptionField.setText(nextSearchOptions);
                setSearchOptionError("");
                if (boundSession != null) {
                    boundSession.setSecondarySchemeAndOptions(
                            ExplorerTask.SELECT_ATTRIBUTES,
                            effectiveSelection,
                            nextSearchOptions);
                }
            }
        } finally {
            syncingControls = false;
        }
        refreshPairingBanner();
        if (revertedToDefault && onSearchSchemeChanged != null) {
            onSearchSchemeChanged.accept(effectiveSelection, nextSearchOptions);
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

        FontIcon warnIcon = new FontIcon(Feather.ALERT_TRIANGLE);
        warnIcon.getStyleClass().add("waka-toolbar-warning-icon");
        pairingHintLabel.getStyleClass().addAll("waka-body-small", "waka-select-attributes-banner-text");
        pairingHintLabel.setWrapText(true);
        HBox.setHgrow(pairingHintLabel, Priority.ALWAYS);

        applySuggestedSearchButton.getStyleClass().addAll(
                "waka-toolbar-button",
                "waka-toolbar-button-primary",
                "waka-select-attributes-suggest-btn");
        applySuggestedSearchButton.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        applySuggestedSearchButton.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        applySuggestedSearchButton.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        applySuggestedSearchButton.setOnAction(event -> applySuggestedSearch());

        pairingBanner.getStyleClass().add("waka-select-attributes-banner");
        pairingBanner.setAlignment(Pos.CENTER_LEFT);
        pairingBanner.getChildren().setAll(warnIcon, pairingHintLabel, applySuggestedSearchButton);
        setPairingBannerVisible(false);

        VBox leftCard = buildConfigCard();
        Region outputRegion = outputPanel.region();
        HBox.setHgrow(outputRegion, Priority.ALWAYS);

        HBox bodySplit = new HBox(Geometry.SPACING * 3, leftCard, outputRegion);
        bodySplit.getStyleClass().add("waka-select-attributes-split");
        VBox.setVgrow(bodySplit, Priority.ALWAYS);

        root.getStyleClass().add("waka-select-attributes");
        root.setSpacing(Geometry.SPACING * 3);
        root.getChildren().setAll(headerRow, pairingBanner, bodySplit);
    }

    private VBox buildConfigCard() {
        Label searchTitle = new Label(Strings.get("selectAttr.searchTitle"));
        searchTitle.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        searchSchemeCombo.getStyleClass().add("waka-option-combo");
        searchSchemeCombo.setMaxWidth(Double.MAX_VALUE);
        searchSchemeCombo.setAccessibleText(Strings.get("selectAttr.searchScheme"));

        searchOptionField.getStyleClass().addAll("waka-mono", "waka-select-attributes-search-field");
        searchOptionField.setAccessibleText(Strings.get("selectAttr.searchOptions"));
        searchOptionField.setPromptText(Strings.get("selectAttr.searchOptions.prompt"));
        searchOptionField.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        searchOptionField.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        searchOptionField.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        HBox.setHgrow(searchOptionField, Priority.ALWAYS);

        editSearchOptionsButton.getStyleClass().addAll(
                "waka-toolbar-button", "waka-select-attributes-edit-btn");
        editSearchOptionsButton.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        editSearchOptionsButton.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        editSearchOptionsButton.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        editSearchOptionsButton.setTooltip(new Tooltip(Strings.get("selectAttr.editOptions.tooltip")));

        HBox searchOptionsRow = new HBox(
                Geometry.SPACING * 2,
                searchOptionField,
                editSearchOptionsButton);
        searchOptionsRow.setAlignment(Pos.CENTER_LEFT);

        searchOptionErrorLabel.getStyleClass().addAll("waka-caption", "waka-option-error");
        searchOptionErrorLabel.setWrapText(true);
        setSearchOptionError("");

        Label modeTitle = new Label(Strings.get("selectAttr.modeTitle"));
        modeTitle.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        Label modeLabel = new Label(Strings.get("selectAttr.evalMode"));
        modeLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");
        evalModeCombo.getStyleClass().add("waka-option-combo");
        evalModeCombo.setMaxWidth(Double.MAX_VALUE);
        evalModeCombo.setAccessibleText(Strings.get("selectAttr.evalMode"));

        GridPane paramsGrid = new GridPane();
        paramsGrid.getStyleClass().add("waka-select-attributes-params-grid");
        paramsGrid.setHgap(Geometry.SPACING * 2);
        paramsGrid.setVgap(Geometry.SPACING * 2);
        ColumnConstraints keyCol = new ColumnConstraints();
        keyCol.setMinWidth(76);
        ColumnConstraints valCol = new ColumnConstraints();
        valCol.setHgrow(Priority.ALWAYS);
        paramsGrid.getColumnConstraints().setAll(keyCol, valCol);

        configureSpinner(foldsSpinner, Strings.get("selectAttr.folds"));
        configureSpinner(seedSpinner, Strings.get("selectAttr.seed"));
        addParamRow(paramsGrid, 0, Strings.get("selectAttr.folds"), foldsSpinner);
        addParamRow(paramsGrid, 1, Strings.get("selectAttr.seed"), seedSpinner);

        Region divider = new Region();
        divider.getStyleClass().add("waka-divider");
        divider.setMinHeight(1);
        divider.setPrefHeight(1);
        divider.setMaxHeight(1);
        divider.setMaxWidth(Double.MAX_VALUE);

        Label selectedTitle = new Label(Strings.get("selectAttr.selectedTitle"));
        selectedTitle.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");
        VBox.setVgrow(selectedAttributesTable, Priority.ALWAYS);

        VBox card = new VBox(
                Geometry.SPACING * 2,
                searchTitle,
                searchSchemeCombo,
                searchOptionsRow,
                searchOptionErrorLabel,
                modeTitle,
                modeLabel,
                evalModeCombo,
                paramsGrid,
                divider,
                selectedTitle,
                selectedAttributesTable);
        card.getStyleClass().addAll("waka-preprocess-card", "waka-select-attributes-config-card");
        card.setMinWidth(290);
        card.setPrefWidth(330);
        card.setMaxWidth(370);
        card.setMaxHeight(Double.MAX_VALUE);
        return card;
    }

    private void configureControls() {
        List<SchemeDescriptor> searchSchemes = OptionCatalog.schemesFor(SchemeCategory.ATTRIBUTE_SEARCH);
        searchSchemeCombo.setItems(FXCollections.observableArrayList(searchSchemes));
        searchSchemeCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(SchemeDescriptor scheme) {
                return scheme == null ? "" : scheme.displayName();
            }

            @Override
            public SchemeDescriptor fromString(String string) {
                return null;
            }
        });
        SchemeDescriptor defaultSearch = OptionCatalog.defaultSchemeFor(SchemeCategory.ATTRIBUTE_SEARCH);
        selectSearchSchemeInCombo(defaultSearch);
        searchOptionField.setText(new OptionsModel(defaultSearch).toOptionString());

        searchSchemeCombo.valueProperty().addListener((obs, oldScheme, newScheme) -> {
            if (syncingControls || newScheme == null) {
                return;
            }
            String defaults = new OptionsModel(newScheme).toOptionString();
            syncingControls = true;
            try {
                searchOptionField.setText(defaults);
                setSearchOptionError("");
                if (boundSession != null) {
                    boundSession.setSecondarySchemeAndOptions(
                            ExplorerTask.SELECT_ATTRIBUTES, newScheme, defaults);
                }
            } finally {
                syncingControls = false;
            }
            refreshPairingBanner();
            if (onSearchSchemeChanged != null) {
                onSearchSchemeChanged.accept(newScheme, defaults);
            }
        });

        searchOptionField.textProperty().addListener((obs, oldText, newText) -> {
            if (syncingControls) {
                return;
            }
            setSearchOptionError("");
            if (boundSession != null && searchSchemeCombo.getValue() != null) {
                boundSession.setSecondarySchemeAndOptions(
                        ExplorerTask.SELECT_ATTRIBUTES,
                        searchSchemeCombo.getValue(),
                        newText == null ? "" : newText);
            }
        });
        searchOptionField.setOnAction(event -> commitSearchOptionField());
        searchOptionField.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (!isFocused) {
                commitSearchOptionField();
            }
        });

        editSearchOptionsButton.setOnAction(event -> {
            SchemeDescriptor search = searchSchemeCombo.getValue();
            if (search != null && onEditSearchOptions != null) {
                String currentOpts = searchOptionField.getText();
                onEditSearchOptions.accept(search, currentOpts == null ? "" : currentOpts);
            }
        });

        evalModeCombo.setItems(FXCollections.observableArrayList(
                Strings.get("selectAttr.evalMode.full"),
                Strings.get("selectAttr.evalMode.cv")));
        evalModeCombo.getSelectionModel().select(MODE_FULL);
        evalModeCombo.getSelectionModel().selectedIndexProperty().addListener(
                (obs, oldIdx, newIdx) -> refreshEvalControlStates());
        refreshEvalControlStates();
    }

    private void configureSelectedAttributesTable() {
        selectedAttributesTable.getStyleClass().add("waka-attr-table");
        selectedAttributesTable.setFixedCellSize(Geometry.ROW_HEIGHT);
        selectedAttributesTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        selectedAttributesTable.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);
        selectedAttributesTable.setMinHeight(120);

        Label placeholder = new Label(Strings.get("selectAttr.selectedTable.empty"));
        placeholder.getStyleClass().addAll("waka-caption", "waka-preprocess-empty-stats");
        placeholder.setWrapText(true);
        selectedAttributesTable.setPlaceholder(placeholder);

        TableColumn<String, Integer> numberCol =
                new TableColumn<>(Strings.get("selectAttr.col.number"));
        numberCol.setMinWidth(44);
        numberCol.setPrefWidth(48);
        numberCol.setMaxWidth(56);
        numberCol.setSortable(false);
        numberCol.setCellValueFactory(cell -> {
            String attrName = cell.getValue();
            Integer number = attributeNumbersByName.get(attrName);
            if (number == null) {
                int idx = selectedAttributesTable.getItems().indexOf(attrName);
                number = idx >= 0 ? idx + 1 : 0;
            }
            return new ReadOnlyObjectWrapper<>(number);
        });

        TableColumn<String, String> nameCol =
                new TableColumn<>(Strings.get("selectAttr.col.name"));
        nameCol.setPrefWidth(240);
        nameCol.setSortable(false);
        nameCol.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue()));

        selectedAttributesTable.getColumns().setAll(List.of(numberCol, nameCol));
    }

    private void commitSearchOptionField() {
        SchemeDescriptor search = searchSchemeCombo.getValue();
        if (search == null) {
            return;
        }
        Optional<String> canonical = validateAndCommitSearchOptions(search);
        if (canonical.isPresent() && onSearchOptionsCommitted != null) {
            onSearchOptionsCommitted.accept(search, canonical.get());
        }
    }

    private Optional<String> validateAndCommitSearchOptions(SchemeDescriptor searchScheme) {
        String raw = searchOptionField.getText() == null ? "" : searchOptionField.getText().trim();
        OptionsModel model = new OptionsModel(searchScheme);
        OptionApplyResult applied = model.applyOptionStringDetailed(raw);
        if (applied.error().isPresent()) {
            setSearchOptionError(applied.error().get());
            return Optional.empty();
        }
        String canonical = applied.effectiveOptionString();
        updateSearchOptions(canonical);
        return Optional.of(canonical);
    }

    private void populateSelectedAttributes(RunResult result) {
        attributeNumbersByName.clear();
        List<String> names = new ArrayList<>();
        if (result != null
                && result.status() == RunStatus.COMPLETED
                && currentSummary != null
                && !result.selectedAttributeIndices().isEmpty()) {
            List<AttributeSummary> attrs = currentSummary.attributes();
            for (Integer idx : result.selectedAttributeIndices()) {
                if (idx != null && idx >= 0 && idx < attrs.size()) {
                    String name = attrs.get(idx).name();
                    names.add(name);
                    attributeNumbersByName.put(name, idx + 1);
                }
            }
        }
        selectedAttributesTable.setItems(FXCollections.observableArrayList(names));
        selectedAttributesTable.refresh();
    }

    private void clearSelectedAttributesTable() {
        attributeNumbersByName.clear();
        selectedAttributesTable.getItems().clear();
    }

    private void refreshEvalControlStates() {
        boolean isCv = evalModeCombo.getSelectionModel().getSelectedIndex() == MODE_CV;
        foldsSpinner.setDisable(!isCv);
        seedSpinner.setDisable(!isCv);
    }

    private void refreshPairingBanner() {
        SchemeDescriptor search = searchSchemeCombo.getValue();
        if (currentEvaluatorScheme == null || search == null) {
            suggestedSearchClass = "";
            setPairingBannerVisible(false);
            return;
        }
        boolean isAttrEvaluator = isSingleAttributeEvaluator(currentEvaluatorScheme);
        boolean isRanker = RANKER_CLASS.equals(search.className());

        if (isAttrEvaluator && !isRanker) {
            suggestedSearchClass = RANKER_CLASS;
            pairingHintLabel.setText(Strings.format(
                    "selectAttr.suggest.rankerHint", currentEvaluatorScheme.displayName()));
            applySuggestedSearchButton.setText(Strings.get("selectAttr.suggest.useRanker"));
            setPairingBannerVisible(true);
            return;
        }
        if (!isAttrEvaluator && isRanker) {
            suggestedSearchClass = BEST_FIRST_CLASS;
            pairingHintLabel.setText(Strings.format(
                    "selectAttr.suggest.subsetHint", currentEvaluatorScheme.displayName()));
            applySuggestedSearchButton.setText(Strings.get("selectAttr.suggest.useBestFirst"));
            setPairingBannerVisible(true);
            return;
        }
        suggestedSearchClass = "";
        setPairingBannerVisible(false);
    }

    private void applySuggestedSearch() {
        if (suggestedSearchClass == null || suggestedSearchClass.isBlank()) {
            return;
        }
        for (SchemeDescriptor candidate : searchSchemeCombo.getItems()) {
            if (suggestedSearchClass.equals(candidate.className())) {
                searchSchemeCombo.setValue(candidate);
                return;
            }
        }
    }

    private void setPairingBannerVisible(boolean visible) {
        pairingBanner.setVisible(visible);
        pairingBanner.setManaged(visible);
        applySuggestedSearchButton.setVisible(visible);
        applySuggestedSearchButton.setManaged(visible);
    }

    private void setSearchOptionError(String message) {
        boolean hasError = message != null && !message.isBlank();
        searchOptionErrorLabel.setText(hasError ? message : "");
        searchOptionErrorLabel.setVisible(hasError);
        searchOptionErrorLabel.setManaged(hasError);
        searchOptionField.getStyleClass().remove("waka-input-error");
        if (hasError) {
            searchOptionField.getStyleClass().add("waka-input-error");
        }
    }

    private void selectSearchSchemeInCombo(SchemeDescriptor target) {
        if (target == null) {
            return;
        }
        for (SchemeDescriptor item : searchSchemeCombo.getItems()) {
            if (item.className().equals(target.className())) {
                searchSchemeCombo.setValue(item);
                return;
            }
        }
        searchSchemeCombo.getItems().add(target);
        searchSchemeCombo.setValue(target);
    }

    private void commitSpinnerValues() {
        commitSpinner(foldsSpinner);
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
        currentEvaluatorScheme = null;
        suggestedSearchClass = "";
        syncingControls = true;
        try {
            relationLabel.setText("");
            dimsLabel.setText("");
            classAttributeCombo.getItems().clear();
            classAttributeCombo.setDisable(true);
            setSearchOptionError("");
        } finally {
            syncingControls = false;
        }
        setPairingBannerVisible(false);
        clearSelectedAttributesTable();
        outputPanel.clear();
    }

    private static boolean isSingleAttributeEvaluator(SchemeDescriptor evaluator) {
        String name = evaluator.className();
        return "weka.attributeSelection.InfoGainAttributeEval".equals(name)
                || "weka.attributeSelection.CorrelationAttributeEval".equals(name)
                || (name.endsWith("AttributeEval") && !name.contains("Subset"));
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
