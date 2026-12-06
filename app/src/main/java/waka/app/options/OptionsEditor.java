package waka.app.options;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import waka.app.Geometry;
import waka.app.shell.HostedPanel;
import waka.core.i18n.Strings;
import waka.core.options.OptionApplyResult;
import waka.core.options.OptionCatalog;
import waka.core.options.OptionChoice;
import waka.core.options.OptionCodec;
import waka.core.options.OptionKind;
import waka.core.options.OptionSpec;
import waka.core.options.OptionWarning;
import waka.core.options.OptionsModel;
import waka.core.options.SchemeDescriptor;

/**
 * Non-modal form editor generated dynamically from a {@link SchemeDescriptor} and backed by
 * {@link OptionsModel}.
 *
 * <p>Designed to live inside {@link waka.app.shell.HostedPanelHost} (docked, pop-out window, or
 * document tab) and synchronize two-way with the toolbar's editable option string.
 */
public final class OptionsEditor {

    private static final double NUMBER_FIELD_WIDTH = 120;
    private static final double TEXT_FIELD_WIDTH = 220;
    private static final double COMBO_WIDTH = 240;

    private final ScrollPane scrollPane = new ScrollPane();
    private final VBox page = new VBox();
    private final HostedPanel hostedPanel;

    private final Label schemeTitleLabel = new Label();
    private final Label schemeFqcnLabel = new Label();
    private final Label schemeSummaryLabel = new Label();
    private final Button resetAllButton = new Button(Strings.get("options.resetAll"));

    private final HBox cliErrorBanner = new HBox();
    private final Label cliErrorLabel = new Label();
    private final HBox cliWarningBanner = new HBox();
    private final Label cliWarningLabel = new Label();

    private final VBox formContainer = new VBox();
    private final BooleanProperty advancedExpanded =
            new SimpleBooleanProperty(this, "advancedExpanded", false);

    private final StringProperty optionString =
            new SimpleStringProperty(this, "optionString", "");
    private final StringProperty cliError =
            new SimpleStringProperty(this, "cliError", "");
    private final StringProperty cliWarning =
            new SimpleStringProperty(this, "cliWarning", "");

    private final Map<String, OptionRow> rowsByFlag = new LinkedHashMap<>();

    private OptionsModel model;
    private List<OptionWarning> activeWarnings = List.of();
    private Region advancedHeader;
    private boolean syncingFromModel;

    public OptionsEditor() {
        this(OptionCatalog.describe("weka.filters.unsupervised.attribute.RemoveUseless"));
    }

    public OptionsEditor(SchemeDescriptor initialScheme) {
        Objects.requireNonNull(initialScheme, "initialScheme");

        schemeTitleLabel.getStyleClass().addAll("waka-subtitle", "waka-options-heading");
        schemeFqcnLabel.getStyleClass().addAll("waka-mono", "waka-caption", "waka-options-fqcn");

        VBox titleColumn = new VBox(2, schemeTitleLabel, schemeFqcnLabel);
        HBox.setHgrow(titleColumn, Priority.ALWAYS);

        resetAllButton.getStyleClass().add("waka-toolbar-button");
        resetAllButton.setTooltip(new Tooltip(Strings.get("options.resetAll.tooltip")));
        resetAllButton.setOnAction(event -> resetAll());

        HBox titleRow = new HBox(Geometry.SPACING * 3, titleColumn, resetAllButton);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        schemeSummaryLabel.getStyleClass().addAll("waka-body-small", "waka-options-summary");
        schemeSummaryLabel.setWrapText(true);

        VBox headerBlock = new VBox(Geometry.SPACING * 2, titleRow, schemeSummaryLabel);
        headerBlock.getStyleClass().add("waka-options-header");

        FontIcon cliErrorIcon = new FontIcon(Feather.ALERT_CIRCLE);
        cliErrorIcon.getStyleClass().add("waka-toolbar-error-icon");
        cliErrorLabel.getStyleClass().addAll("waka-caption", "waka-toolbar-error-text");
        cliErrorLabel.setWrapText(true);
        HBox.setHgrow(cliErrorLabel, Priority.ALWAYS);

        cliErrorBanner.getStyleClass().add("waka-options-cli-error");
        cliErrorBanner.setAlignment(Pos.CENTER_LEFT);
        cliErrorBanner.getChildren().setAll(cliErrorIcon, cliErrorLabel);
        refreshCliErrorBanner("");

        cliError.addListener((obs, oldErr, newErr) -> refreshCliErrorBanner(newErr));

        FontIcon cliWarningIcon = new FontIcon(Feather.ALERT_TRIANGLE);
        cliWarningIcon.getStyleClass().add("waka-toolbar-warning-icon");
        cliWarningLabel.getStyleClass().addAll("waka-caption", "waka-toolbar-warning-text");
        cliWarningLabel.setWrapText(true);
        HBox.setHgrow(cliWarningLabel, Priority.ALWAYS);

        cliWarningBanner.getStyleClass().add("waka-options-cli-warning");
        cliWarningBanner.setAlignment(Pos.CENTER_LEFT);
        cliWarningBanner.getChildren().setAll(cliWarningIcon, cliWarningLabel);
        refreshCliWarningBanner("");

        cliWarning.addListener((obs, oldWarn, newWarn) -> refreshCliWarningBanner(newWarn));

        formContainer.getStyleClass().add("waka-options-form");
        formContainer.setSpacing(Geometry.SPACING * 2);
        formContainer.setMaxWidth(Double.MAX_VALUE);

        page.getStyleClass().add("waka-options-page");
        page.getChildren().setAll(headerBlock, cliErrorBanner, cliWarningBanner, formContainer);

        scrollPane.getStyleClass().add("waka-options-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setContent(page);

        hostedPanel = new HostedPanel("options", Strings.get("options.title"), scrollPane);

        setScheme(initialScheme);
    }

    /** The root scrollable region of the options editor. */
    public Region region() {
        return scrollPane;
    }

    /** The {@link HostedPanel} registered with {@link waka.app.shell.HostedPanelHost}. */
    public HostedPanel hostedPanel() {
        return hostedPanel;
    }

    /** Replaces the active scheme, rebuilds the form, and emits its default option string. */
    public void setScheme(SchemeDescriptor scheme) {
        Objects.requireNonNull(scheme, "scheme");
        this.model = new OptionsModel(scheme);
        this.advancedExpanded.set(false);
        this.cliError.set("");

        schemeTitleLabel.setText(scheme.displayName());
        schemeFqcnLabel.setText(Strings.format("toolbar.schemeItem", scheme.category(), scheme.className()));
        boolean hasSummary = !scheme.summary().isBlank();
        schemeSummaryLabel.setText(scheme.summary());
        schemeSummaryLabel.setVisible(hasSummary);
        schemeSummaryLabel.setManaged(hasSummary);

        rebuildForm(scheme);
        applyWarnings(List.of());
        refreshRowStates();
        optionString.set(model.toOptionString());
    }

    /** Returns the active mutable options model backing the form. */
    public OptionsModel model() {
        return model;
    }

    /** Current canonical CLI option string synchronized with the toolbar. */
    public StringProperty optionStringProperty() {
        return optionString;
    }

    /** Current CLI validation error message, or {@code ""} when valid. */
    public StringProperty cliErrorProperty() {
        return cliError;
    }

    /** Current CLI warning summary when Weka dropped or modified options, or {@code ""} when none. */
    public StringProperty cliWarningProperty() {
        return cliWarning;
    }

    /**
     * Parses and applies {@code cli} onto {@link #model()}, refreshing form controls on success or
     * exposing the inline error message on failure.
     */
    public Optional<String> applyOptionString(String cli) {
        Objects.requireNonNull(cli, "cli");
        OptionApplyResult result = model.applyOptionStringDetailed(cli);
        if (result.error().isPresent()) {
            cliError.set(result.error().get());
            applyWarnings(List.of());
            return result.error();
        }
        cliError.set("");
        refreshControlsFromModel();
        applyWarnings(result.warnings());
        refreshRowStates();
        optionString.set(result.effectiveOptionString());
        return Optional.empty();
    }

    /** Resets all options in the current scheme back to their default values. */
    public void resetAll() {
        model.resetToDefaults();
        cliError.set("");
        refreshControlsFromModel();
        applyWarnings(List.of());
        refreshRowStates();
        optionString.set(model.toOptionString());
    }

    /** Resets a single option back to its default value. */
    public void resetOption(String flag) {
        OptionSpec spec = model.scheme().findOption(flag)
                .orElseThrow(() -> new IllegalArgumentException("Unknown option flag: " + flag));
        model.setValue(spec.flag(), spec.defaultValue());
        cliError.set("");

        OptionRow row = rowsByFlag.get(spec.flag());
        if (row != null) {
            syncingFromModel = true;
            try {
                row.applyModelValue(spec.defaultValue());
                row.clearError();
            } finally {
                syncingFromModel = false;
            }
        }
        applyWarnings(model.refreshWarnings());
        refreshRowStates();
        optionString.set(model.toOptionString());
    }

    /** Returns the JavaFX input control created for {@code flag}, or {@code null} if absent. */
    public Node controlFor(String flag) {
        OptionRow row = findRow(flag);
        return row != null ? row.control : null;
    }

    /** Returns the inline validation error label for {@code flag}, or {@code null} if absent. */
    public Label errorLabelFor(String flag) {
        OptionRow row = findRow(flag);
        return row != null ? row.errorLabel : null;
    }

    /** Returns the inline warning label for {@code flag}, or {@code null} if absent. */
    public Label warningLabelFor(String flag) {
        OptionRow row = findRow(flag);
        return row != null ? row.warningLabel : null;
    }

    /** Returns the reset-to-default button for {@code flag}, or {@code null} if absent. */
    public Button resetButtonFor(String flag) {
        OptionRow row = findRow(flag);
        return row != null ? row.resetButton : null;
    }

    /** Returns the Reset All button in the scheme header. */
    public Button resetAllButton() {
        return resetAllButton;
    }

    /** Returns whether {@code flag}'s row currently displays its modified marker. */
    public boolean isRowModified(String flag) {
        OptionRow row = findRow(flag);
        return row != null && row.modifiedBadge.isVisible();
    }

    /** Returns the inline CLI error label displayed in the editor header. */
    public Label cliErrorLabel() {
        return cliErrorLabel;
    }

    /** Returns the inline CLI warning label displayed in the editor header. */
    public Label cliWarningLabel() {
        return cliWarningLabel;
    }

    /** Returns the active non-fatal option warnings currently shown in the editor. */
    public List<OptionWarning> activeWarnings() {
        return activeWarnings;
    }

    /** Returns the collapsible advanced section header, or {@code null} if the scheme has none. */
    public Region advancedHeader() {
        return advancedHeader;
    }

    /** Whether the collapsible advanced options section is currently expanded. */
    public BooleanProperty advancedExpandedProperty() {
        return advancedExpanded;
    }

    /** Ordered list of all {@link OptionSpec} rows rendered for the active scheme. */
    public List<OptionSpec> renderedSpecs() {
        List<OptionSpec> specs = new ArrayList<>(rowsByFlag.size());
        for (OptionRow row : rowsByFlag.values()) {
            specs.add(row.spec);
        }
        return List.copyOf(specs);
    }

    private OptionRow findRow(String flag) {
        Objects.requireNonNull(flag, "flag");
        Optional<OptionSpec> spec = model.scheme().findOption(flag);
        return spec.map(s -> rowsByFlag.get(s.flag())).orElse(null);
    }

    private void rebuildForm(SchemeDescriptor scheme) {
        formContainer.getChildren().clear();
        rowsByFlag.clear();
        advancedHeader = null;

        List<OptionSpec> basic = scheme.basicOptions();
        List<OptionSpec> advanced = scheme.advancedOptions();

        if (basic.isEmpty() && advanced.isEmpty()) {
            Label empty = new Label(Strings.get("options.noOptions"));
            empty.getStyleClass().addAll("waka-body-small", "waka-options-empty");
            formContainer.getChildren().add(empty);
            return;
        }

        Label basicLabel = new Label(Strings.get("options.basicSection"));
        basicLabel.getStyleClass().addAll("waka-body-small", "waka-options-section-label");
        formContainer.getChildren().add(basicLabel);

        if (basic.isEmpty()) {
            Label noBasic = new Label(Strings.get("options.noBasicOptions"));
            noBasic.getStyleClass().addAll("waka-body-small", "waka-options-empty");
            noBasic.setWrapText(true);
            formContainer.getChildren().add(noBasic);
        } else {
            for (OptionSpec spec : basic) {
                OptionRow row = createRow(spec);
                rowsByFlag.put(spec.flag(), row);
                formContainer.getChildren().add(row.card);
            }
        }

        if (!advanced.isEmpty()) {
            formContainer.getChildren().add(buildAdvancedSection(advanced));
        }
    }

    private Region buildAdvancedSection(List<OptionSpec> advancedSpecs) {
        FontIcon chevron = new FontIcon(Feather.CHEVRON_RIGHT);
        chevron.getStyleClass().add("waka-options-advanced-chevron");

        Label title = new Label(Strings.format("options.advancedSection", advancedSpecs.size()));
        title.getStyleClass().addAll("waka-body-small", "waka-options-advanced-title");
        HBox.setHgrow(title, Priority.ALWAYS);

        HBox header = new HBox(chevron, title);
        header.getStyleClass().add("waka-options-advanced-head");
        header.setAlignment(Pos.CENTER_LEFT);
        header.setAccessibleText(Strings.get("options.advancedToggle"));
        header.setOnMouseClicked(event -> advancedExpanded.set(!advancedExpanded.get()));
        this.advancedHeader = header;

        VBox body = new VBox();
        body.getStyleClass().add("waka-options-advanced-body");
        for (OptionSpec spec : advancedSpecs) {
            OptionRow row = createRow(spec);
            rowsByFlag.put(spec.flag(), row);
            body.getChildren().add(row.card);
        }

        Runnable refreshExpanded = () -> {
            boolean expanded = advancedExpanded.get();
            body.setVisible(expanded);
            body.setManaged(expanded);
            chevron.setIconCode(expanded ? Feather.CHEVRON_DOWN : Feather.CHEVRON_RIGHT);
        };
        advancedExpanded.addListener((obs, wasExpanded, isExpanded) -> refreshExpanded.run());
        refreshExpanded.run();

        VBox section = new VBox(header, body);
        section.getStyleClass().add("waka-options-advanced");
        section.setMaxWidth(Double.MAX_VALUE);
        return section;
    }

    private OptionRow createRow(OptionSpec spec) {
        Label title = new Label(spec.displayName());
        title.getStyleClass().addAll("waka-body-small", "waka-option-title");

        Label flagBadge = new Label(spec.cliFlag());
        flagBadge.getStyleClass().add("waka-option-flag");

        Label modifiedBadge = new Label(Strings.get("options.modified"));
        modifiedBadge.getStyleClass().add("waka-option-modified-badge");

        HBox titleLine = new HBox(Geometry.SPACING * 2, title, flagBadge, modifiedBadge);
        titleLine.setAlignment(Pos.CENTER_LEFT);

        Label description = new Label(spec.description());
        description.getStyleClass().addAll("waka-caption", "waka-option-desc");
        description.setWrapText(true);
        boolean hasDesc = !spec.description().isBlank();
        description.setVisible(hasDesc);
        description.setManaged(hasDesc);

        Button resetBtn = createResetButton(spec);
        Label errorLabel = new Label();
        errorLabel.getStyleClass().addAll("waka-caption", "waka-option-error");
        errorLabel.setWrapText(true);
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);

        Label warningLabel = new Label();
        warningLabel.getStyleClass().addAll("waka-caption", "waka-option-warning");
        warningLabel.setWrapText(true);
        warningLabel.setVisible(false);
        warningLabel.setManaged(false);

        Node control = createControl(spec);
        OptionRow row = new OptionRow(spec, control, modifiedBadge, resetBtn, errorLabel, warningLabel);

        if (spec.kind() == OptionKind.NESTED_SCHEME) {
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            titleLine.getChildren().addAll(spacer, resetBtn);
            row.card.getChildren().setAll(titleLine, description, control, errorLabel, warningLabel);
        } else {
            VBox textColumn = new VBox(2, titleLine, description);
            HBox.setHgrow(textColumn, Priority.ALWAYS);

            HBox controlsBox = new HBox(Geometry.SPACING * 2, control, resetBtn);
            controlsBox.setAlignment(Pos.CENTER_RIGHT);

            HBox mainLine = new HBox(Geometry.SPACING * 3, textColumn, controlsBox);
            mainLine.setAlignment(Pos.CENTER_LEFT);
            row.card.getChildren().setAll(mainLine, errorLabel, warningLabel);
        }

        syncingFromModel = true;
        try {
            row.applyModelValue(model.valueOf(spec.flag()));
        } finally {
            syncingFromModel = false;
        }
        return row;
    }

    private Button createResetButton(OptionSpec spec) {
        FontIcon icon = new FontIcon(Feather.ROTATE_CCW);
        Button button = new Button();
        button.setGraphic(icon);
        button.getStyleClass().addAll("waka-icon-btn", "waka-option-reset-btn");
        button.setMinSize(26, 26);
        button.setPrefSize(26, 26);
        button.setMaxSize(26, 26);
        button.setAccessibleText(Strings.format("options.resetOptionNamed", spec.displayName()));
        String tip = spec.defaultValue().isBlank()
                ? Strings.get("options.resetOption")
                : Strings.format("options.defaultHint", spec.defaultValue());
        button.setTooltip(new Tooltip(tip));
        button.setOnAction(event -> resetOption(spec.flag()));
        return button;
    }

    private Node createControl(OptionSpec spec) {
        return switch (spec.kind()) {
            case BOOLEAN -> createCheckBox(spec);
            case INT, DOUBLE -> createNumberField(spec);
            case STRING -> createStringField(spec);
            case CHOICE -> spec.choices().isEmpty()
                    ? createStringField(spec)
                    : createComboBox(spec);
            case NESTED_SCHEME -> createNestedField(spec);
        };
    }

    private CheckBox createCheckBox(OptionSpec spec) {
        CheckBox checkBox = new CheckBox();
        checkBox.getStyleClass().add("waka-option-checkbox");
        checkBox.setAccessibleText(spec.displayName());
        checkBox.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
            if (!syncingFromModel) {
                handleImmediateEdit(spec, isSelected ? "true" : "false");
            }
        });
        return checkBox;
    }

    private TextField createNumberField(OptionSpec spec) {
        TextField field = new TextField();
        field.getStyleClass().addAll("waka-mono", "waka-option-input", "waka-option-number");
        field.setPrefWidth(NUMBER_FIELD_WIDTH);
        field.setMaxWidth(NUMBER_FIELD_WIDTH);
        field.setAccessibleText(spec.displayName());
        attachTextListener(spec, field);
        return field;
    }

    private TextField createStringField(OptionSpec spec) {
        TextField field = new TextField();
        field.getStyleClass().addAll("waka-option-input", "waka-option-text");
        field.setPrefWidth(TEXT_FIELD_WIDTH);
        field.setMaxWidth(TEXT_FIELD_WIDTH);
        field.setAccessibleText(spec.displayName());
        attachTextListener(spec, field);
        return field;
    }

    private TextField createNestedField(OptionSpec spec) {
        TextField field = new TextField();
        field.getStyleClass().addAll("waka-mono", "waka-option-input", "waka-option-nested");
        field.setMaxWidth(Double.MAX_VALUE);
        field.setAccessibleText(spec.displayName());
        attachTextListener(spec, field);
        return field;
    }

    private ComboBox<OptionChoice> createComboBox(OptionSpec spec) {
        ComboBox<OptionChoice> combo = new ComboBox<>(FXCollections.observableArrayList(spec.choices()));
        combo.getStyleClass().add("waka-option-combo");
        combo.setPrefWidth(COMBO_WIDTH);
        combo.setMaxWidth(COMBO_WIDTH);
        combo.setAccessibleText(spec.displayName());
        combo.setConverter(new StringConverter<>() {
            @Override
            public String toString(OptionChoice choice) {
                return choice == null ? "" : choice.label();
            }

            @Override
            public OptionChoice fromString(String string) {
                return null;
            }
        });
        combo.valueProperty().addListener((obs, oldChoice, newChoice) -> {
            if (!syncingFromModel && newChoice != null) {
                handleImmediateEdit(spec, newChoice.value());
            }
        });
        return combo;
    }

    private void attachTextListener(OptionSpec spec, TextField field) {
        field.textProperty().addListener((obs, oldText, newText) -> {
            if (!syncingFromModel) {
                handleTextEdit(spec, newText == null ? "" : newText);
            }
        });
    }

    private void handleImmediateEdit(OptionSpec spec, String value) {
        OptionRow row = rowsByFlag.get(spec.flag());
        String previous = model.valueOf(spec.flag());
        model.setValue(spec.flag(), value);
        Optional<String> err = model.validate();
        if (err.isPresent()) {
            model.setValue(spec.flag(), previous);
            if (row != null) {
                row.showError(err.get());
            }
            return;
        }
        if (row != null) {
            row.clearError();
        }
        cliError.set("");
        applyWarnings(model.refreshWarnings());
        refreshRowStates();
        optionString.set(model.toOptionString());
    }

    private void handleTextEdit(OptionSpec spec, String rawText) {
        OptionRow row = rowsByFlag.get(spec.flag());
        Optional<String> fieldErr = OptionCodec.validateOption(spec, rawText);
        if (fieldErr.isPresent()) {
            if (row != null) {
                row.showError(fieldErr.get());
            }
            refreshRowStates();
            return;
        }

        String previous = model.valueOf(spec.flag());
        model.setValue(spec.flag(), rawText);
        Optional<String> modelErr = model.validate();
        if (modelErr.isPresent()) {
            model.setValue(spec.flag(), previous);
            if (row != null) {
                row.showError(modelErr.get());
            }
            refreshRowStates();
            return;
        }

        if (row != null) {
            row.clearError();
        }
        cliError.set("");
        applyWarnings(model.refreshWarnings());
        refreshRowStates();
        optionString.set(model.toOptionString());
    }

    private void refreshControlsFromModel() {
        syncingFromModel = true;
        try {
            for (OptionRow row : rowsByFlag.values()) {
                row.applyModelValue(model.valueOf(row.spec.flag()));
                row.clearError();
            }
        } finally {
            syncingFromModel = false;
        }
        refreshRowStates();
    }

    private void refreshRowStates() {
        boolean anyModifiedOrInvalid = false;
        for (OptionRow row : rowsByFlag.values()) {
            boolean modified = model.isModified(row.spec.flag()) || row.hasError();
            row.setModifiedVisual(modified);
            if (modified) {
                anyModifiedOrInvalid = true;
            }
        }
        resetAllButton.setDisable(!anyModifiedOrInvalid && cliError.get().isBlank());
    }

    private void applyWarnings(List<OptionWarning> warnings) {
        this.activeWarnings = warnings == null ? List.of() : List.copyOf(warnings);
        Map<String, String> byFlag = new LinkedHashMap<>();
        List<String> messages = new ArrayList<>(this.activeWarnings.size());
        for (OptionWarning warning : this.activeWarnings) {
            byFlag.putIfAbsent(warning.flag(), warning.message());
            messages.add(warning.message());
        }
        for (OptionRow row : rowsByFlag.values()) {
            String msg = byFlag.get(row.spec.flag());
            if (msg != null && !msg.isBlank()) {
                row.showWarning(msg);
            } else {
                row.clearWarning();
            }
        }
        cliWarning.set(String.join(" ", messages));
    }

    private void refreshCliErrorBanner(String message) {
        boolean hasError = message != null && !message.isBlank();
        cliErrorLabel.setText(hasError ? message : "");
        cliErrorLabel.setVisible(hasError);
        cliErrorLabel.setManaged(hasError);
        cliErrorBanner.setVisible(hasError);
        cliErrorBanner.setManaged(hasError);
    }

    private void refreshCliWarningBanner(String message) {
        boolean hasWarning = message != null && !message.isBlank();
        cliWarningLabel.setText(hasWarning ? message : "");
        cliWarningLabel.setVisible(hasWarning);
        cliWarningLabel.setManaged(hasWarning);
        cliWarningBanner.setVisible(hasWarning);
        cliWarningBanner.setManaged(hasWarning);
    }

    private static final class OptionRow {

        private final VBox card = new VBox(Geometry.SPACING);
        private final OptionSpec spec;
        private final Node control;
        private final Label modifiedBadge;
        private final Button resetButton;
        private final Label errorLabel;
        private final Label warningLabel;

        private OptionRow(
                OptionSpec spec,
                Node control,
                Label modifiedBadge,
                Button resetButton,
                Label errorLabel,
                Label warningLabel) {
            this.spec = spec;
            this.control = control;
            this.modifiedBadge = modifiedBadge;
            this.resetButton = resetButton;
            this.errorLabel = errorLabel;
            this.warningLabel = warningLabel;

            card.getStyleClass().add("waka-option-row");
            card.setMaxWidth(Double.MAX_VALUE);
        }

        private void applyModelValue(String value) {
            switch (control) {
                case CheckBox checkBox -> checkBox.setSelected("true".equalsIgnoreCase(value));
                case TextField field -> {
                    if (!Objects.equals(field.getText(), value)) {
                        field.setText(value);
                    }
                }
                case ComboBox<?> rawCombo -> {
                    @SuppressWarnings("unchecked")
                    ComboBox<OptionChoice> combo = (ComboBox<OptionChoice>) rawCombo;
                    OptionChoice match = null;
                    for (OptionChoice choice : combo.getItems()) {
                        if (choice.value().equals(value)) {
                            match = choice;
                            break;
                        }
                    }
                    if (match == null && !combo.getItems().isEmpty()) {
                        match = combo.getItems().getFirst();
                    }
                    combo.setValue(match);
                }
                default -> {
                }
            }
        }

        private void setModifiedVisual(boolean modified) {
            card.getStyleClass().remove("waka-option-row-modified");
            if (modified) {
                card.getStyleClass().add("waka-option-row-modified");
            }
            modifiedBadge.setVisible(modified);
            modifiedBadge.setManaged(modified);
            resetButton.setDisable(!modified);
        }

        private void showError(String message) {
            clearWarning();
            errorLabel.setText(message);
            errorLabel.setVisible(true);
            errorLabel.setManaged(true);
            if (!control.getStyleClass().contains("waka-input-error")) {
                control.getStyleClass().add("waka-input-error");
            }
        }

        private void clearError() {
            errorLabel.setText("");
            errorLabel.setVisible(false);
            errorLabel.setManaged(false);
            control.getStyleClass().remove("waka-input-error");
        }

        private void showWarning(String message) {
            warningLabel.setText(message);
            warningLabel.setVisible(true);
            warningLabel.setManaged(true);
            if (!control.getStyleClass().contains("waka-input-warn")) {
                control.getStyleClass().add("waka-input-warn");
            }
        }

        private void clearWarning() {
            warningLabel.setText("");
            warningLabel.setVisible(false);
            warningLabel.setManaged(false);
            control.getStyleClass().remove("waka-input-warn");
        }

        private boolean hasError() {
            return errorLabel.isVisible();
        }
    }
}
