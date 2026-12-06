package waka.core.engine;

/**
 * Controls whether a {@link WekaEngine} task executes inside the host JVM or in an isolated child
 * JVM process.
 */
public enum ExecutionMode {
    AUTO,
    IN_PROCESS,
    SUBPROCESS
}
