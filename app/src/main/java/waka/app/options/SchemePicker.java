package waka.app.options;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import waka.core.i18n.Strings;
import waka.core.options.OptionCatalog;
import waka.core.options.SchemeDescriptor;

/**
 * Non-modal in-scene scheme selector backed by {@link OptionCatalog#builtinSchemes()}.
 *
 * <p>Renders as a lightweight overlay node inside {@link waka.app.shell.ShellFrame}'s overlay root
 * anchored beneath the toolbar's scheme button, so it never spawns a separate {@code Window} or
 * {@code Popup} that JavaFX could reposition onto a visible screen during off-screen tests.
 */
public final class SchemePicker {

    private static final double CHECK_SLOT_SIZE = 16;
    private static final double MENU_MIN_WIDTH = 220;
    private static final double MENU_MAX_HEIGHT = 360;
    private static final double EDGE_MARGIN = 8;
    private static final double ANCHOR_GAP = 2;

    private final Pane scrim = new Pane();
    private final VBox menuCard = new VBox();
    private final VBox itemsBox = new VBox();
    private final ScrollPane scrollPane = new ScrollPane(itemsBox);
    private final BooleanProperty showing = new SimpleBooleanProperty(this, "showing", false);
    private final Map<String, Button> itemsByClassName = new LinkedHashMap<>();
    private final Map<String, FontIcon> checksByClassName = new LinkedHashMap<>();

    private List<SchemeDescriptor> schemes = List.of();
    private Consumer<SchemeDescriptor> onSchemeSelected = ignored -> {
    };

    public SchemePicker() {
        this(OptionCatalog.builtinSchemes());
    }

    public SchemePicker(List<SchemeDescriptor> schemes) {
        Objects.requireNonNull(schemes, "schemes");

        scrim.getStyleClass().add("waka-scheme-picker-scrim");
        scrim.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        scrim.setVisible(false);
        scrim.setManaged(false);
        scrim.setOnMouseClicked(event -> {
            if (event.getTarget() == scrim) {
                hide();
                event.consume();
            }
        });

        itemsBox.getStyleClass().add("waka-scheme-menu-list");
        itemsBox.setMaxWidth(Double.MAX_VALUE);

        scrollPane.getStyleClass().add("waka-scheme-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setMaxHeight(MENU_MAX_HEIGHT);

        menuCard.getStyleClass().add("waka-scheme-menu");
        menuCard.setMinWidth(MENU_MIN_WIDTH);
        menuCard.setFocusTraversable(true);
        menuCard.setOnMouseClicked(MouseEvent::consume);
        menuCard.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (handleKeyPressed(event)) {
                event.consume();
            }
        });
        menuCard.getChildren().setAll(scrollPane);

        scrim.getChildren().setAll(menuCard);
        setSchemes(schemes);
    }

    /** Replaces the list of schemes shown by this picker and rebuilds its menu items. */
    public void setSchemes(List<SchemeDescriptor> schemes) {
        Objects.requireNonNull(schemes, "schemes");
        hide();
        this.schemes = List.copyOf(schemes);
        itemsByClassName.clear();
        checksByClassName.clear();
        itemsBox.getChildren().clear();

        for (SchemeDescriptor scheme : this.schemes) {
            FontIcon check = new FontIcon(Feather.CHECK);
            check.getStyleClass().add("waka-scheme-item-check");
            check.setVisible(false);

            StackPane checkSlot = new StackPane(check);
            checkSlot.setMinSize(CHECK_SLOT_SIZE, CHECK_SLOT_SIZE);
            checkSlot.setPrefSize(CHECK_SLOT_SIZE, CHECK_SLOT_SIZE);
            checkSlot.setMaxSize(CHECK_SLOT_SIZE, CHECK_SLOT_SIZE);

            Button item = new Button();
            item.setText(Strings.format("toolbar.schemeItem", scheme.displayName(), scheme.category()));
            item.setGraphic(checkSlot);
            item.setGraphicTextGap(8);
            item.setAlignment(Pos.CENTER_LEFT);
            item.setMaxWidth(Double.MAX_VALUE);
            item.getStyleClass().addAll("waka-body-small", "waka-scheme-item");
            item.setOnAction(event -> selectScheme(scheme));

            itemsByClassName.put(scheme.className(), item);
            checksByClassName.put(scheme.className(), check);
            itemsBox.getChildren().add(item);
        }
    }

    /** Full-window overlay scrim holding the floating scheme menu card. */
    public Region region() {
        return scrim;
    }

    /** The floating menu card listing the built-in schemes. */
    public Region menuRegion() {
        return menuCard;
    }

    /** Immutable list of schemes presented in this picker. */
    public List<SchemeDescriptor> schemes() {
        return schemes;
    }

    /** Whether the scheme picker overlay is currently visible. */
    public boolean isShowing() {
        return showing.get();
    }

    public BooleanProperty showingProperty() {
        return showing;
    }

    /** Returns the item button corresponding to {@code className}, or {@code null} if absent. */
    public Button itemFor(String className) {
        Objects.requireNonNull(className, "className");
        return itemsByClassName.get(className);
    }

    /** Registers the callback invoked whenever a scheme item is chosen. */
    public void setOnSchemeSelected(Consumer<SchemeDescriptor> onSchemeSelected) {
        this.onSchemeSelected = Objects.requireNonNull(onSchemeSelected, "onSchemeSelected");
    }

    /** Toggles or opens the picker anchored beneath {@code anchor}. */
    public void showBelow(Node anchor, SchemeDescriptor currentScheme) {
        Objects.requireNonNull(anchor, "anchor");
        if (isShowing()) {
            hide();
            return;
        }
        updateActiveCheckmark(currentScheme);
        showing.set(true);
        scrim.setVisible(true);
        scrim.setManaged(true);
        positionMenu(anchor);
        menuCard.requestFocus();
    }

    /** Hides the scheme picker overlay if it is currently open. */
    public void hide() {
        if (!isShowing()) {
            return;
        }
        showing.set(false);
        scrim.setVisible(false);
        scrim.setManaged(false);
    }

    /** Handles Escape key dismissal while the picker is open. */
    public boolean handleKeyPressed(KeyEvent event) {
        if (!isShowing() || event == null) {
            return false;
        }
        if (event.getCode() == KeyCode.ESCAPE) {
            hide();
            return true;
        }
        return false;
    }

    /** Selects {@code scheme}, closes the picker, and notifies the selection handler. */
    public void selectScheme(SchemeDescriptor scheme) {
        Objects.requireNonNull(scheme, "scheme");
        hide();
        onSchemeSelected.accept(scheme);
    }

    private void positionMenu(Node anchor) {
        scrim.applyCss();
        menuCard.applyCss();
        double maxCardHeight = MENU_MAX_HEIGHT
                + menuCard.snappedTopInset()
                + menuCard.snappedBottomInset();
        menuCard.setMaxHeight(maxCardHeight);
        menuCard.autosize();

        Bounds anchorInScene = anchor.localToScene(anchor.getBoundsInLocal());
        Bounds anchorInScrim = anchorInScene != null ? scrim.sceneToLocal(anchorInScene) : null;
        double x = anchorInScrim != null ? anchorInScrim.getMinX() : 16;
        double y = anchorInScrim != null ? anchorInScrim.getMaxY() + ANCHOR_GAP : 120;

        double cardWidth = Math.max(menuCard.prefWidth(-1), menuCard.getWidth());
        double cardHeight = Math.min(
                maxCardHeight, Math.max(menuCard.prefHeight(-1), menuCard.getHeight()));
        if (scrim.getWidth() > 0) {
            x = Math.max(EDGE_MARGIN, Math.min(x, scrim.getWidth() - cardWidth - EDGE_MARGIN));
        }
        if (scrim.getHeight() > 0) {
            y = Math.max(EDGE_MARGIN, Math.min(y, scrim.getHeight() - cardHeight - EDGE_MARGIN));
        }
        menuCard.relocate(x, y);
    }

    private void updateActiveCheckmark(SchemeDescriptor currentScheme) {
        String activeClass = currentScheme != null ? currentScheme.className() : null;
        for (Map.Entry<String, Button> entry : itemsByClassName.entrySet()) {
            boolean active = entry.getKey().equals(activeClass);
            Button button = entry.getValue();
            button.getStyleClass().remove("waka-scheme-item-active");
            if (active) {
                button.getStyleClass().add("waka-scheme-item-active");
            }
            FontIcon check = checksByClassName.get(entry.getKey());
            if (check != null) {
                check.setVisible(active);
            }
        }
    }
}
