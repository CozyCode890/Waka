package waka.core.engine;

/**
 * Identifies the kind of Weka task submitted to {@link WekaEngine#execute}.
 */
public enum TaskKind {
    FILTER,
    CLASSIFY,
    CLUSTER,
    ASSOCIATE,
    SELECT_ATTRIBUTES
}
