package waka.app.shell;

/**
 * The six Explorer tasks in exact Weka order.
 *
 * <p>Never shortened, never translated in v1, never replaced by icons. Explorer's exact
 * words are untouchable so that any student or researcher arriving from Weka finds Classify
 * exactly where they expect it.
 */
public enum ExplorerTask {

    PREPROCESS("Preprocess"),
    CLASSIFY("Classify"),
    CLUSTER("Cluster"),
    ASSOCIATE("Associate"),
    SELECT_ATTRIBUTES("Select attributes"),
    VISUALIZE("Visualize");

    private final String label;

    ExplorerTask(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
