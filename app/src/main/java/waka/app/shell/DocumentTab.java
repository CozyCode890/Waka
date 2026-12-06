package waka.app.shell;

import java.util.Objects;
import java.util.function.Consumer;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import waka.app.Geometry;
import waka.core.i18n.Strings;

/**
 * One document tab, representing one dataset.
 *
 * <p>Three visual rules apply here, and all three are about telling the active tab from the
 * rest without having to read it:
 *
 * <ul>
 *   <li>A 2px accent bar on the tab's TOP edge and a {@code --card} fill while it is the
 *       active one. On top rather than beside, which is what tells a document tab apart from the
 *       rail's mode indicator at a glance.</li>
 *   <li>Unsaved work shows as a dot, and that same dot BECOMES the close X when the
 *       pointer is over the tab. One mark in one place, rather than a dot that shuffles aside to
 *       make room for an X.</li>
 *   <li>Tab height is 35px, and tab labels use body small, 13/400.</li>
 * </ul>
 *
 * <p>The title is a dataset's file name. That is data, not a user-interface string, so it does not
 * wait for the language pack - a file called {@code iris.arff} is called
 * that in every language. Nothing else on this tab is text.
 *
 * <p>Layout details: 10px of padding either side,
 * the 8px gap before the mark, and the 14px the dot and the X are drawn at.
 */
public final class DocumentTab {

    /** Keeps the label off the tab's edges; 8px gap sits on the 4px spacing step. */
    private static final Insets CONTENT_PADDING = new Insets(0, 10, 0, 10);
    private static final double LABEL_TO_MARK_GAP = 8;

    /** Small enough to sit inside a 35px tab without crowding the label. */
    private static final int MARK_SIZE = 14;

    private final VBox node = new VBox();
    private final Region accentBar = new Region();
    private final FontIcon closeIcon = new FontIcon(Feather.X);
    private final Region unsavedDot = new Region();
    private final StackPane mark;

    private final BooleanProperty active = new SimpleBooleanProperty(this, "active", false);
    private final BooleanProperty unsaved = new SimpleBooleanProperty(this, "unsaved", false);
    private final BooleanProperty hovered = new SimpleBooleanProperty(this, "hovered", false);

    private final String title;
    private final Region tabContent;
    private Object userData;

    DocumentTab(String title) {
        this(title, null, ignored -> {});
    }

    DocumentTab(String title, Consumer<DocumentTab> onClose) {
        this(title, null, onClose);
    }

    DocumentTab(String title, Region tabContent, Consumer<DocumentTab> onClose) {
        this.title = Objects.requireNonNull(title, "title");
        this.tabContent = tabContent;
        Objects.requireNonNull(onClose, "onClose");

        Label label = new Label(title);
        label.getStyleClass().addAll("waka-body-small", "waka-document-tab-label");

        unsavedDot.getStyleClass().add("waka-document-tab-dot");
        unsavedDot.setMinSize(MARK_SIZE / 2.0, MARK_SIZE / 2.0);
        unsavedDot.setMaxSize(MARK_SIZE / 2.0, MARK_SIZE / 2.0);

        // The 14px is in waka.css, not here: AtlantaFX sets -fx-icon-size on Ikonli's own style
        // class and a stylesheet beats setIconSize(), so calling it here would read correctly and
        // do nothing. Same trap as the rail's 20px icon.
        closeIcon.getStyleClass().add("waka-document-tab-close");

        // The dot and the X share ONE cell, so the label cannot shift when the pointer
        // arrives. Which of the two is drawn is decided in refreshMark().
        mark = new StackPane(unsavedDot, closeIcon);
        mark.getStyleClass().add("waka-document-tab-mark");
        mark.setMinSize(MARK_SIZE, MARK_SIZE);
        mark.setMaxSize(MARK_SIZE, MARK_SIZE);
        mark.setPickOnBounds(true);
        mark.setAccessibleText(Strings.get("documentTab.close"));
        Tooltip.install(mark, new Tooltip(Strings.get("documentTab.close")));
        mark.setOnMouseClicked(click -> {
            // Consume the click so closing an inactive tab does not bubble up and activate it,
            // and closing the active tab does not re-activate it after handover.
            click.consume();
            onClose.accept(this);
        });

        HBox content = new HBox(LABEL_TO_MARK_GAP, label, mark);
        content.setAlignment(Pos.CENTER_LEFT);
        content.setPadding(CONTENT_PADDING);
        VBox.setVgrow(content, Priority.ALWAYS);

        // The bar keeps its 2px row whether or not it is drawn - setVisible(false) on a managed
        // node still reserves the space - so switching tabs cannot make the label jump by 2px.
        accentBar.getStyleClass().add("waka-document-tab-accent");
        accentBar.setMinHeight(Geometry.ACCENT_BAR_THICKNESS);
        accentBar.setMaxHeight(Geometry.ACCENT_BAR_THICKNESS);
        accentBar.setMaxWidth(Double.MAX_VALUE);

        node.getStyleClass().add("waka-document-tab");
        node.getChildren().setAll(accentBar, content);
        node.setMinHeight(Geometry.DOCUMENT_TAB_HEIGHT);
        node.setPrefHeight(Geometry.DOCUMENT_TAB_HEIGHT);
        node.setMaxHeight(Geometry.DOCUMENT_TAB_HEIGHT);

        node.hoverProperty().addListener((property, wasOver, isOver) -> hovered.set(isOver));
        hovered.addListener((property, wasOver, isOver) -> refreshMark());
        active.addListener((property, wasActive, isActive) -> refreshActive());
        unsaved.addListener((property, wasUnsaved, isUnsaved) -> refreshMark());

        refreshActive();
        refreshMark();
    }

    public Region region() {
        return node;
    }

    public String title() {
        return title;
    }

    /** Optional content region when this tab hosts a {@link HostedPanel}, or {@code null} for datasets. */
    public Region content() {
        return tabContent;
    }

    /** Caller-owned payload associated with this tab (for example a dataset session). */
    public Object userData() {
        return userData;
    }

    /** Attaches caller-owned metadata to this tab. */
    public void setUserData(Object data) {
        this.userData = data;
    }

    /** True while this is the tab the document area is showing. */
    public BooleanProperty activeProperty() {
        return active;
    }

    /** True while this dataset has work that has not been written out. */
    public BooleanProperty unsavedProperty() {
        return unsaved;
    }

    /** The 2px bar along the top edge. Drawn only while this tab is active. */
    public Region accentBar() {
        return accentBar;
    }

    /** The dot that means unsaved work. */
    public Region unsavedDot() {
        return unsavedDot;
    }

    /**
     * The X that replaces the dot under the pointer.
     *
     * <p>A {@link javafx.scene.Node} rather than a {@code Region}: Ikonli's {@code FontIcon} is a
     * {@code Text}, so it is drawn as a glyph and has no background of its own to fill.
     */
    public Node closeIcon() {
        return closeIcon;
    }

    /** Clickable cell holding both the unsaved dot and the close X. */
    public Region closeHitTarget() {
        return mark;
    }

    /**
     * Whether the pointer is currently over this tab.
     *
     * <p>Updated automatically from JavaFX's own hover state and writable so off-screen tests can
     * exercise the dot-to-X transition without moving a pointer onto the desktop.
     */
    public BooleanProperty hoveredProperty() {
        return hovered;
    }

    private void refreshActive() {
        node.getStyleClass().removeAll("waka-document-tab-active");
        if (active.get()) {
            node.getStyleClass().add("waka-document-tab-active");
        }
        accentBar.setVisible(active.get());
    }

    /**
     * The pointer wins over the dot.
     *
     * <p>The X appears whenever the pointer is on the tab, saved or not, because every tab can be
     * closed. The dot shows only when there is unsaved work AND the pointer is elsewhere, so a tab
     * with nothing pending shows nothing at all until it is pointed at.
     */
    private void refreshMark() {
        boolean pointerIsOver = hovered.get() || node.isHover();
        closeIcon.setVisible(pointerIsOver);
        unsavedDot.setVisible(unsaved.get() && !pointerIsOver);
        node.getStyleClass().remove("waka-document-tab-hover");
        if (pointerIsOver) {
            node.getStyleClass().add("waka-document-tab-hover");
        }
    }
}
