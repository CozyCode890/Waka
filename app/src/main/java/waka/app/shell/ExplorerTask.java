package waka.app.shell;

import waka.core.i18n.Strings;

/**
 * The six Explorer tasks in exact Weka order.
 *
 * <p>Never shortened, never translated in v1, never replaced by icons. Explorer's exact
 * words are untouchable so that any student or researcher arriving from Weka finds Classify
 * exactly where they expect it.
 */
public enum ExplorerTask {

    PREPROCESS("explorer.task.preprocess"),
    CLASSIFY("explorer.task.classify"),
    CLUSTER("explorer.task.cluster"),
    ASSOCIATE("explorer.task.associate"),
    SELECT_ATTRIBUTES("explorer.task.selectAttributes"),
    VISUALIZE("explorer.task.visualize");

    private final String labelKey;

    ExplorerTask(String labelKey) {
        this.labelKey = labelKey;
    }

    /** Returns the localized task label from {@link Strings}. */
    public String label() {
        return Strings.get(labelKey);
    }
}
