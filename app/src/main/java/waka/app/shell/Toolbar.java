package waka.app.shell;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import waka.app.Geometry;

/**
 * S01-T17: the per-task action row, 40px tall, holding 28px controls.
 *
 * <p>Two things live here in S01, and both are drawn and inert - the stage's scope fence says so
 * in those words:
 *
 * <ul>
 *   <li><b>The Apply / Stop pair (G-013).</b> The user's own design, which replaced the proposal
 *       outright. They are a fixed pair that SWAPS STATE rather than appearing and disappearing:
 *       idle gives Apply the accent and leaves Stop grey, running does the reverse. Neither ever
 *       moves, which is the whole point of the verdict and is what
 *       {@code ToolbarTest} measures rather than merely reading the style classes back.</li>
 *   <li><b>The option string (G-008).</b> Always visible, in mono, and editable - never a
 *       read-only echo of a form. S02 generates the real options editor beside it and this field
 *       stays exactly where it is.</li>
 * </ul>
 *
 * <p>Inert means inert: neither button is given an {@code onAction}, because there is nothing in
 * S01 for either of them to do and a handler that silently does nothing is worse than none - it
 * reads as wired. {@link #runningProperty()} is the seam S03 drives when a scheme actually runs;
 * until then only a test flips it.
 *
 * <p>What this row does NOT hold, and deliberately: the W1 mockup also draws Open, Save as…, a
 * Filter caption, the scheme button and Undo in this strip. S01-T17's line names the Apply/Stop
 * pair and the option string and nothing else, and every one of those others is a surface that
 * loads a dataset or edits a scheme - which this stage's fence forbids. The scheme button in
 * particular is W2's to draw at S02 kickoff, even though §Components words G-008 as the option
 * string sitting "beside the scheme button".
 *
 * <p>Numbers:
 * <ul>
 *   <li>{@link Geometry#TOOLBAR_HEIGHT} (40px) and {@link Geometry#TOOLBAR_CONTROL_HEIGHT} (28px)
 *       are DESIGN.md §Geometry, LOCKED 2026-10-07.</li>
 *   <li>The 4px control radius is §Geometry {@code --r-ctl}, graded as G-017.</li>
 *   <li>The 16px side padding, the 8px gap between controls, 11px inside a button, 9px inside the
 *       field and the field's 300px ceiling are NOT graded. They are the W1 mockup's own values
 *       and every one is a multiple of the 4px {@code --sp} step or a half of it. Say so rather
 *       than defending them - they are up for grading from the picture, the same route the
 *       {@code rail} and {@code doctabs} §Ledger rows took.</li>
 * </ul>
 */
public final class Toolbar {

    /**
     * What the field holds in S01.
     *
     * <p>Not a placeholder somebody invented: DESIGN.md §Components writes G-008 as
     * "Option string ({@code -M 99.0}) is always visible", so this exact string is the graded
     * example. S02 replaces it with the one the real options editor generates.
     */
    private static final String GRADED_OPTION_STRING = "-M 99.0";

    /**
     * The two words on the pair.
     *
     * <p>D-024 sends every visible string through the language pack from the first screen, and the
     * language pack is S01-T26. Until it exists these sit here as constants, the same holding
     * pattern {@link ExplorerTask} uses for Explorer's six words - one place per region for T26 to
     * come and collect.
     */
    private static final String APPLY_LABEL = "Apply";
    private static final String STOP_LABEL = "Stop";

    /** Not graded. The W1 mockup caps the field at 300px so a wide window does not stretch it. */
    private static final double OPTION_FIELD_MAX_WIDTH = 300;

    private final HBox row = new HBox();
    private final TextField optionField = new TextField(GRADED_OPTION_STRING);
    private final Button applyButton = new Button(APPLY_LABEL);
    private final Button stopButton = new Button(STOP_LABEL);

    private final BooleanProperty running = new SimpleBooleanProperty(this, "running", false);

    public Toolbar() {
        row.getStyleClass().add("waka-toolbar");
        row.setMinHeight(Geometry.TOOLBAR_HEIGHT);
        row.setPrefHeight(Geometry.TOOLBAR_HEIGHT);
        row.setMaxHeight(Geometry.TOOLBAR_HEIGHT);
        row.setAlignment(Pos.CENTER_LEFT);

        optionField.getStyleClass().addAll("waka-mono", "waka-option-string");
        fixToControlHeight(optionField);
        optionField.setMaxWidth(OPTION_FIELD_MAX_WIDTH);
        HBox.setHgrow(optionField, Priority.ALWAYS);

        applyButton.getStyleClass().add("waka-toolbar-button");
        stopButton.getStyleClass().add("waka-toolbar-button");
        fixToControlHeight(applyButton);
        fixToControlHeight(stopButton);

        row.getChildren().setAll(optionField, applyButton, stopButton);

        running.addListener((property, wasRunning, isRunning) -> showRunState());
        showRunState();
    }

    /** The row to place into the document area, under the segmented bar. */
    public Region region() {
        return row;
    }

    /** The editable mono option string (G-008). */
    public TextField optionField() {
        return optionField;
    }

    /** Half of G-013's pair. Accent while idle, grey while a scheme is running. */
    public Button applyButton() {
        return applyButton;
    }

    /** The other half. Grey while idle, accent while a scheme is running. */
    public Button stopButton() {
        return stopButton;
    }

    /**
     * Whether a scheme is running, which is the only thing that moves the pair between its two
     * states. Nothing in S01 sets it; S03 does, when there is a run to report.
     */
    public BooleanProperty runningProperty() {
        return running;
    }

    public boolean isRunning() {
        return running.get();
    }

    /**
     * Give one control the 28px §Geometry locks for things inside a 40px toolbar.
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
     * <p>Both buttons keep their place in the row in both states. G-013 is not "show Stop while
     * running"; it is "the control never moves or appears", so this only ever exchanges style
     * classes and never touches the children of {@link #row}.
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
