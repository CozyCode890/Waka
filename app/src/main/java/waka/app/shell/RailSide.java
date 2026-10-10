package waka.app.shell;

/**
 * Which edge of the window the rail and the side panel sit on.
 *
 * <p>RIGHT is the default, and that is a deliberate departure from VS Code's own default and from
 * the design reference, both of which put the rail on the left. The person this application is
 * built for runs VS Code with {@code workbench.sideBar.location: right}, so the shell matches the
 * tool they already drive. LEFT is what the rest of the world expects, so it stays available
 * rather than being removed (D-013).
 *
 * <p>S01-T24 stores the choice under {@code %APPDATA%\Waka\} and S01-T25 puts it in the Settings
 * screen. Until then {@link #DEFAULT} is the only value anything sets, and the swap exists so that
 * the layout is built to survive it instead of having the right edge baked in.
 */
public enum RailSide {

    LEFT,
    RIGHT;

    /** D-013: the right edge, because that is how the user already drives VS Code. */
    public static final RailSide DEFAULT = RIGHT;

    /** The other one. The Settings screen toggles rather than picks from a list of two. */
    public RailSide opposite() {
        return this == RIGHT ? LEFT : RIGHT;
    }
}
