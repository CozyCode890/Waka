package waka.app.shell;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import waka.app.Geometry;
import waka.app.options.SchemePicker;
import waka.core.i18n.Strings;
import waka.core.options.OptionCatalog;
import waka.core.options.SchemeDescriptor;

/**
 * The per-task action row, 40px tall, holding 28px controls.
 *
 * <p>Holds the scheme selector button, the always-visible editable mono option string, and the
 * fixed Apply / Stop button pair. Apply and Stop stay inert (no {@code onAction}) until S03
 * wires task execution.
 */
public final class Toolbar {

    private static final String DEFAULT_SCHEME_CLASS =
            "weka.filters.unsupervised.attribute.RemoveUseless";

    /** Caps the field at 300px so a wide window does not stretch it. */
    private static final double OPTION_FIELD_MAX_WIDTH = 300;

    private final HBox row = new HBox();
    private final HBox errorBar = new HBox();
    private final Label errorLabel = new Label();
    private final HBox warningBar = new HBox();
    private final Label warningLabel = new Label();

    private final ObjectProperty<SchemeDescriptor> scheme = new SimpleObjectProperty<>(
            this, "scheme", OptionCatalog.describe(DEFAULT_SCHEME_CLASS));
    private final Button schemeButton = new Button();
    private final SchemePicker schemePicker = new SchemePicker();

    private final TextField optionField = new TextField(Strings.get("toolbar.defaultOptions"));
    private final Button applyButton = new Button(Strings.get("toolbar.apply"));
    private final Button stopButton = new Button(Strings.get("toolbar.stop"));

    private final BooleanProperty running = new SimpleBooleanProperty(this, "running", false);

    public Toolbar() {
        row.getStyleClass().add("waka-toolbar");
        row.setAccessibleText(Strings.get("shell.toolbar"));
        row.setMinHeight(Geometry.TOOLBAR_HEIGHT);
        row.setPrefHeight(Geometry.TOOLBAR_HEIGHT);
        row.setMaxHeight(Geometry.TOOLBAR_HEIGHT);
        row.setAlignment(Pos.CENTER_LEFT);

        FontIcon chevron = new FontIcon(Feather.CHEVRON_DOWN);
        chevron.getStyleClass().add("waka-scheme-chevron");
        schemeButton.setGraphic(chevron);
        schemeButton.setContentDisplay(ContentDisplay.RIGHT);
        schemeButton.setGraphicTextGap(6);
        schemeButton.getStyleClass().addAll("waka-toolbar-button", "waka-scheme-button");
        schemeButton.setAccessibleText(Strings.get("toolbar.chooseScheme"));
        schemeButton.setTooltip(new Tooltip(Strings.get("toolbar.chooseScheme")));
        fixToControlHeight(schemeButton);
        updateSchemeButtonText(scheme.get());
        schemeButton.setOnAction(event -> schemePicker.showBelow(schemeButton, scheme.get()));
        scheme.addListener((obs, oldScheme, newScheme) -> updateSchemeButtonText(newScheme));

        optionField.getStyleClass().addAll("waka-mono", "waka-option-string");
        optionField.setAccessibleText(Strings.get("toolbar.optionField.accessible"));
        optionField.setPromptText(Strings.get("toolbar.optionField.prompt"));
        fixToControlHeight(optionField);
        optionField.setMaxWidth(OPTION_FIELD_MAX_WIDTH);
        HBox.setHgrow(optionField, Priority.ALWAYS);

        applyButton.getStyleClass().add("waka-toolbar-button");
        stopButton.getStyleClass().add("waka-toolbar-button");
        fixToControlHeight(applyButton);
        fixToControlHeight(stopButton);

        row.getChildren().setAll(schemeButton, optionField, applyButton, stopButton);

        FontIcon errorIcon = new FontIcon(Feather.ALERT_CIRCLE);
        errorIcon.getStyleClass().add("waka-toolbar-error-icon");
        errorLabel.getStyleClass().addAll("waka-caption", "waka-toolbar-error-text");
        errorLabel.setWrapText(true);
        HBox.setHgrow(errorLabel, Priority.ALWAYS);

        errorBar.getStyleClass().add("waka-toolbar-error-bar");
        errorBar.setAlignment(Pos.CENTER_LEFT);
        errorBar.getChildren().setAll(errorIcon, errorLabel);
        setCliError("");

        FontIcon warningIcon = new FontIcon(Feather.ALERT_TRIANGLE);
        warningIcon.getStyleClass().add("waka-toolbar-warning-icon");
        warningLabel.getStyleClass().addAll("waka-caption", "waka-toolbar-warning-text");
        warningLabel.setWrapText(true);
        HBox.setHgrow(warningLabel, Priority.ALWAYS);

        warningBar.getStyleClass().add("waka-toolbar-warning-bar");
        warningBar.setAlignment(Pos.CENTER_LEFT);
        warningBar.getChildren().setAll(warningIcon, warningLabel);
        setCliWarning("");

        running.addListener((property, wasRunning, isRunning) -> showRunState());
        showRunState();
    }

    /** The row to place into the document area, under the segmented bar. */
    public Region region() {
        return row;
    }

    /** Non-modal inline error strip placed immediately below {@link #region()} when CLI parsing fails. */
    public Region errorRegion() {
        return errorBar;
    }

    /** Inline label showing the current CLI option parsing error, if any. */
    public Label errorLabel() {
        return errorLabel;
    }

    /** Non-modal inline warning strip placed below {@link #region()} when Weka drops or adjusts options. */
    public Region warningRegion() {
        return warningBar;
    }

    /** Inline label showing the current CLI option warning, if any. */
    public Label warningLabel() {
        return warningLabel;
    }

    /** The 28px button to the left of {@link #optionField()} that opens the scheme picker. */
    public Button schemeButton() {
        return schemeButton;
    }

    /** The built-in scheme menu opened by {@link #schemeButton()}. */
    public SchemePicker schemePicker() {
        return schemePicker;
    }

    /** Active scheme descriptor bound to the options editor. */
    public ObjectProperty<SchemeDescriptor> schemeProperty() {
        return scheme;
    }

    public SchemeDescriptor scheme() {
        return scheme.get();
    }

    /** The editable mono option string. */
    public TextField optionField() {
        return optionField;
    }

    /** Accent while idle, grey while a scheme is running. */
    public Button applyButton() {
        return applyButton;
    }

    /** The other half. Grey while idle, accent while a scheme is running. */
    public Button stopButton() {
        return stopButton;
    }

    /**
     * Whether a scheme is running, which is the only thing that moves the pair between its two
     * states. Nothing in S01/S02 sets it; S03 does, when there is a run to report.
     */
    public BooleanProperty runningProperty() {
        return running;
    }

    public boolean isRunning() {
        return running.get();
    }

    /** Shows or clears the inline CLI error below the toolbar option field. */
    public void setCliError(String error) {
        boolean hasError = error != null && !error.isBlank();
        errorLabel.setText(hasError ? error : "");
        errorLabel.setVisible(hasError);
        errorLabel.setManaged(hasError);
        errorBar.setVisible(hasError);
        errorBar.setManaged(hasError);
        optionField.getStyleClass().remove("waka-input-error");
        if (hasError) {
            optionField.getStyleClass().add("waka-input-error");
        }
    }

    /** Shows or clears the inline CLI warning below the toolbar option field. */
    public void setCliWarning(String warning) {
        boolean hasWarning = warning != null && !warning.isBlank();
        warningLabel.setText(hasWarning ? warning : "");
        warningLabel.setVisible(hasWarning);
        warningLabel.setManaged(hasWarning);
        warningBar.setVisible(hasWarning);
        warningBar.setManaged(hasWarning);
        optionField.getStyleClass().remove("waka-input-warn");
        if (hasWarning) {
            optionField.getStyleClass().add("waka-input-warn");
        }
    }

    private void updateSchemeButtonText(SchemeDescriptor descriptor) {
        if (descriptor != null) {
            schemeButton.setText(descriptor.displayName());
        }
    }

    /**
     * Give one control the 28px height for controls inside a 40px toolbar.
     *
     * <p>Pinned at all three of min, pref and max rather than only pref: a {@code Button} grows to
     * fit its own font and padding, so a pref alone is a suggestion the control is free to ignore,
     * and the row would come out right on this machine and wrong on the next font.
     */
    private static void fixToControlHeight(Region control) {
        control.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
    }

    /**
     * Put the accent on whichever of the pair is the live one.
     *
     * <p>Both buttons keep their place in the row in both states, rather than showing Stop only
     * while running, so this only ever exchanges style classes and never touches the children of
     * {@link #row}.
     */
    private void showRunState() {
        boolean isRunning = running.get();
        markPrimary(applyButton, !isRunning);
        markPrimary(stopButton, isRunning);
    }

    private static void markPrimary(Button button, boolean primary) {
        button.getStyleClass().removeAll("waka-toolbar-button-primary", "waka-toolbar-button-idle");
        button.getStyleClass().add(primary ? "waka-toolbar-button-primary" : "waka-toolbar-button-idle");
    }
}
