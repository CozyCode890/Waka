package waka.core.engine;

import java.util.concurrent.CompletableFuture;

/**
 * Handle for an active command launched through {@link TerminalRunner}.
 */
public interface TerminalHandle {

    /** Future completed with the process exit code once the command and its streams finish. */
    CompletableFuture<Integer> exitCode();

    /** Forcibly terminates the command and its descendant process tree. */
    void cancel();

    /** Returns {@code true} while the underlying OS process is still alive. */
    boolean isAlive();
}
