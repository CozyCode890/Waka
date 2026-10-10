package waka.app.shell;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import waka.app.Geometry;

/**
 * S01-T15: one document tab. One tab is one dataset (D-012).
 *
 * <p>Three things DESIGN.md grades here, and all three are about telling the active tab from the
 * rest without having to read it:
 *
 * <ul>
 *   <li>G-005: a 2px accent bar on the tab's TOP edge and a {@code --card} fill while it is the
 *       active one. On top rather than beside, which is what tells a document tab apart from the
 *       rail's mode indicator at a glance.</li>
 *   <li>G-006: unsaved work shows as a dot, and that same dot BECOMES the close X when the
 *       pointer is over the tab. One mark in one place, rather than a dot that shuffles aside to
 *       make room for an X.</li>
 *   <li>§Geometry locks the tab at 35px, and §Type puts tab labels on body small, 13/400.</li>
 * </ul>
 *
 * <p>The title is a dataset's file name. That is data, not a user-interface string, so it does not
 * wait for the language pack D-024 holds until S01-T26 - a file called {@code iris.arff} is called
 * that in every language. Nothing else on this tab is text.
 *
 * <p>Not graded, and up for grading from the rendered picture: the 10px of padding either side,
 * the 8px gap before the mark, and the 14px the dot and the X are drawn at.
 */
public final class DocumentTab {

    /** Not graded. Keeps the label off the tab's edges; 8 and 10 sit on §Geometry's 4px step. */
    private static final Insets CONTENT_PADDING = new Insets(0, 10, 0, 10);
    private static final double LABEL_TO_MARK_GAP = 8;

    /** Not graded. Small enough to sit inside a 35px tab without crowding the label. */
    private static final int MARK_SIZE = 14;

    private final VBox node = new VBox();
    private final Region accentBar = new Region();
    private final FontIcon closeIcon = new FontIcon(Feather.X);
    private final Region unsavedDot = new Region();

    private final BooleanProperty active = new SimpleBooleanProperty(this, "active", false);
    private final BooleanProperty unsaved = new SimpleBooleanProperty(this, "unsaved", false);

    private final String title;

    DocumentTab(String title) {
        this.title = title;

        Label label = new Label(title);
        label.getStyleClass().addAll("waka-body-small", "waka-document-tab-label");

        unsavedDot.getStyleClass().add("waka-document-tab-dot");
        unsavedDot.setMinSize(MARK_SIZE / 2.0, MARK_SIZE / 2.0);
        unsavedDot.setMaxSize(MARK_SIZE / 2.0, MARK_SIZE / 2.0);

        // The 14px is in waka.css, not here: AtlantaFX sets -fx-icon-size on Ikonli's own style
        // class and a stylesheet beats setIconSize(), so calling it here would read correctly and
        // do nothing. Same trap as the rail's 20px icon.
        closeIcon.getStyleClass().add("waka-document-tab-close");

        // G-006: the dot and the X share ONE cell, so the label cannot shift when the pointer
        // arrives. Which of the two is drawn is decided in refreshMark().
        StackPane mark = new StackPane(unsavedDot, closeIcon);
        mark.getStyleClass().add("waka-document-tab-mark");
        mark.setMinSize(MARK_SIZE, MARK_SIZE);
        mark.setMaxSize(MARK_SIZE, MARK_SIZE);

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

        node.hoverProperty().addListener((property, wasOver, isOver) -> refreshMark());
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

    /** True while this is the tab the document area is showing. */
    public BooleanProperty activeProperty() {
        return active;
    }

    /** True while this dataset has work that has not been written out. */
    public BooleanProperty unsavedProperty() {
        return unsaved;
    }

    /** The 2px bar along the top edge. Drawn only while this tab is active (G-005). */
    public Region accentBar() {
        return accentBar;
    }

    /** The dot that means unsaved work (G-006). */
    public Region unsavedDot() {
        return unsavedDot;
    }

    /**
     * The X that replaces the dot under the pointer (G-006).
     *
     * <p>A {@link javafx.scene.Node} rather than a {@code Region}: Ikonli's {@code FontIcon} is a
     * {@code Text}, so it is drawn as a glyph and has no background of its own to fill.
     */
    public Node closeIcon() {
        return closeIcon;
    }

    private void refreshActive() {
        node.getStyleClass().removeAll("waka-document-tab-active");
        if (active.get()) {
            node.getStyleClass().add("waka-document-tab-active");
        }
        accentBar.setVisible(active.get());
    }

    /**
     * G-006 in one place: the pointer wins over the dot.
     *
     * <p>The X appears whenever the pointer is on the tab, saved or not, because every tab can be
     * closed. The dot shows only when there is unsaved work AND the pointer is elsewhere, so a tab
     * with nothing pending shows nothing at all until it is pointed at.
     */
    private void refreshMark() {
        boolean pointerIsOver = node.isHover();
        closeIcon.setVisible(pointerIsOver);
        unsavedDot.setVisible(unsaved.get() && !pointerIsOver);
    }
}
