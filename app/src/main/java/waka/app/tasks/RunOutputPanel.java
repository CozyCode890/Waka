package waka.app.tasks;

import java.util.Objects;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import waka.app.Geometry;
import waka.app.shell.HostedPanel;
import waka.app.shell.HostedPanelHost;
import waka.core.engine.RunResult;
import waka.core.engine.RunStatus;
import waka.core.i18n.Strings;

/**
 * Shared monospace output card used by Explorer task views to display verbatim Weka output,
 * copy text to the clipboard, and open the output inside {@link HostedPanelHost}.
 */
public final class RunOutputPanel {

    private static final double ACTION_BUTTON_SIZE = 24;

    private final HostedPanelHost hostedPanels;
    private final VBox root = new VBox();
    private final Label titleLabel = new Label(Strings.get("runOutput.title"));
    private final Label statusLabel = new Label();
    private final Button copyButton = new Button();
    private final Button openInPanelButton = new Button();
    private final TextArea verbatimArea = new TextArea();
    private final Label emptyLabel = new Label(Strings.get("runOutput.empty"));

    private final TextArea hostedPanelArea = new TextArea();
    private final HostedPanel hostedPanel;

    public RunOutputPanel(HostedPanelHost hostedPanels) {
        this.hostedPanels = Objects.requireNonNull(hostedPanels, "hostedPanels");

        titleLabel.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");
        statusLabel.getStyleClass().addAll("waka-caption", "waka-run-output-status");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        configureIconButton(copyButton, Feather.COPY, Strings.get("runOutput.copy"));
        copyButton.setOnAction(event -> copyOutput());

        configureIconButton(
                openInPanelButton, Feather.MAXIMIZE_2, Strings.get("runOutput.openInPanel"));
        openInPanelButton.setOnAction(event -> openInHostedPanel());

        HBox headerRow = new HBox(
                Geometry.SPACING * 2,
                titleLabel,
                statusLabel,
                spacer,
                copyButton,
                openInPanelButton);
        headerRow.getStyleClass().add("waka-run-output-head");
        headerRow.setAlignment(Pos.CENTER_LEFT);

        configureOutputArea(verbatimArea);
        configureOutputArea(hostedPanelArea);

        emptyLabel.getStyleClass().addAll("waka-caption", "waka-preprocess-empty-stats");
        emptyLabel.setWrapText(true);

        StackPane areaStack = new StackPane(verbatimArea, emptyLabel);
        areaStack.getStyleClass().add("waka-run-output-body");
        VBox.setVgrow(areaStack, Priority.ALWAYS);

        VBox hostedContent = new VBox(hostedPanelArea);
        hostedContent.getStyleClass().add("waka-run-output-hosted");
        VBox.setVgrow(hostedPanelArea, Priority.ALWAYS);
        hostedPanel = new HostedPanel(
                "run-output",
                Strings.get("runOutput.panelTitle"),
                hostedContent);

        root.getStyleClass().addAll("waka-preprocess-card", "waka-run-output-panel");
        root.setSpacing(Geometry.SPACING * 2);
        root.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        root.getChildren().setAll(headerRow, areaStack);

        clear();
    }

    /** Root JavaFX node for embedding in a task view. */
    public Region region() {
        return root;
    }

    /** Read-only monospace {@link TextArea} displaying the verbatim Weka output. */
    public TextArea verbatimArea() {
        return verbatimArea;
    }

    /** Displays the terminal {@link RunResult} status and verbatim output. */
    public void showResult(RunResult result) {
        if (result == null) {
            clear();
            return;
        }
        statusLabel.getStyleClass().remove("waka-run-output-status-error");
        if (result.status() == RunStatus.COMPLETED) {
            String status = result.evalSummary().isBlank()
                    ? Strings.get("runOutput.status.completed")
                    : Strings.format("runOutput.status.completedSummary", result.evalSummary());
            statusLabel.setText(status);
            setOutputText(result.verbatimOutput());
        } else if (result.status() == RunStatus.CANCELLED) {
            statusLabel.setText(Strings.get("runOutput.status.cancelled"));
            String body = result.verbatimOutput().isBlank()
                    ? Strings.get("runOutput.cancelledBody")
                    : result.verbatimOutput();
            setOutputText(body);
        } else {
            String err = result.errorMessage().isBlank()
                    ? Strings.get("statusBar.failed")
                    : result.errorMessage();
            showError(err);
        }
    }

    /** Updates the status badge while an execution is in progress. */
    public void showRunning(String statusText) {
        statusLabel.getStyleClass().remove("waka-run-output-status-error");
        statusLabel.setText(statusText != null && !statusText.isBlank()
                ? statusText
                : Strings.get("runOutput.status.running"));
        refreshEmptyState();
    }

    /** Displays an error message in both the status badge and output area. */
    public void showError(String message) {
        String text = message == null ? "" : message;
        if (!statusLabel.getStyleClass().contains("waka-run-output-status-error")) {
            statusLabel.getStyleClass().add("waka-run-output-status-error");
        }
        statusLabel.setText(Strings.format("runOutput.status.error", text));
        setOutputText(text);
    }

    /** Resets the output text and status badge to the idle empty state. */
    public void clear() {
        statusLabel.getStyleClass().remove("waka-run-output-status-error");
        statusLabel.setText(Strings.get("runOutput.status.idle"));
        setOutputText("");
    }

    /** Button that opens the current output in {@link HostedPanelHost}. */
    public Button openInPanelButton() {
        return openInPanelButton;
    }

    /** Button that copies the verbatim output text to the system clipboard. */
    public Button copyButton() {
        return copyButton;
    }

    private void copyOutput() {
        String text = verbatimArea.getText();
        if (text == null || text.isEmpty()) {
            return;
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }

    private void openInHostedPanel() {
        if (hostedPanels.modeOf(hostedPanel) != HostedPanelHost.Mode.DOCKED) {
            hostedPanels.openDocked(hostedPanel);
        }
    }

    private void setOutputText(String text) {
        String safe = text == null ? "" : text;
        verbatimArea.setText(safe);
        hostedPanelArea.setText(safe);
        copyButton.setDisable(safe.isEmpty());
        refreshEmptyState();
    }

    private void refreshEmptyState() {
        boolean empty = verbatimArea.getText().isEmpty();
        emptyLabel.setVisible(empty);
        emptyLabel.setManaged(empty);
    }

    private static void configureOutputArea(TextArea area) {
        area.setEditable(false);
        area.setWrapText(false);
        area.getStyleClass().addAll("waka-mono", "waka-run-output-area");
        area.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
    }

    private static void configureIconButton(Button button, Feather iconCode, String tooltip) {
        FontIcon icon = new FontIcon(iconCode);
        button.setGraphic(icon);
        button.getStyleClass().add("waka-icon-btn");
        button.setMinSize(ACTION_BUTTON_SIZE, ACTION_BUTTON_SIZE);
        button.setPrefSize(ACTION_BUTTON_SIZE, ACTION_BUTTON_SIZE);
        button.setMaxSize(ACTION_BUTTON_SIZE, ACTION_BUTTON_SIZE);
        button.setAccessibleText(tooltip);
        button.setTooltip(new Tooltip(tooltip));
    }
}
