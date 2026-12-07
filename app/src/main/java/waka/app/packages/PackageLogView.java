package waka.app.packages;

import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;

import waka.app.Geometry;
import waka.core.i18n.Strings;

/**
 * Live package manager log pane hosted inside the {@code Package Log} tab of
 * {@link waka.app.shell.BottomPanel}.
 *
 * <p>Displays the localized empty state until the first log line arrives, then switches to a
 * read-only {@code Consolas} {@link TextArea} with a clear action, batching background lines onto
 * the JavaFX application thread via {@link ConcurrentLinkedQueue} and {@link Platform#runLater}.
 */
public final class PackageLogView {

    private static final int MAX_OUTPUT_CHARS = 200_000;
    private static final int DEFAULT_OUTPUT_ROWS = 4;

    private final StackPane root = new StackPane();
    private final VBox emptyState = new VBox();
    private final VBox logPane = new VBox();
    private final TextArea outputArea = new TextArea();
    private final Button clearButton = new Button(Strings.get("packages.log.clear"));

    private final ConcurrentLinkedQueue<String> pendingLines = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean flushScheduled = new AtomicBoolean(false);

    public PackageLogView() {
        FontIcon emptyIcon = new FontIcon(Feather.PACKAGE);
        emptyIcon.getStyleClass().add("waka-bottom-empty-icon");

        Label emptyTitle = new Label(Strings.get("bottomPanel.packageLog.emptyTitle"));
        emptyTitle.getStyleClass().addAll("waka-body-small", "waka-bottom-empty-title");
        emptyTitle.setTextAlignment(TextAlignment.CENTER);

        Label emptyBody = new Label(Strings.get("bottomPanel.packageLog.emptyBody"));
        emptyBody.getStyleClass().addAll("waka-caption", "waka-bottom-empty-body");
        emptyBody.setWrapText(true);
        emptyBody.setTextAlignment(TextAlignment.CENTER);

        emptyState.getStyleClass().add("waka-bottom-empty");
        emptyState.setAlignment(Pos.CENTER);
        emptyState.setSpacing(Geometry.SPACING * 2);
        emptyState.getChildren().setAll(emptyIcon, emptyTitle, emptyBody);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        clearButton.getStyleClass().add("waka-toolbar-button");
        fixToControlHeight(clearButton);
        clearButton.setOnAction(event -> clear());

        HBox controlBar = new HBox(Geometry.SPACING * 2, spacer, clearButton);
        controlBar.getStyleClass().add("waka-package-log-bar");
        controlBar.setAlignment(Pos.CENTER_RIGHT);

        Region divider = new Region();
        divider.getStyleClass().add("waka-divider");
        divider.setMinHeight(1);
        divider.setPrefHeight(1);
        divider.setMaxHeight(1);
        divider.setMaxWidth(Double.MAX_VALUE);

        outputArea.getStyleClass().addAll(
                "waka-mono", "waka-terminal-output", "waka-package-log-output");
        outputArea.setEditable(false);
        outputArea.setWrapText(true);
        outputArea.setMinHeight(0);
        outputArea.setPrefRowCount(DEFAULT_OUTPUT_ROWS);
        outputArea.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        outputArea.setAccessibleText(Strings.get("packages.log.output.accessible"));
        VBox.setVgrow(outputArea, Priority.ALWAYS);

        logPane.getStyleClass().add("waka-package-log");
        logPane.setMinHeight(0);
        logPane.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        logPane.getChildren().setAll(controlBar, divider, outputArea);

        root.getStyleClass().add("waka-package-log-root");
        root.setMinHeight(0);
        root.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        root.getChildren().setAll(emptyState, logPane);

        showEmptyState(true);
    }

    /** Root region hosted in {@link waka.app.shell.BottomPanel}. */
    public Region region() {
        return root;
    }

    /** Appends one log line from any thread, switching out of the empty state on first line. */
    public void appendLine(String line) {
        if (line == null) {
            return;
        }
        pendingLines.add(line);
        if (Platform.isFxApplicationThread()) {
            flushPendingLines();
        } else if (flushScheduled.compareAndSet(false, true)) {
            Platform.runLater(this::flushPendingLines);
        }
    }

    /** Clears all log text and restores the empty state. */
    public void clear() {
        pendingLines.clear();
        runOnFx(() -> {
            if (pendingLines.isEmpty()) {
                outputArea.clear();
                showEmptyState(true);
            }
        });
    }

    /** Read-only monospace output area showing package manager activity logs. */
    public TextArea outputArea() {
        return outputArea;
    }

    /** Button clearing the package log and returning to the empty state. */
    public Button clearButton() {
        return clearButton;
    }

    private void flushPendingLines() {
        flushScheduled.set(false);
        if (pendingLines.isEmpty()) {
            return;
        }
        StringBuilder batch = new StringBuilder();
        String line;
        while ((line = pendingLines.poll()) != null) {
            batch.append(line).append('\n');
        }
        if (!batch.isEmpty()) {
            showEmptyState(false);
            appendTextOnFx(batch.toString());
        }
        if (!pendingLines.isEmpty() && flushScheduled.compareAndSet(false, true)) {
            Platform.runLater(this::flushPendingLines);
        }
    }

    private void appendTextOnFx(String text) {
        outputArea.appendText(text);
        int excess = outputArea.getLength() - MAX_OUTPUT_CHARS;
        if (excess > 0) {
            outputArea.deleteText(0, excess);
        }
        outputArea.positionCaret(outputArea.getLength());
    }

    private void showEmptyState(boolean empty) {
        emptyState.setVisible(empty);
        emptyState.setManaged(empty);
        logPane.setVisible(!empty);
        logPane.setManaged(!empty);
        outputArea.setVisible(!empty);
    }

    private static void fixToControlHeight(Region control) {
        control.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
    }

    private static void runOnFx(Runnable action) {
        Objects.requireNonNull(action, "action");
        if (Platform.isFxApplicationThread()) {
            action.run();
        } else {
            Platform.runLater(action);
        }
    }
}
