package waka.app.options;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;

import waka.core.i18n.Strings;
import waka.core.options.OptionCatalog;
import waka.core.options.SchemeDescriptor;

/**
 * Non-modal scheme selector backed by {@link OptionCatalog#builtinSchemes()}.
 *
 * <p>Displays the built-in classifiers and filters in a lightweight {@link ContextMenu} anchored to
 * the toolbar's scheme button. Disables JavaFX popup auto-fixing so off-screen automated runs
 * remain parked outside every visible screen.
 */
public final class SchemePicker {

    private final List<SchemeDescriptor> schemes;
    private final ContextMenu menu = new ContextMenu();
    private final Map<String, MenuItem> itemsByClassName = new LinkedHashMap<>();

    private Consumer<SchemeDescriptor> onSchemeSelected = ignored -> {
    };

    public SchemePicker() {
        this(OptionCatalog.builtinSchemes());
    }

    public SchemePicker(List<SchemeDescriptor> schemes) {
        this.schemes = List.copyOf(Objects.requireNonNull(schemes, "schemes"));
        // Keep the popup anchored to off-screen test stages rather than clamping onto a monitor.
        menu.setAutoFix(false);
        menu.getStyleClass().add("waka-scheme-menu");

        for (SchemeDescriptor scheme : this.schemes) {
            MenuItem item = new MenuItem();
            item.setText(Strings.format("toolbar.schemeItem", scheme.displayName(), scheme.category()));
            item.setOnAction(event -> selectScheme(scheme));
            itemsByClassName.put(scheme.className(), item);
            menu.getItems().add(item);
        }
    }

    /** Immutable list of schemes presented in this picker. */
    public List<SchemeDescriptor> schemes() {
        return schemes;
    }

    /** The popup menu displaying the schemes. */
    public ContextMenu menu() {
        return menu;
    }

    /** Returns the menu item corresponding to {@code className}, or {@code null} if absent. */
    public MenuItem itemFor(String className) {
        Objects.requireNonNull(className, "className");
        return itemsByClassName.get(className);
    }

    /** Registers the callback invoked whenever a scheme item is chosen. */
    public void setOnSchemeSelected(Consumer<SchemeDescriptor> onSchemeSelected) {
        this.onSchemeSelected = Objects.requireNonNull(onSchemeSelected, "onSchemeSelected");
    }

    /** Shows the picker below {@code anchor}, highlighting {@code currentScheme} if present. */
    public void showBelow(Node anchor, SchemeDescriptor currentScheme) {
        Objects.requireNonNull(anchor, "anchor");
        updateActiveCheckmark(currentScheme);
        if (menu.isShowing()) {
            menu.hide();
            return;
        }
        menu.show(anchor, Side.BOTTOM, 0, 2);
    }

    /** Hides the scheme picker menu if it is currently open. */
    public void hide() {
        if (menu.isShowing()) {
            menu.hide();
        }
    }

    /** Selects {@code scheme}, closes the menu, and notifies the selection handler. */
    public void selectScheme(SchemeDescriptor scheme) {
        Objects.requireNonNull(scheme, "scheme");
        hide();
        onSchemeSelected.accept(scheme);
    }

    private void updateActiveCheckmark(SchemeDescriptor currentScheme) {
        String activeClass = currentScheme != null ? currentScheme.className() : null;
        for (Map.Entry<String, MenuItem> entry : itemsByClassName.entrySet()) {
            boolean active = entry.getKey().equals(activeClass);
            if (active) {
                FontIcon check = new FontIcon(Feather.CHECK);
                entry.getValue().setGraphic(check);
            } else {
                entry.getValue().setGraphic(null);
            }
        }
    }
}
