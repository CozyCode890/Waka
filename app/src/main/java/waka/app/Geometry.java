package waka.app;

/**
 * Fluent shell geometry constants in logical pixels.
 *
 * <p>These are not in {@code waka.css} and cannot be. JavaFX's "looked-up value" mechanism -
 * the thing that makes {@code -waka-card} work in a stylesheet - resolves colours only; JavaFX
 * CSS has no numeric custom property, so {@code -waka-h-doctab: 35px} is not a thing that can be
 * written. Java constants are also the form the shell actually needs, because every region is
 * built in Java and a {@code setPrefWidth} call wants a number.
 *
 * <p>Every constant here is part of the shell design contract (see {@code memory/SPEC.md}).
 */
public final class Geometry {

    /** The native Win11 caption. Not ours to change - it is here to be subtracted, not set. */
    public static final double CAPTION_HEIGHT = 32;

    /** Dataset tabs ({@code --h-doctab}). */
    public static final double DOCUMENT_TAB_HEIGHT = 35;

    /** The six Weka tasks ({@code --h-segbar}). */
    public static final double SEGMENTED_BAR_HEIGHT = 32;

    /** Per-task action row ({@code --h-toolbar}). */
    public static final double TOOLBAR_HEIGHT = 40;

    /** Controls sitting inside the toolbar, which is shorter than the row holding them. */
    public static final double TOOLBAR_CONTROL_HEIGHT = 28;

    /** Status bar ({@code --h-statusbar}). */
    public static final double STATUS_BAR_HEIGHT = 22;

    /** Bottom panel when open, INCLUDING its tab strip ({@code --h-panel}). */
    public static final double BOTTOM_PANEL_HEIGHT = 224;

    /** The bottom panel's own tab strip, which is part of the 224 above, not added to it. */
    public static final double BOTTOM_PANEL_TAB_STRIP_HEIGHT = 34;

    /** Attribute rows and tree rows ({@code --h-row}). */
    public static final double ROW_HEIGHT = 26;

    /** The rail ({@code --w-rail}). */
    public static final double RAIL_WIDTH = 48;

    /**
     * Icon inside the rail, centred in the 48px rail.
     *
     * <p>This one is APPLIED in {@code waka.css} as {@code -fx-icon-size}, not from here, and the
     * constant is kept for anything that has to lay out around the icon. {@code -fx-icon-size} is
     * a real CSS property rather than one of the numeric custom properties JavaFX does not have,
     * AtlantaFX already sets it to 18 on Ikonli's style class, and a stylesheet beats
     * {@code FontIcon.setIconSize()} - so setting it in Java here reads correctly and does nothing.
     */
    public static final double RAIL_ICON_SIZE = 20;

    /** Side panel ({@code --w-side}). */
    public static final double SIDE_PANEL_WIDTH = 260;

    /**
     * The active-mode bar on the rail's inner edge, and the active document tab's top edge.
     */
    public static final double ACCENT_BAR_THICKNESS = 2;

    /** Controls ({@code --r-ctl}). There is no third radius. */
    public static final double CONTROL_RADIUS = 4;

    /** Cards, flyouts and the window ({@code --r-card}). */
    public static final double CARD_RADIUS = 8;

    /** Every gap and pad in this application is a multiple of this ({@code --sp}). */
    public static final double SPACING = 4;

    /** Command palette width and its distance from the top of the window. */
    public static final double COMMAND_PALETTE_WIDTH = 600;
    public static final double COMMAND_PALETTE_TOP_INSET = 76;

    private Geometry() {
    }
}
