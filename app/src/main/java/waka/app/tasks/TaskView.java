package waka.app.tasks;

import java.util.Optional;

import javafx.scene.layout.Region;

import waka.app.shell.ExplorerTask;
import waka.app.workspace.DatasetSession;
import waka.core.data.DatasetSummary;
import waka.core.engine.RunProgress;
import waka.core.engine.RunRequest;
import waka.core.engine.RunResult;
import waka.core.options.SchemeDescriptor;

/**
 * Contract implemented by each Explorer task view hosted inside the workspace document area.
 */
public interface TaskView {

    /** Which Explorer task this view presents. */
    ExplorerTask task();

    /** Root JavaFX node displayed inside {@link waka.app.shell.ShellFrame} when active. */
    Region region();

    /** Binds this view to {@code session}, or clears it when {@code session} is {@code null}. */
    void bindSession(DatasetSession session);

    /** Notifies this view that the active dataset's attributes, rows, or class index changed. */
    void onDatasetUpdated(DatasetSummary summary);

    /** Notifies this view that a task run started for the active session. */
    void onRunStarted(String runId);

    /** Delivers incremental progress updates while a task run is active. */
    void onRunProgress(RunProgress progress);

    /** Delivers the terminal result of a completed, cancelled, or failed run. */
    void onRunCompleted(RunResult result);

    /**
     * Builds a {@link RunRequest} for {@link waka.core.engine.WekaEngine#execute}, or empty when
     * the task handles its action directly without spawning an algorithm run.
     */
    Optional<RunRequest> buildRunRequest(
            DatasetSession session, SchemeDescriptor scheme, String optionString);
}
