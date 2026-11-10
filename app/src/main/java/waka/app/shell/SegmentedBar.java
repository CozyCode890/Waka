package waka.app.shell;

import java.util.EnumMap;
import java.util.Map;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import waka.app.Geometry;

/**
 * S01-T16: the segmented bar inside the dataset's document area.
 *
 * <p>Explorer's six tasks - Preprocess, Classify, Cluster, Associate, Select attributes,
 * Visualize - in full, never shortened, never translated in v1 (D-024), never replaced by icons.
 * The bar scrolls horizontally when narrow (G-007) so labels are never truncated or folded.
 *
 * <p>Numbers:
 * <ul>
 *   <li>{@link Geometry#SEGMENTED_BAR_HEIGHT} (32px) is DESIGN.md §Geometry, LOCKED 2026-10-07.</li>
 *   <li>The 4px control radius is §Geometry {@code --r-ctl}, graded as G-017.</li>
 *   <li>Padding inside each segment (13px horizontal) and around the bar in {@code dochead} (12px
 *       top/bottom, 16px horizontal) follow DESIGN.md §Geometry {@code --sp} (multiples of 4)
 *       and the W1 shell mockup.</li>
 * </ul>
 */
public final class SegmentedBar {

    private final HBox bar = new HBox();
    private final ScrollPane scrollPane = new ScrollPane(bar);
    private final HBox container = new HBox(scrollPane);
    private final Map<ExplorerTask, Label> items = new EnumMap<>(ExplorerTask.class);

    private final ObjectProperty<ExplorerTask> activeTask =
            new SimpleObjectProperty<>(this, "activeTask", ExplorerTask.PREPROCESS);

    public SegmentedBar() {
        bar.getStyleClass().add("waka-segmented-bar");
        bar.setMinHeight(Geometry.SEGMENTED_BAR_HEIGHT);
        bar.setPrefHeight(Geometry.SEGMENTED_BAR_HEIGHT);
        bar.setMaxHeight(Geometry.SEGMENTED_BAR_HEIGHT);
        bar.setAlignment(Pos.CENTER_LEFT);

        for (ExplorerTask task : ExplorerTask.values()) {
            Label label = new Label(task.label());
            label.getStyleClass().add("waka-segment");
            label.setMinHeight(Geometry.SEGMENTED_BAR_HEIGHT - 6);
            label.setPrefHeight(Geometry.SEGMENTED_BAR_HEIGHT - 6);
            label.setMaxHeight(Geometry.SEGMENTED_BAR_HEIGHT - 6);
            label.setAlignment(Pos.CENTER);
            label.setOnMouseClicked(event -> activeTask.set(task));

            items.put(task, label);
            bar.getChildren().add(label);
        }

        scrollPane.getStyleClass().add("waka-segmented-bar-scroll");
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setFitToHeight(true);
        scrollPane.setPannable(true);
        scrollPane.setMinHeight(Geometry.SEGMENTED_BAR_HEIGHT);
        scrollPane.setPrefHeight(Geometry.SEGMENTED_BAR_HEIGHT);
        scrollPane.setMaxHeight(Geometry.SEGMENTED_BAR_HEIGHT);

        container.getStyleClass().add("waka-dochead");
        container.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(scrollPane, Priority.ALWAYS);

        activeTask.addListener((property, wasActive, isActive) -> updateActiveSegment());
        updateActiveSegment();
    }

    /** The container to place into the document area. */
    public Region region() {
        return container;
    }

    /** The 32px bar itself, holding the segments. */
    public HBox bar() {
        return bar;
    }

    /** The horizontal scroll container that allows narrow windows to scroll without shortening labels. */
    public ScrollPane scrollPane() {
        return scrollPane;
    }

    /** Which task is currently active. */
    public ObjectProperty<ExplorerTask> activeTaskProperty() {
        return activeTask;
    }

    public ExplorerTask activeTask() {
        return activeTask.get();
    }

    /** The label for one task. */
    public Label segment(ExplorerTask task) {
        return items.get(task);
    }

    private void updateActiveSegment() {
        ExplorerTask current = activeTask.get();
        for (Map.Entry<ExplorerTask, Label> entry : items.entrySet()) {
            Label label = entry.getValue();
            if (entry.getKey() == current) {
                if (!label.getStyleClass().contains("waka-segment-active")) {
                    label.getStyleClass().add("waka-segment-active");
                }
            } else {
                label.getStyleClass().remove("waka-segment-active");
            }
        }
    }
}
