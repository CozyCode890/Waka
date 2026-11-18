package waka.app.shell;

import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import waka.app.Geometry;

/**
 * S01-T13: the shape of the window, and nothing else.
 *
 * <p>Five regions, in the arrangement DESIGN.md §Geometry and §Components lock:
 *
 * <pre>
 *   +--------------------------------------------------+  &lt;- native Win11 caption, 32px, NOT ours
 *   |                                    |          |##|
 *   |          document area             |   side   |##|  ## rail, 48px
 *   |            (centre)                |   panel  |##|
 *   |                                    |   260px  |##|
 *   +--------------------------------------------------+
 *   |                  status bar, 22px                |
 *   +--------------------------------------------------+
 * </pre>
 *
 * <p>The caption is drawn by Windows, not by this class. D-014 keeps the native title bar because
 * Mica and a custom-drawn header are mutually exclusive until JavaFX 28, so there is no 32px
 * region below for it: {@link Geometry#CAPTION_HEIGHT} exists to be subtracted when something has
 * to reason about the whole window, never to be set on a node here. A caption region in this class
 * would be a second title bar under the real one.
 *
 * <p>This class builds every region as an empty {@link Region} carrying its style class, and hands
 * them out through the accessors below. S01-T14 to T20 fill them in; the arrangement, the widths
 * and the heights are settled here once so that eight tasks do not each re-decide them. Nothing
 * here paints a surface except the hairlines between regions, because every other fill belongs to
 * the region that owns it and arrives with that region's own task.
 *
 * <p>No text, by design. D-024 requires every visible string to come from the language pack from
 * the first screen, and the language pack is S01-T26.
 */
public final class ShellFrame {

    /**
     * The hairline between two regions.
     *
     * <p>NOT a DESIGN.md §Geometry number: §Geometry locks heights, widths and radii and says
     * nothing about line thickness, so this carries no {@code G-NNN} verdict and is not binding.
     * One pixel is simply the thinnest line that renders. The colour it is painted in,
     * {@code --divider}, IS graded, and §Colour calls it "every structural line".
     */
    private static final double DIVIDER_THICKNESS = 1;

    private final ObjectProperty<RailSide> railSide =
            new SimpleObjectProperty<>(this, "railSide", RailSide.DEFAULT);

    private final Rail rail = new Rail(railSide);
    private final Region sidePanel = verticalRegion("waka-side-panel", Geometry.SIDE_PANEL_WIDTH);
    private final Region statusBar = horizontalRegion("waka-status-bar", Geometry.STATUS_BAR_HEIGHT);

    private final Region railDivider = verticalRegion("waka-divider", DIVIDER_THICKNESS);
    private final Region sidePanelDivider = verticalRegion("waka-divider", DIVIDER_THICKNESS);
    private final Region statusBarDivider = horizontalRegion("waka-divider", DIVIDER_THICKNESS);
    private final Region documentTabsDivider = horizontalRegion("waka-divider", DIVIDER_THICKNESS);
    private final Region toolbarDivider = horizontalRegion("waka-divider", DIVIDER_THICKNESS);

    private final DocumentTabs documentTabs = new DocumentTabs();
    private final SegmentedBar segmentedBar = new SegmentedBar();
    private final Toolbar toolbar = new Toolbar();
    private final StackPane documentContent = createDocumentContent();
    private final VBox documentArea = new VBox();

    private final HBox contentRow = new HBox();
    private final VBox root = new VBox();

    public ShellFrame() {
        documentArea.getStyleClass().add("waka-document-area");
        VBox.setVgrow(documentContent, Priority.ALWAYS);
        // The hairline under the strip was graded in 2026-10-09 off the T15 picture: without it
        // the tab row and the content below it run together, because an inactive tab paints
        // nothing at all. See DESIGN §Ledger, row `doctabs`.
        // The toolbar's own hairline is the W1 mockup's `border-bottom` on `.toolbar`, the same
        // 1px --divider every other boundary uses. It separates the action row from the task body
        // below it, which in S01 is still the placeholder.
        documentArea.getChildren().setAll(
                documentTabs.region(), documentTabsDivider, segmentedBar.region(),
                toolbar.region(), toolbarDivider, documentContent);

        // S01 only. The scope fence for this stage has the tabs opening and closing around a
        // placeholder, so there has to be something to open: two of Weka's own sample datasets by
        // name, one of them with unsaved work so that G-006's dot can be seen at all. S03 deletes
        // this and opens a tab because a file was actually loaded.
        documentTabs.open("iris.arff");
        documentTabs.open("diabetes.arff").unsavedProperty().set(true);
        documentTabs.activeTabProperty().set(documentTabs.tabs().getFirst());

        // Focus parks in the document area, NOT in the toolbar's option string. Graded as
        // §Ledger `focus`, 2026-11-18, off the T17 pictures: the field is the scene's first
        // focusable node, so without this it took focus at startup and selected its own text,
        // which is what every T17 snapshot shows. Nobody opens this app meaning to edit an
        // option string first. It is NOT a determinism fix - two consecutive renders produced
        // byte-identical PNGs for all 20 files, so the caret was never making the suite flake.
        documentContent.setFocusTraversable(true);
        documentContent.sceneProperty().addListener((property, hadNoScene, scene) -> {
            if (scene != null) {
                Platform.runLater(documentContent::requestFocus);
            }
        });

        contentRow.getStyleClass().add("waka-content-row");
        VBox.setVgrow(contentRow, Priority.ALWAYS);
        contentRow.setMaxHeight(Double.MAX_VALUE);

        root.getStyleClass().add("waka-shell");
        root.getChildren().setAll(contentRow, statusBarDivider, statusBar);

        arrangeContentRow();
        railSide.addListener((property, wasOn, isOn) -> arrangeContentRow());
    }

    /** The node to hand to a {@code Scene}. */
    public Region region() {
        return root;
    }

    /**
     * Which edge the rail and the side panel are on. Bindable rather than a setter, because
     * S01-T24's settings store and S01-T25's Settings screen both drive it and a listener here is
     * what re-lays the row out.
     */
    public ObjectProperty<RailSide> railSideProperty() {
        return railSide;
    }

    public RailSide railSide() {
        return railSide.get();
    }

    /** The 48px strip of app modes (S01-T14). */
    public Rail rail() {
        return rail;
    }

    /** The 260px panel beside the rail. */
    public Region sidePanel() {
        return sidePanel;
    }

    /** The centre: the tab strip and whatever the active tab is showing. */
    public Region documentArea() {
        return documentArea;
    }

    /** The open datasets (S01-T15). */
    public DocumentTabs documentTabs() {
        return documentTabs;
    }

    /** The six Explorer tasks segmented bar (S01-T16). */
    public SegmentedBar segmentedBar() {
        return segmentedBar;
    }

    /** The 40px per-task action row: Apply/Stop and the option string (S01-T17). */
    public Toolbar toolbar() {
        return toolbar;
    }

    /** What sits below the tab strip. A placeholder for the whole of S01. */
    public StackPane documentContent() {
        return documentContent;
    }

    /** The 22px strip along the bottom. S01-T19 fills it and tints it. */
    public Region statusBar() {
        return statusBar;
    }

    /**
     * Put the content row's children in the order {@link #railSide} asks for.
     *
     * <p>Rebuilding the list rather than nudging margins: the rail is at one end or the other, the
     * side panel is always between the rail and the document area, and a divider sits on each
     * boundary. Expressing that as an order is what makes the swap a two-line change instead of
     * four coordinates to keep in step.
     */
    private void arrangeContentRow() {
        HBox.setHgrow(documentArea, Priority.ALWAYS);
        documentArea.setMaxWidth(Double.MAX_VALUE);

        if (railSide.get() == RailSide.LEFT) {
            contentRow.getChildren().setAll(
                    rail.region(), railDivider, sidePanel, sidePanelDivider, documentArea);
        } else {
            contentRow.getChildren().setAll(
                    documentArea, sidePanelDivider, sidePanel, railDivider, rail.region());
        }
    }

    /**
     * The placeholder that sits below the tab strip for the whole of S01.
     *
     * <p>It is here because the scope fence for this stage says the document tabs open and close
     * around a placeholder; loading an actual ARFF into it is S03's job. It also carried
     * {@code --card} and {@code --accent} for {@code ColourTokenTest} while nothing else did -
     * that test now reads those two tokens off the rail's indicator and the active document tab,
     * which are the nodes that own them by right, so this is only a placeholder again.
     */
    private static StackPane createDocumentContent() {
        Region accentBar = new Region();
        accentBar.getStyleClass().add("waka-document-placeholder-accent");
        accentBar.setMinHeight(Geometry.ACCENT_BAR_THICKNESS);
        accentBar.setMaxSize(Geometry.COMMAND_PALETTE_WIDTH, Geometry.ACCENT_BAR_THICKNESS);

        StackPane card = new StackPane(accentBar);
        card.getStyleClass().add("waka-document-placeholder");
        card.setMaxSize(Geometry.COMMAND_PALETTE_WIDTH, Geometry.BOTTOM_PANEL_HEIGHT);
        StackPane.setAlignment(accentBar, Pos.TOP_CENTER);

        StackPane content = new StackPane(card);
        content.getStyleClass().add("waka-document-content");
        return content;
    }

    /** A region of a fixed width that fills the height it is given. */
    private static Region verticalRegion(String styleClass, double width) {
        Region region = new Region();
        region.getStyleClass().add(styleClass);
        region.setMinWidth(width);
        region.setPrefWidth(width);
        region.setMaxWidth(width);
        region.setMaxHeight(Double.MAX_VALUE);
        return region;
    }

    /** A region of a fixed height that fills the width it is given. */
    private static Region horizontalRegion(String styleClass, double height) {
        Region region = new Region();
        region.getStyleClass().add(styleClass);
        region.setMinHeight(height);
        region.setPrefHeight(height);
        region.setMaxHeight(height);
        region.setMaxWidth(Double.MAX_VALUE);
        return region;
    }
}
