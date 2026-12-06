package waka.app.shell;

import java.util.Objects;

import javafx.animation.PauseTransition;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.util.Duration;

import waka.core.i18n.Strings;

/**
 * Non-modal bottom-right notification banner offering a single-click undo action.
 *
 * <p>Sits above the {@link StatusBar} inside {@link ShellFrame}'s overlay layer, displays a short
 * message alongside an Undo button, runs the undo callback when clicked, and automatically
 * dismisses itself after a configurable timeout.
 */
public final class UndoToast {

    /** Default lifetime before the toast hides itself when the user does not click Undo. */
    public static final Duration DEFAULT_TIMEOUT = Duration.seconds(5);

    private final HBox node = new HBox();
    private final Label messageLabel = new Label();
    private final Button undoButton = new Button();
    private final PauseTransition autoDismiss = new PauseTransition();
    private final BooleanProperty showing = new SimpleBooleanProperty(this, "showing", false);

    private Runnable onUndoAction;

    public UndoToast() {
        node.getStyleClass().add("waka-toast");
        node.setAlignment(Pos.CENTER_LEFT);
        node.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        node.setAccessibleText(Strings.get("shell.undoToast"));

        messageLabel.getStyleClass().addAll("waka-body-small", "waka-toast-message");

        undoButton.getStyleClass().addAll("waka-body-small", "waka-toast-undo");
        undoButton.setText(Strings.get("toast.undo"));
        undoButton.setAccessibleText(Strings.get("toast.undo"));
        undoButton.setOnAction(event -> triggerUndo());

        node.getChildren().setAll(messageLabel, undoButton);
        node.setVisible(false);
        node.setManaged(false);
    }

    /** The overlay node placed inside {@link ShellFrame}. */
    public Region region() {
        return node;
    }

    /** Displays the toast with {@link #DEFAULT_TIMEOUT}. */
    public void show(String message, Runnable onUndo) {
        show(message, onUndo, DEFAULT_TIMEOUT);
    }

    /** Displays the toast and automatically hides it after {@code timeout} if not undone first. */
    public void show(String message, Runnable onUndo, Duration timeout) {
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(onUndo, "onUndo");

        autoDismiss.stop();
        messageLabel.setText(message);
        onUndoAction = onUndo;
        showing.set(true);
        node.setVisible(true);
        node.setManaged(true);

        if (timeout != null && timeout.greaterThan(Duration.ZERO)) {
            autoDismiss.setDuration(timeout);
            autoDismiss.setOnFinished(event -> dismiss());
            autoDismiss.playFromStart();
        }
    }

    /** Hides the toast and cancels any pending auto-dismiss timer. */
    public void dismiss() {
        autoDismiss.stop();
        onUndoAction = null;
        showing.set(false);
        node.setVisible(false);
        node.setManaged(false);
    }

    public boolean isShowing() {
        return showing.get();
    }

    public BooleanProperty showingProperty() {
        return showing;
    }

    public Label messageLabel() {
        return messageLabel;
    }

    public Button undoButton() {
        return undoButton;
    }

    private void triggerUndo() {
        Runnable action = onUndoAction;
        dismiss();
        if (action != null) {
            action.run();
        }
    }
}
