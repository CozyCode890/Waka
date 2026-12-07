package waka.app.shell;

import java.util.Objects;
import java.util.function.Supplier;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import waka.app.Geometry;
import waka.core.i18n.Strings;

/**
 * The 22px status bar along the bottom edge of the window.
 *
 * <p>Displays application status on the left, and the active dataset summary, a live JVM heap
 * meter, and the static Weka version label on the right. Never imports {@code weka.*}.
 */
public final class StatusBar {

    /** JVM heap reading in bytes. */
    public record HeapReading(long usedBytes, long maxBytes) {
    }

    private static final double BYTES_PER_MEGABYTE = 1024.0 * 1024.0;
    private static final double HEAP_TRACK_WIDTH = 56;
    private static final double HEAP_TRACK_HEIGHT = 6;
    private static final double HEAP_FILL_HEIGHT = 4;
    private static final double SEPARATOR_WIDTH = 1;
    private static final double SEPARATOR_HEIGHT = 12;
    private static final Duration HEAP_POLL_INTERVAL = Duration.seconds(2);

    private final HBox bar = new HBox();
    private final Label activityLabel = new Label();
    private final Label datasetLabel = new Label();
    private final StackPane heapTrack = new StackPane();
    private final Region heapFill = new Region();
    private final Label heapLabel = new Label();
    private final Label versionLabel = new Label();
    private final Region updateNoticeSeparator = verticalSeparator();
    private final Label updateNoticeLabel = new Label();

    private final StringProperty activityText =
            new SimpleStringProperty(this, "activityText", Strings.get("statusBar.ready"));
    private final StringProperty datasetText =
            new SimpleStringProperty(this, "datasetText", Strings.get("statusBar.noDataset"));

    private Supplier<HeapReading> heapSupplier = StatusBar::readRuntimeHeap;
    private HeapReading lastHeapReading;
    private Runnable onVersionClicked;
    private Runnable onUpdateNoticeClicked;
    private final Timeline heapTimeline;

    public StatusBar() {
        bar.getStyleClass().add("waka-status-bar");
        bar.setAccessibleText(Strings.get("shell.statusBar"));
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setMinHeight(Geometry.STATUS_BAR_HEIGHT);
        bar.setPrefHeight(Geometry.STATUS_BAR_HEIGHT);
        bar.setMaxHeight(Geometry.STATUS_BAR_HEIGHT);
        bar.setMaxWidth(Double.MAX_VALUE);

        activityLabel.getStyleClass().addAll("waka-caption", "waka-status-activity");
        activityLabel.textProperty().bind(activityText);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        datasetLabel.getStyleClass().addAll("waka-caption", "waka-status-dataset");
        datasetLabel.textProperty().bind(datasetText);

        heapFill.getStyleClass().add("waka-heap-fill");
        heapFill.setMinHeight(HEAP_FILL_HEIGHT);
        heapFill.setPrefHeight(HEAP_FILL_HEIGHT);
        heapFill.setMaxHeight(HEAP_FILL_HEIGHT);
        StackPane.setAlignment(heapFill, Pos.CENTER_LEFT);

        heapTrack.getStyleClass().add("waka-heap-track");
        heapTrack.setMinSize(HEAP_TRACK_WIDTH, HEAP_TRACK_HEIGHT);
        heapTrack.setPrefSize(HEAP_TRACK_WIDTH, HEAP_TRACK_HEIGHT);
        heapTrack.setMaxSize(HEAP_TRACK_WIDTH, HEAP_TRACK_HEIGHT);
        heapTrack.getChildren().add(heapFill);

        heapLabel.getStyleClass().addAll("waka-caption", "waka-status-heap");

        HBox heapMeter = new HBox(Geometry.SPACING * 2, heapTrack, heapLabel);
        heapMeter.setAlignment(Pos.CENTER_LEFT);

        versionLabel.getStyleClass().addAll("waka-caption", "waka-status-version");
        versionLabel.setText(Strings.get("statusBar.wekaVersion"));
        versionLabel.setTooltip(new Tooltip(Strings.get("statusBar.wekaVersion.tooltip")));
        versionLabel.setOnMouseClicked(event -> {
            if (onVersionClicked != null && event.getButton() != MouseButton.SECONDARY) {
                onVersionClicked.run();
            }
        });

        updateNoticeLabel.getStyleClass().addAll(
                "waka-caption", "waka-status-update", "waka-status-link");
        updateNoticeLabel.setVisible(false);
        updateNoticeLabel.setManaged(false);
        updateNoticeLabel.setOnMouseClicked(event -> {
            if (onUpdateNoticeClicked != null && event.getButton() != MouseButton.SECONDARY) {
                onUpdateNoticeClicked.run();
            }
        });

        updateNoticeSeparator.setVisible(false);
        updateNoticeSeparator.setManaged(false);

        bar.getChildren().setAll(
                activityLabel,
                spacer,
                datasetLabel,
                verticalSeparator(),
                heapMeter,
                verticalSeparator(),
                versionLabel,
                updateNoticeSeparator,
                updateNoticeLabel);

        refreshHeap();

        heapTimeline = new Timeline(new KeyFrame(HEAP_POLL_INTERVAL, event -> refreshHeap()));
        heapTimeline.setCycleCount(Animation.INDEFINITE);
        heapTimeline.play();
    }

    /** The node placed at the bottom of {@link ShellFrame}. */
    public Region region() {
        return bar;
    }

    /** Status message shown on the left side of the bar. */
    public StringProperty activityTextProperty() {
        return activityText;
    }

    /** Active dataset summary shown on the right side of the bar. */
    public StringProperty datasetTextProperty() {
        return datasetText;
    }

    public Label activityLabel() {
        return activityLabel;
    }

    public Label datasetLabel() {
        return datasetLabel;
    }

    public Label heapLabel() {
        return heapLabel;
    }

    public Label versionLabel() {
        return versionLabel;
    }

    public Label updateNoticeLabel() {
        return updateNoticeLabel;
    }

    /** Displays a clickable update notice {@link Label} in the status bar. */
    public void showUpdateNotice(String labelText, Runnable onClick) {
        if (labelText == null || labelText.isBlank()) {
            clearUpdateNotice();
            return;
        }
        this.onUpdateNoticeClicked = onClick;
        updateNoticeLabel.setText(labelText.trim());
        updateNoticeLabel.setTooltip(new Tooltip(Strings.get("statusBar.updateAvailable.tooltip")));
        updateNoticeLabel.setVisible(true);
        updateNoticeLabel.setManaged(true);
        updateNoticeSeparator.setVisible(true);
        updateNoticeSeparator.setManaged(true);
    }

    /** Hides and unmanages the status bar update notice {@link Label}. */
    public void clearUpdateNotice() {
        this.onUpdateNoticeClicked = null;
        updateNoticeLabel.setText("");
        updateNoticeLabel.setTooltip(null);
        updateNoticeLabel.setVisible(false);
        updateNoticeLabel.setManaged(false);
        updateNoticeSeparator.setVisible(false);
        updateNoticeSeparator.setManaged(false);
    }

    /** Registers the action invoked when the user clicks the Weka version label. */
    public void setOnVersionClicked(Runnable action) {
        this.onVersionClicked = action;
        if (action != null) {
            if (!versionLabel.getStyleClass().contains("waka-status-link")) {
                versionLabel.getStyleClass().add("waka-status-link");
            }
        } else {
            versionLabel.getStyleClass().remove("waka-status-link");
        }
    }

    public Region heapTrack() {
        return heapTrack;
    }

    public Region heapFill() {
        return heapFill;
    }

    /** Most recently sampled heap reading. */
    public HeapReading lastHeapReading() {
        return lastHeapReading;
    }

    /** Whether the periodic heap polling timeline is currently running. */
    public boolean isHeapPollingActive() {
        return heapTimeline.getStatus() == Animation.Status.RUNNING;
    }

    /** Samples the current heap supplier and updates the meter bar and label. */
    public void refreshHeap() {
        HeapReading reading = heapSupplier.get();
        if (reading == null) {
            return;
        }
        lastHeapReading = reading;

        long safeMax = Math.max(1L, reading.maxBytes());
        long safeUsed = Math.max(0L, Math.min(reading.usedBytes(), safeMax));
        double ratio = (double) safeUsed / safeMax;

        // Subtract the 1px border on each side of the track so the fill stays inside the frame.
        double innerTrackWidth = Math.max(0, HEAP_TRACK_WIDTH - 2);
        double fillWidth = innerTrackWidth * ratio;
        heapFill.setMinWidth(fillWidth);
        heapFill.setPrefWidth(fillWidth);
        heapFill.setMaxWidth(fillWidth);

        long usedMb = Math.round(Math.max(0L, reading.usedBytes()) / BYTES_PER_MEGABYTE);
        long maxMb = Math.round(safeMax / BYTES_PER_MEGABYTE);
        heapLabel.setText(Strings.format("statusBar.heap", usedMb, maxMb));
    }

    /** Stops the periodic heap polling timeline so closing the window leaves no active timer. */
    public void stopHeapPolling() {
        heapTimeline.stop();
    }

    /** Replaces the heap supplier (intended for deterministic testing) and refreshes immediately. */
    public void setHeapSupplier(Supplier<HeapReading> supplier) {
        this.heapSupplier = Objects.requireNonNull(supplier, "supplier");
        refreshHeap();
    }

    private static HeapReading readRuntimeHeap() {
        Runtime runtime = Runtime.getRuntime();
        long used = Math.max(0L, runtime.totalMemory() - runtime.freeMemory());
        long max = runtime.maxMemory();
        if (max == Long.MAX_VALUE || max <= 0L) {
            max = runtime.totalMemory();
        }
        return new HeapReading(used, Math.max(1L, max));
    }

    private static Region verticalSeparator() {
        Region separator = new Region();
        separator.getStyleClass().add("waka-status-sep");
        separator.setMinSize(SEPARATOR_WIDTH, SEPARATOR_HEIGHT);
        separator.setPrefSize(SEPARATOR_WIDTH, SEPARATOR_HEIGHT);
        separator.setMaxSize(SEPARATOR_WIDTH, SEPARATOR_HEIGHT);
        return separator;
    }
}
