package waka.core.engine;

import java.util.concurrent.CompletableFuture;

/**
 * Handle for observing and cancelling an asynchronous {@link WekaEngine#execute} run.
 */
public interface RunHandle {

    /** Returns the identifier of the run tracked by this handle. */
    String runId();

    /** Returns the future completed with the final {@link RunResult} (including on cancellation). */
    CompletableFuture<RunResult> future();

    /** Requests cancellation, forcibly terminating any subprocess tree if running out-of-process. */
    void cancel();

    /** Returns {@code true} once the run has completed, failed, or been cancelled. */
    boolean isDone();

    /** Returns {@code true} if cancellation was requested or the run ended cancelled. */
    boolean isCancelled();
}
