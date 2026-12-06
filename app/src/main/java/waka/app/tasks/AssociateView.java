package waka.app.tasks;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import waka.app.Geometry;
import waka.app.shell.ExplorerTask;
import waka.app.shell.HostedPanelHost;
import waka.app.workspace.DatasetSession;
import waka.core.data.AttributeSummary;
import waka.core.data.AttributeType;
import waka.core.data.DatasetSummary;
import waka.core.engine.EvalConfig;
import waka.core.engine.ExecutionMode;
import waka.core.engine.RunProgress;
import waka.core.engine.RunRequest;
import waka.core.engine.RunResult;
import waka.core.engine.RunStatus;
import waka.core.engine.TaskKind;
import waka.core.i18n.Strings;
import waka.core.options.SchemeDescriptor;

/**
 * Explorer Associate view displaying association rule mining output and a non-modal shortcut
 * banner to apply {@code Discretize} in Preprocess when an associator rejects numeric attributes.
 */
public final class AssociateView implements TaskView {

    private final Runnable onSwitchToDiscretize;

    private final VBox root = new VBox();
    private final Label relationLabel = new Label();
    private final Label dimsLabel = new Label();
    private final HBox discretizeBanner = new HBox();
    private final Button discretizeShortcutButton =
            new Button(Strings.get("associate.discretizeAction"));
    private final RunOutputPanel outputPanel;

    private DatasetSummary currentSummary;

    public AssociateView(HostedPanelHost hostedPanels, Runnable onSwitchToDiscretize) {
        Objects.requireNonNull(hostedPanels, "hostedPanels");
        this.onSwitchToDiscretize = onSwitchToDiscretize;
        this.outputPanel = new RunOutputPanel(hostedPanels);

        buildLayout();
        clearView();
    }

    @Override
    public ExplorerTask task() {
        return ExplorerTask.ASSOCIATE;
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
        Optional<RunResult> lastResult = session.lastResultFor(ExplorerTask.ASSOCIATE);
        if (lastResult.isPresent()) {
            onRunCompleted(lastResult.get());
        } else {
            outputPanel.clear();
            setBannerVisible(false);
        }
    }

    @Override
    public void onDatasetUpdated(DatasetSummary summary) {
        Objects.requireNonNull(summary, "summary");
        this.currentSummary = summary;
        relationLabel.setText(summary.displayName());
        dimsLabel.setText(Strings.format(
                "preprocess.dims",
                Integer.toString(summary.numInstances()),
                Integer.toString(summary.numAttributes())));
        if (!hasNumericAttribute(summary)) {
            setBannerVisible(false);
        }
    }

    @Override
    public void onRunStarted(String runId) {
        setBannerVisible(false);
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
        boolean showShortcut = result != null
                && result.status() == RunStatus.FAILED
                && isNumericAttributeFailure(result.errorMessage())
                && (currentSummary == null || hasNumericAttribute(currentSummary));
        setBannerVisible(showShortcut);
    }

    @Override
    public Optional<RunRequest> buildRunRequest(
            DatasetSession session, SchemeDescriptor scheme, String optionString) {
        if (session == null || scheme == null || scheme.className().isBlank()) {
            return Optional.empty();
        }
        EvalConfig evalConfig = new EvalConfig("TRAINING_SET", 10, 66.0, 1, null, List.of());
        return Optional.of(new RunRequest(
                null,
                TaskKind.ASSOCIATE,
                session.datasetId(),
                scheme.className(),
                optionString,
                "",
                "",
                session.summary().classIndex(),
                evalConfig,
                ExecutionMode.SUBPROCESS));
    }

    /** Shared output panel showing the latest verbatim associator output. */
    public RunOutputPanel outputPanel() {
        return outputPanel;
    }

    /** Non-modal one-click shortcut button switching to Preprocess with {@code Discretize} selected. */
    public Button discretizeShortcutButton() {
        return discretizeShortcutButton;
    }

    private void buildLayout() {
        relationLabel.getStyleClass().addAll("waka-body-small", "waka-preprocess-relation");
        dimsLabel.getStyleClass().addAll("waka-caption", "waka-preprocess-dims");
        VBox titleMeta = new VBox(2, relationLabel, dimsLabel);

        HBox headerRow = new HBox(Geometry.SPACING * 2, titleMeta);
        headerRow.getStyleClass().add("waka-preprocess-header");
        headerRow.setAlignment(Pos.CENTER_LEFT);

        FontIcon warnIcon = new FontIcon(Feather.ALERT_TRIANGLE);
        warnIcon.getStyleClass().add("waka-toolbar-warning-icon");

        Label hintLabel = new Label(Strings.get("associate.discretizeHint"));
        hintLabel.getStyleClass().addAll("waka-body-small", "waka-associate-banner-text");
        hintLabel.setWrapText(true);
        HBox.setHgrow(hintLabel, Priority.ALWAYS);

        discretizeShortcutButton.getStyleClass().addAll(
                "waka-toolbar-button",
                "waka-toolbar-button-primary",
                "waka-associate-discretize-btn");
        discretizeShortcutButton.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        discretizeShortcutButton.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        discretizeShortcutButton.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        discretizeShortcutButton.setOnAction(event -> {
            if (onSwitchToDiscretize != null) {
                onSwitchToDiscretize.run();
            }
        });

        discretizeBanner.getStyleClass().add("waka-associate-banner");
        discretizeBanner.setAlignment(Pos.CENTER_LEFT);
        discretizeBanner.getChildren().setAll(warnIcon, hintLabel, discretizeShortcutButton);

        Region outputRegion = outputPanel.region();
        VBox.setVgrow(outputRegion, Priority.ALWAYS);

        root.getStyleClass().add("waka-associate");
        root.setSpacing(Geometry.SPACING * 3);
        root.getChildren().setAll(headerRow, discretizeBanner, outputRegion);
    }

    private void setBannerVisible(boolean visible) {
        discretizeBanner.setVisible(visible);
        discretizeBanner.setManaged(visible);
        discretizeShortcutButton.setVisible(visible);
        discretizeShortcutButton.setManaged(visible);
    }

    private void clearView() {
        currentSummary = null;
        relationLabel.setText("");
        dimsLabel.setText("");
        setBannerVisible(false);
        outputPanel.clear();
    }

    private static boolean hasNumericAttribute(DatasetSummary summary) {
        for (AttributeSummary attr : summary.attributes()) {
            if (attr.type() == AttributeType.NUMERIC) {
                return true;
            }
        }
        return false;
    }

    private static boolean isNumericAttributeFailure(String errorMessage) {
        if (errorMessage == null || errorMessage.isBlank()) {
            return false;
        }
        String lower = errorMessage.toLowerCase(Locale.ROOT);
        return lower.contains("numeric")
                || lower.contains("discretize")
                || lower.contains("unsupportedattributetype");
    }
}
