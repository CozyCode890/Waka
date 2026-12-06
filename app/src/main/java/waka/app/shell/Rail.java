package waka.app.shell;

import java.util.EnumMap;
import java.util.Map;

import org.kordamp.ikonli.javafx.FontIcon;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Pos;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import waka.app.Geometry;
import waka.core.i18n.Strings;

/**
 * The rail: 48px of application modes down one edge of the window.
 *
 * <p>Four modes at the top and Settings pinned to the bottom, each a 20px Feather icon with no
 * label - every visible string waits for the language pack, so a tooltip is as
 * forbidden here as a caption. The active mode is marked by a 2px accent bar on the rail's INNER
 * edge, the edge facing the side panel, which means the bar changes sides with the rail:
 * on the right-hand rail it is the item's left edge, and on a left-hand rail, its right.
 *
 * <p>The 48px rail width, 20px icon, 48px square item height, and 2px-by-16px indicator keep every
 * gap on the 4px spacing step and match the Fluent baseline.
 */
public final class Rail {

    /** Square item height matching the 48px rail width. */
    private static final double ITEM_HEIGHT = 48;

    /** Fluent baseline length (3x16 reference indicator, using 2px thickness). */
    private static final double INDICATOR_LENGTH = 16;

    private final VBox node = new VBox();
    private final Map<RailMode, Region> indicators = new EnumMap<>(RailMode.class);
    private final Map<RailMode, StackPane> items = new EnumMap<>(RailMode.class);

    private final ObjectProperty<RailMode> activeMode =
            new SimpleObjectProperty<>(this, "activeMode", RailMode.DATASETS);

    /**
     * @param railSide which edge the rail is on, so the indicator can sit on the inner one. Read
     *                 rather than owned: {@link ShellFrame} owns the side, because the side panel
     *                 and the document area have to move with it.
     */
    Rail(ObservableValue<RailSide> railSide) {
        node.getStyleClass().add("waka-rail");
        node.setAccessibleText(Strings.get("shell.rail"));
        node.setMinWidth(Geometry.RAIL_WIDTH);
        node.setPrefWidth(Geometry.RAIL_WIDTH);
        node.setMaxWidth(Geometry.RAIL_WIDTH);
        node.setMaxHeight(Double.MAX_VALUE);
        node.setAlignment(Pos.TOP_CENTER);

        // The spacer is what pins Settings to the bottom: it eats every pixel the items do not,
        // so the bottom group is pushed down however tall the window is.
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        for (RailMode mode : RailMode.values()) {
            if (mode.isPinnedToBottom()) {
                node.getChildren().add(spacer);
            }
            node.getChildren().add(createItem(mode));
        }

        activeMode.addListener((property, wasActive, isActive) -> showActiveMode());
        railSide.addListener((property, wasOn, isOn) -> placeIndicators(isOn));

        placeIndicators(railSide.getValue());
        showActiveMode();
    }

    /** The node to put in the shell. */
    public Region region() {
        return node;
    }

    /** Which mode is selected. */
    public ObjectProperty<RailMode> activeModeProperty() {
        return activeMode;
    }

    public RailMode activeMode() {
        return activeMode.get();
    }

    /** The clickable square for one mode, so a test can measure and press it. */
    public Region item(RailMode mode) {
        return items.get(mode);
    }

    /** The 2px accent bar for one mode. Visible only while that mode is the active one. */
    public Region indicator(RailMode mode) {
        return indicators.get(mode);
    }

    private StackPane createItem(RailMode mode) {
        FontIcon icon = new FontIcon(mode.icon());
        icon.getStyleClass().add("waka-rail-icon");
        // The 20px is NOT set here. setIconSize() loses to any stylesheet rule, and AtlantaFX
        // ships one - `-fx-icon-size: 18` on Ikonli's own style class - so calling it here looks
        // right and silently does nothing. The size is in waka.css beside the icon's colour,
        // which is also where font sizes live: unlike layout widths, these are real
        // CSS properties and can be written as such.

        Region indicator = new Region();
        indicator.getStyleClass().add("waka-rail-indicator");
        indicator.setMinSize(Geometry.ACCENT_BAR_THICKNESS, INDICATOR_LENGTH);
        indicator.setMaxSize(Geometry.ACCENT_BAR_THICKNESS, INDICATOR_LENGTH);

        // A StackPane overlays its children rather than flowing them, so the indicator appearing
        // and disappearing cannot shift the icon off centre.
        StackPane item = new StackPane(icon, indicator);
        item.getStyleClass().add("waka-rail-item");
        item.setAccessibleText(mode.label());
        Tooltip.install(item, new Tooltip(mode.label()));
        item.setMinSize(Geometry.RAIL_WIDTH, ITEM_HEIGHT);
        item.setMaxSize(Geometry.RAIL_WIDTH, ITEM_HEIGHT);
        item.setOnMouseClicked(click -> activeMode.set(mode));

        indicators.put(mode, indicator);
        items.put(mode, item);
        return item;
    }

    /**
     * Move every indicator to the edge facing the side panel.
     *
     * <p>The bar sits on the rail's inner edge, not on its left, so a rail that
     * has moved to the other side of the window and kept its bar on the left would be pointing the
     * selection away from the thing it selects.
     */
    private void placeIndicators(RailSide side) {
        Pos innerEdge = side == RailSide.RIGHT ? Pos.CENTER_LEFT : Pos.CENTER_RIGHT;
        indicators.values().forEach(indicator -> StackPane.setAlignment(indicator, innerEdge));
        node.requestLayout();
    }

    private void showActiveMode() {
        items.forEach((mode, item) -> {
            boolean active = mode == activeMode.get();
            item.getStyleClass().removeAll("waka-rail-item-active");
            if (active) {
                item.getStyleClass().add("waka-rail-item-active");
            }
            indicators.get(mode).setVisible(active);
        });
    }
}
