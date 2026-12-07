package waka.core.settings;

import java.util.Objects;

/**
 * Persisted user preferences for the Waka desktop shell.
 *
 * @param theme theme mode ({@code "AUTO"}, {@code "LIGHT"}, or {@code "DARK"})
 * @param accent accent color hex string (for example {@code "#4CC2FF"})
 * @param railSide edge hosting the rail and side panel ({@code "RIGHT"} or {@code "LEFT"})
 * @param micaEnabled whether Windows 11 Mica backdrop is enabled
 * @param sidePanelOpen whether the side panel starts open
 * @param bottomPanelOpen whether the bottom panel starts open
 * @param sidePanelWidth logical width of the side panel in pixels
 * @param bottomPanelHeight logical height of the bottom panel in pixels
 * @param checkForUpdates whether startup checks GitHub Releases for newer Waka versions
 */
public record AppSettings(
        String theme,
        String accent,
        String railSide,
        boolean micaEnabled,
        boolean sidePanelOpen,
        boolean bottomPanelOpen,
        double sidePanelWidth,
        double bottomPanelHeight,
        boolean checkForUpdates) {

    public static final String DEFAULT_THEME = "AUTO";
    public static final String DEFAULT_ACCENT = "#4CC2FF";
    public static final String DEFAULT_RAIL_SIDE = "RIGHT";
    public static final boolean DEFAULT_MICA_ENABLED = true;
    public static final boolean DEFAULT_SIDE_PANEL_OPEN = true;
    public static final boolean DEFAULT_BOTTOM_PANEL_OPEN = false;
    public static final double DEFAULT_SIDE_PANEL_WIDTH = 260.0;
    public static final double DEFAULT_BOTTOM_PANEL_HEIGHT = 224.0;
    public static final boolean DEFAULT_CHECK_FOR_UPDATES = true;

    public AppSettings(
            String theme,
            String accent,
            String railSide,
            boolean micaEnabled,
            boolean sidePanelOpen,
            boolean bottomPanelOpen,
            double sidePanelWidth,
            double bottomPanelHeight) {
        this(
                theme,
                accent,
                railSide,
                micaEnabled,
                sidePanelOpen,
                bottomPanelOpen,
                sidePanelWidth,
                bottomPanelHeight,
                DEFAULT_CHECK_FOR_UPDATES);
    }

    public AppSettings {
        theme = requireNonBlank(theme, "theme");
        accent = requireNonBlank(accent, "accent");
        railSide = requireNonBlank(railSide, "railSide");
        if (!Double.isFinite(sidePanelWidth) || sidePanelWidth <= 0) {
            throw new IllegalArgumentException("sidePanelWidth must be positive and finite: " + sidePanelWidth);
        }
        if (!Double.isFinite(bottomPanelHeight) || bottomPanelHeight <= 0) {
            throw new IllegalArgumentException(
                    "bottomPanelHeight must be positive and finite: " + bottomPanelHeight);
        }
    }

    /** Returns the default shell settings matching {@code memory/SPEC.md} and {@code Geometry}. */
    public static AppSettings defaults() {
        return new AppSettings(
                DEFAULT_THEME,
                DEFAULT_ACCENT,
                DEFAULT_RAIL_SIDE,
                DEFAULT_MICA_ENABLED,
                DEFAULT_SIDE_PANEL_OPEN,
                DEFAULT_BOTTOM_PANEL_OPEN,
                DEFAULT_SIDE_PANEL_WIDTH,
                DEFAULT_BOTTOM_PANEL_HEIGHT,
                DEFAULT_CHECK_FOR_UPDATES);
    }

    private static String requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return trimmed;
    }
}
