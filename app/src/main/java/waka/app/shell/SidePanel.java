package waka.app.shell;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;

import waka.app.Geometry;
import waka.core.i18n.Strings;

/**
 * The 260px side panel beside the rail.
 *
 * <p>Displays a 34px header matching the active {@link RailMode} and a mode-specific empty state
 * until mode content is populated in later stages. Can be collapsed either via its header button
 * or by clicking the already-active mode on the {@link Rail}.
 */
public final class SidePanel {

    /** Matches the 34px panel header contract on the 2px/4px shell grid. */
    private static final double HEADER_HEIGHT = 34;
    private static final double COLLAPSE_BUTTON_SIZE = 24;

    private final VBox node = new VBox();
    private final HBox header = new HBox();
    private final Label headerLabel = new Label();
    private final Button collapseButton = new Button();
    private final StackPane bodyContainer = new StackPane();

    private final FontIcon emptyIcon = new FontIcon(Feather.DATABASE);
    private final Label emptyTitle = new Label();
    private final Label emptyBody = new Label();
    private final VBox emptyState;
    private final Map<RailMode, Region> modeContents = new EnumMap<>(RailMode.class);

    private final BooleanProperty open = new SimpleBooleanProperty(this, "open", true);
    private final ObjectProperty<RailMode> mode =
            new SimpleObjectProperty<>(this, "mode", RailMode.DATASETS);

    public SidePanel() {
        node.getStyleClass().add("waka-side-panel");
        node.setAccessibleText(Strings.get("shell.sidePanel"));
        node.setMinWidth(Geometry.SIDE_PANEL_WIDTH);
        node.setPrefWidth(Geometry.SIDE_PANEL_WIDTH);
        node.setMaxWidth(Geometry.SIDE_PANEL_WIDTH);
        node.setMaxHeight(Double.MAX_VALUE);

        headerLabel.getStyleClass().addAll("waka-panel-header", "waka-side-head-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        FontIcon collapseIcon = new FontIcon(Feather.X);
        collapseButton.setGraphic(collapseIcon);
        collapseButton.getStyleClass().add("waka-icon-btn");
        collapseButton.setMinSize(COLLAPSE_BUTTON_SIZE, COLLAPSE_BUTTON_SIZE);
        collapseButton.setPrefSize(COLLAPSE_BUTTON_SIZE, COLLAPSE_BUTTON_SIZE);
        collapseButton.setMaxSize(COLLAPSE_BUTTON_SIZE, COLLAPSE_BUTTON_SIZE);
        collapseButton.setAccessibleText(Strings.get("sidePanel.collapse"));
        collapseButton.setTooltip(new Tooltip(Strings.get("sidePanel.collapse")));
        collapseButton.setOnAction(event -> open.set(false));

        header.getStyleClass().add("waka-side-head");
        header.setAlignment(Pos.CENTER_LEFT);
        header.setMinHeight(HEADER_HEIGHT);
        header.setPrefHeight(HEADER_HEIGHT);
        header.setMaxHeight(HEADER_HEIGHT);
        header.getChildren().setAll(headerLabel, spacer, collapseButton);

        emptyIcon.getStyleClass().add("waka-side-empty-icon");

        emptyTitle.getStyleClass().addAll("waka-body-small", "waka-side-empty-title");
        emptyTitle.setWrapText(true);
        emptyTitle.setTextAlignment(TextAlignment.CENTER);
        emptyTitle.setAlignment(Pos.CENTER);

        emptyBody.getStyleClass().addAll("waka-caption", "waka-side-empty-body");
        emptyBody.setWrapText(true);
        emptyBody.setTextAlignment(TextAlignment.CENTER);
        emptyBody.setAlignment(Pos.CENTER);

        emptyState = new VBox(Geometry.SPACING * 2, emptyIcon, emptyTitle, emptyBody);
        emptyState.getStyleClass().add("waka-side-empty");
        emptyState.setAlignment(Pos.TOP_CENTER);

        bodyContainer.getStyleClass().add("waka-side-body");
        bodyContainer.getChildren().setAll(emptyState);
        VBox.setVgrow(bodyContainer, Priority.ALWAYS);

        node.getChildren().setAll(header, bodyContainer);

        open.addListener((property, wasOpen, isNowOpen) -> refreshVisibility(isNowOpen));
        mode.addListener((property, oldMode, newMode) -> refreshMode());

        refreshVisibility(open.get());
        refreshMode();
    }

    /** The node placed in {@link ShellFrame}. */
    public Region region() {
        return node;
    }

    /** Whether the side panel is currently expanded. */
    public BooleanProperty openProperty() {
        return open;
    }

    public boolean isOpen() {
        return open.get();
    }

    /** Collapse when open, expand when closed. */
    public void toggle() {
        open.set(!open.get());
    }

    /** Which rail mode this panel currently presents. */
    public ObjectProperty<RailMode> modeProperty() {
        return mode;
    }

    /** The 34px header row. */
    public Region header() {
        return header;
    }

    /** The header title label inside the 34px header row. */
    public Label headerLabel() {
        return headerLabel;
    }

    /** The collapse button in the header. */
    public Button collapseButton() {
        return collapseButton;
    }

    /** The container holding the active mode's content or empty state. */
    public Region bodyContainer() {
        return bodyContainer;
    }

    /** Registers or clears a custom content region for {@code mode}. */
    public void setModeContent(RailMode mode, Region content) {
        Objects.requireNonNull(mode, "mode");
        if (content == null) {
            modeContents.remove(mode);
        } else {
            modeContents.put(mode, content);
        }
        refreshMode();
    }

    private void refreshVisibility(boolean isNowOpen) {
        node.setVisible(isNowOpen);
        node.setManaged(isNowOpen);
    }

    private void refreshMode() {
        RailMode current = mode.get() != null ? mode.get() : RailMode.DATASETS;
        String prefix = keyPrefix(current);
        headerLabel.setText(Strings.get(prefix + ".title"));
        emptyIcon.setIconCode(current.icon());
        emptyTitle.setText(Strings.get(prefix + ".emptyTitle"));
        emptyBody.setText(Strings.get(prefix + ".emptyBody"));
        Region custom = modeContents.get(current);
        bodyContainer.getChildren().setAll(custom != null ? custom : emptyState);
    }

    private static String keyPrefix(RailMode mode) {
        return switch (mode) {
            case DATASETS -> "sidePanel.datasets";
            case SEARCH -> "sidePanel.search";
            case RUNS -> "sidePanel.runs";
            case PACKAGES -> "sidePanel.packages";
            case SETTINGS -> "sidePanel.settings";
        };
    }
}
