package waka.app.terminal;

import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import waka.app.Geometry;
import waka.core.engine.TerminalHandle;
import waka.core.engine.TerminalRunner;
import waka.core.i18n.Strings;

/**
 * Interactive command runner hosted inside the {@code Terminal} tab of
 * {@link waka.app.shell.BottomPanel}.
 *
 * <p>Delegates process lifecycle and stream draining to {@link TerminalRunner}, rendering
 * streamed stdout and stderr lines in a {@code Consolas} monospace {@link TextArea}.
 */
public final class TerminalView {

    private static final int MAX_OUTPUT_CHARS = 200_000;
    private static final int DEFAULT_OUTPUT_ROWS = 4;

    private final TerminalRunner runner = new TerminalRunner();
    private final VBox root = new VBox();
    private final TextField inputField = new TextField();
    private final TextArea outputArea = new TextArea();
    private final Button runButton = new Button(Strings.get("terminal.run"));
    private final Button stopButton = new Button(Strings.get("terminal.stop"));
    private final Button clearButton = new Button(Strings.get("terminal.clear"));

    private final ConcurrentLinkedQueue<String> pendingLines = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean flushScheduled = new AtomicBoolean(false);
    private final Object stateLock = new Object();

    private TerminalHandle activeHandle;
    private boolean stopRequested;
    private boolean disposed;

    public TerminalView() {
        Label promptLabel = new Label(Strings.get("terminal.prompt"));
        promptLabel.getStyleClass().addAll("waka-mono", "waka-terminal-prompt");

        inputField.getStyleClass().addAll("waka-mono", "waka-option-string", "waka-terminal-input");
        inputField.setPromptText(Strings.get("terminal.input.prompt"));
        inputField.setAccessibleText(Strings.get("terminal.input.accessible"));
        fixToControlHeight(inputField);
        inputField.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(inputField, Priority.ALWAYS);
        inputField.setOnAction(event -> executeCommand(inputField.getText()));

        runButton.getStyleClass().add("waka-toolbar-button");
        fixToControlHeight(runButton);
        runButton.setOnAction(event -> executeCommand(inputField.getText()));

        stopButton.getStyleClass().add("waka-toolbar-button");
        fixToControlHeight(stopButton);
        stopButton.setOnAction(event -> stopActiveCommand());

        clearButton.getStyleClass().add("waka-toolbar-button");
        fixToControlHeight(clearButton);
        clearButton.setOnAction(event -> outputArea.clear());

        HBox controlBar = new HBox(
                Geometry.SPACING * 2,
                promptLabel,
                inputField,
                runButton,
                stopButton,
                clearButton);
        controlBar.getStyleClass().add("waka-terminal-bar");
        controlBar.setAlignment(Pos.CENTER_LEFT);

        Region divider = new Region();
        divider.getStyleClass().add("waka-divider");
        divider.setMinHeight(1);
        divider.setPrefHeight(1);
        divider.setMaxHeight(1);
        divider.setMaxWidth(Double.MAX_VALUE);

        outputArea.getStyleClass().addAll("waka-mono", "waka-terminal-output");
        outputArea.setEditable(false);
        outputArea.setWrapText(true);
        outputArea.setMinHeight(0);
        outputArea.setPrefRowCount(DEFAULT_OUTPUT_ROWS);
        outputArea.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        outputArea.setAccessibleText(Strings.get("terminal.output.accessible"));
        VBox.setVgrow(outputArea, Priority.ALWAYS);

        root.getStyleClass().add("waka-terminal");
        root.setMinHeight(0);
        root.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        root.getChildren().setAll(controlBar, divider, outputArea);

        showRunningState(false);
    }

    /** Root container placed inside {@link waka.app.shell.BottomPanel}. */
    public Region region() {
        return root;
    }

    public TextField inputField() {
        return inputField;
    }

    public TextArea outputArea() {
        return outputArea;
    }

    public Button runButton() {
        return runButton;
    }

    public Button stopButton() {
        return stopButton;
    }

    public Button clearButton() {
        return clearButton;
    }

    /**
     * Executes {@code command}, cancelling any previously running command first and streaming stdout
     * and stderr into {@link #outputArea()}.
     */
    public void executeCommand(String command) {
        if (command == null || command.isBlank()) {
            return;
        }
        String trimmed = command.trim();

        synchronized (stateLock) {
            if (disposed) {
                return;
            }
        }
        stopActiveCommand();

        enqueueOutputLine(Strings.get("terminal.prompt") + " " + trimmed);
        runOnFx(() -> showRunningState(true));

        TerminalHandle handle = runner.run(
                trimmed,
                currentWorkingDirectory(),
                this::enqueueOutputLine,
                this::enqueueOutputLine);

        synchronized (stateLock) {
            if (disposed) {
                handle.cancel();
                return;
            }
            activeHandle = handle;
            stopRequested = false;
        }

        handle.exitCode().whenComplete((code, error) ->
                runOnFx(() -> handleCommandFinished(handle, code, error)));
    }

    /** Cancels the currently active command process tree, if any. */
    public void stopActiveCommand() {
        TerminalHandle handleToStop;
        synchronized (stateLock) {
            handleToStop = activeHandle;
            if (handleToStop == null) {
                return;
            }
            stopRequested = true;
        }
        handleToStop.cancel();
    }

    /** Terminates any running process and closes the underlying {@link TerminalRunner}. */
    public void shutdown() {
        synchronized (stateLock) {
            if (disposed) {
                return;
            }
            disposed = true;
        }
        stopActiveCommand();
        runner.close();
    }

    private void handleCommandFinished(TerminalHandle handle, Integer code, Throwable error) {
        drainPendingLinesOnFx();

        boolean wasStopped;
        synchronized (stateLock) {
            if (activeHandle != handle) {
                return;
            }
            wasStopped = stopRequested;
            activeHandle = null;
            stopRequested = false;
        }

        if (wasStopped) {
            appendLineOnFx(Strings.get("terminal.processCancelled"));
        } else if (error != null) {
            appendLineOnFx(Strings.format("terminal.processFailed", cleanMessage(error)));
        } else {
            appendLineOnFx(Strings.format("terminal.processExited", code != null ? code : -1));
        }
        showRunningState(false);
    }

    private void enqueueOutputLine(String line) {
        if (line == null) {
            return;
        }
        pendingLines.add(line);
        if (flushScheduled.compareAndSet(false, true)) {
            Platform.runLater(this::flushPendingLines);
        }
    }

    private void flushPendingLines() {
        flushScheduled.set(false);
        drainPendingLinesOnFx();
        if (!pendingLines.isEmpty() && flushScheduled.compareAndSet(false, true)) {
            Platform.runLater(this::flushPendingLines);
        }
    }

    private void drainPendingLinesOnFx() {
        if (pendingLines.isEmpty()) {
            return;
        }
        StringBuilder batch = new StringBuilder();
        String line;
        while ((line = pendingLines.poll()) != null) {
            batch.append(line).append('\n');
        }
        if (batch.isEmpty()) {
            return;
        }
        appendTextOnFx(batch.toString());
    }

    private void appendLineOnFx(String line) {
        appendTextOnFx(line + '\n');
    }

    private void appendTextOnFx(String text) {
        outputArea.appendText(text);
        int excess = outputArea.getLength() - MAX_OUTPUT_CHARS;
        if (excess > 0) {
            outputArea.deleteText(0, excess);
        }
        outputArea.positionCaret(outputArea.getLength());
    }

    private void showRunningState(boolean running) {
        markPrimary(runButton, !running);
        markPrimary(stopButton, running);
        runButton.setDisable(running);
        stopButton.setDisable(!running);
    }

    private static void markPrimary(Button button, boolean primary) {
        button.getStyleClass().removeAll("waka-toolbar-button-primary", "waka-toolbar-button-idle");
        button.getStyleClass().add(
                primary ? "waka-toolbar-button-primary" : "waka-toolbar-button-idle");
    }

    private static void fixToControlHeight(Region control) {
        control.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
    }

    private static Path currentWorkingDirectory() {
        return Path.of("").toAbsolutePath().normalize();
    }

    private static void runOnFx(Runnable action) {
        Objects.requireNonNull(action, "action");
        if (Platform.isFxApplicationThread()) {
            action.run();
        } else {
            Platform.runLater(action);
        }
    }

    private static String cleanMessage(Throwable error) {
        String msg = error.getMessage();
        return msg == null || msg.isBlank() ? error.getClass().getSimpleName() : msg.trim();
    }
}
