package waka.app.shell;

import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;

/**
 * The application modes on the rail, top to bottom, with Settings pinned to the bottom.
 *
 * <p>App modes only. D-012 keeps Weka's own six tasks - Preprocess, Classify, Cluster, Associate,
 * Select attributes, Visualize - OFF the rail and inside a document tab's segmented bar instead,
 * because putting them here would allow only one active dataset and spend the document tabs on
 * nothing. An Explorer user still finds Classify exactly where they expect it; what the rail adds
 * is the thing the Explorer cannot do at all.
 *
 * <p>Search is here because the user added it when W1 was graded (G-002); the mockup had three.
 *
 * <p>The icons are Feather, through Ikonli (D-035). Note the constant names: the Java enum is
 * {@code Feather.DATABASE}, while {@code fth-database} is the same icon's name in CSS. Writing
 * {@code Feather.FTH_DATABASE} does not compile, and all 286 names in the pack follow the plain
 * form. Which icon means what is NOT graded - no {@code G-NNN} verdict covers the choice of glyph,
 * so these five are a proposal to be looked at, and {@code RUNS} is the one worth arguing about:
 * a play triangle reads as "start a run" when this mode is the history of runs already finished.
 */
public enum RailMode {

    DATASETS(Feather.DATABASE),
    SEARCH(Feather.SEARCH),
    RUNS(Feather.ACTIVITY),
    PACKAGES(Feather.PACKAGE),

    /**
     * Pinned to the bottom of the rail, away from the other four. S01-T25 opens the Settings
     * screen behind it as a hosted panel rather than a dialog (D-027).
     */
    SETTINGS(Feather.SETTINGS);

    private final Ikon icon;

    RailMode(Ikon icon) {
        this.icon = icon;
    }

    public Ikon icon() {
        return icon;
    }

    /** True for the one mode that sits at the bottom, separated from the rest. */
    public boolean isPinnedToBottom() {
        return this == SETTINGS;
    }
}
