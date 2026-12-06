package waka.core.engine;

/**
 * Incremental progress notification emitted while a Weka task is running.
 *
 * @param runId identifier of the active run
 * @param phase short machine-friendly phase label
 * @param fraction completion fraction in {@code [0.0, 1.0]}, or negative when indeterminate
 * @param message human-readable status message
 */
public record RunProgress(
        String runId,
        String phase,
        double fraction,
        String message) {

    public RunProgress {
        runId = runId == null ? "" : runId;
        phase = phase == null ? "" : phase;
        if (Double.isNaN(fraction)) {
            fraction = 0.0;
        }
        message = message == null ? "" : message;
    }
}
