package waka.app.shell;

import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;

import waka.core.i18n.Strings;

/**
 * The application modes on the rail, top to bottom, with Settings pinned to the bottom.
 *
 * <p>App modes only. Weka's own six tasks - Preprocess, Classify, Cluster, Associate,
 * Select attributes, Visualize - stay off the rail and inside a document tab's segmented bar instead,
 * because putting them here would allow only one active dataset and spend the document tabs on
 * nothing. An Explorer user still finds Classify exactly where they expect it; what the rail adds
 * is the thing the Explorer cannot do at all.
 *
 * <p>The icons are Feather, through Ikonli. Note the constant names: the Java enum is
 * {@code Feather.DATABASE}, while {@code fth-database} is the same icon's name in CSS. Writing
 * {@code Feather.FTH_DATABASE} does not compile, and all 286 names in the pack follow the plain
 * form. {@code RUNS} uses {@code ACTIVITY} rather than a play triangle because
 * a play triangle reads as "start a run" when this mode is the history of runs already finished.
 */
public enum RailMode {

    DATASETS(Feather.DATABASE, "rail.mode.datasets"),
    SEARCH(Feather.SEARCH, "rail.mode.search"),
    RUNS(Feather.ACTIVITY, "rail.mode.runs"),
    PACKAGES(Feather.PACKAGE, "rail.mode.packages"),

    /**
     * Pinned to the bottom of the rail; opens Settings as a hosted panel rather than a dialog.
     */
    SETTINGS(Feather.SETTINGS, "rail.mode.settings");

    private final Ikon icon;
    private final String labelKey;

    RailMode(Ikon icon, String labelKey) {
        this.icon = icon;
        this.labelKey = labelKey;
    }

    public Ikon icon() {
        return icon;
    }

    /** Returns the localized tooltip and accessible label from {@link Strings}. */
    public String label() {
        return Strings.get(labelKey);
    }

    /** True for the one mode that sits at the bottom, separated from the rest. */
    public boolean isPinnedToBottom() {
        return this == SETTINGS;
    }
}
