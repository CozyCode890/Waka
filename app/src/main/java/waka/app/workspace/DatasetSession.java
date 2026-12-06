package waka.app.workspace;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import waka.app.shell.DocumentTab;
import waka.app.shell.ExplorerTask;
import waka.core.data.DatasetId;
import waka.core.data.DatasetSummary;
import waka.core.engine.RunResult;
import waka.core.options.OptionCatalog;
import waka.core.options.OptionsModel;
import waka.core.options.SchemeCategory;
import waka.core.options.SchemeDescriptor;

/**
 * Per-open-dataset workspace state bound to a single {@link DocumentTab}.
 *
 * <p>Tracks the current {@link DatasetSummary}, active {@link ExplorerTask}, per-task selected
 * scheme and option string, and the most recent {@link RunResult} for each task.
 */
public final class DatasetSession {

    private final DatasetId datasetId;
    private final String initialFingerprint;
    private final Map<ExplorerTask, SchemeDescriptor> schemesByTask = new EnumMap<>(ExplorerTask.class);
    private final Map<ExplorerTask, String> optionsByTask = new EnumMap<>(ExplorerTask.class);
    private final Map<ExplorerTask, SchemeDescriptor> secondarySchemesByTask =
            new EnumMap<>(ExplorerTask.class);
    private final Map<ExplorerTask, String> secondaryOptionsByTask = new EnumMap<>(ExplorerTask.class);
    private final Map<ExplorerTask, RunResult> resultsByTask = new EnumMap<>(ExplorerTask.class);

    private DatasetSummary summary;
    private DocumentTab tab;
    private ExplorerTask activeTask = ExplorerTask.PREPROCESS;

    public DatasetSession(DatasetSummary summary, DocumentTab tab) {
        this.summary = Objects.requireNonNull(summary, "summary");
        this.tab = Objects.requireNonNull(tab, "tab");
        this.datasetId = summary.id();
        this.initialFingerprint = summary.fingerprint();

        initTaskDefault(ExplorerTask.PREPROCESS, SchemeCategory.FILTER);
        initTaskDefault(ExplorerTask.CLASSIFY, SchemeCategory.CLASSIFIER);
        initTaskDefault(ExplorerTask.CLUSTER, SchemeCategory.CLUSTERER);
        initTaskDefault(ExplorerTask.ASSOCIATE, SchemeCategory.ASSOCIATOR);
        initTaskDefault(ExplorerTask.SELECT_ATTRIBUTES, SchemeCategory.ATTRIBUTE_EVALUATOR);
        initTaskSecondaryDefault(ExplorerTask.SELECT_ATTRIBUTES, SchemeCategory.ATTRIBUTE_SEARCH);
        optionsByTask.put(ExplorerTask.VISUALIZE, "");
    }

    /** Opaque dataset identifier registered in {@link waka.core.engine.WekaEngine}. */
    public DatasetId datasetId() {
        return datasetId;
    }

    /** Latest dataset summary snapshot (updated after filters, removals, class changes, or undo). */
    public DatasetSummary summary() {
        return summary;
    }

    /** Replaces the current dataset summary snapshot. */
    public void setSummary(DatasetSummary summary) {
        this.summary = Objects.requireNonNull(summary, "summary");
    }

    /** The document tab displaying this dataset session. */
    public DocumentTab tab() {
        return tab;
    }

    /** Currently selected Explorer task for this dataset. */
    public ExplorerTask activeTask() {
        return activeTask;
    }

    /** Switches the active Explorer task remembered for this dataset. */
    public void setActiveTask(ExplorerTask task) {
        this.activeTask = Objects.requireNonNull(task, "task");
    }

    /** Returns the selected scheme for {@code task}, or {@code null} when none applies. */
    public SchemeDescriptor schemeFor(ExplorerTask task) {
        Objects.requireNonNull(task, "task");
        return schemesByTask.get(task);
    }

    /** Returns the option string remembered for {@code task}. */
    public String optionStringFor(ExplorerTask task) {
        Objects.requireNonNull(task, "task");
        return optionsByTask.getOrDefault(task, "");
    }

    /** Updates the remembered scheme and CLI option string for {@code task}. */
    public void setSchemeAndOptions(
            ExplorerTask task, SchemeDescriptor scheme, String optionString) {
        Objects.requireNonNull(task, "task");
        if (scheme == null) {
            schemesByTask.remove(task);
        } else {
            schemesByTask.put(task, scheme);
        }
        optionsByTask.put(task, optionString == null ? "" : optionString);
    }

    /** Returns the selected secondary scheme for {@code task}, or {@code null} when none applies. */
    public SchemeDescriptor secondarySchemeFor(ExplorerTask task) {
        Objects.requireNonNull(task, "task");
        return secondarySchemesByTask.get(task);
    }

    /** Returns the secondary option string remembered for {@code task}. */
    public String secondaryOptionStringFor(ExplorerTask task) {
        Objects.requireNonNull(task, "task");
        return secondaryOptionsByTask.getOrDefault(task, "");
    }

    /** Updates the remembered secondary scheme and CLI option string for {@code task}. */
    public void setSecondarySchemeAndOptions(
            ExplorerTask task, SchemeDescriptor scheme, String optionString) {
        Objects.requireNonNull(task, "task");
        if (scheme == null) {
            secondarySchemesByTask.remove(task);
        } else {
            secondarySchemesByTask.put(task, scheme);
        }
        secondaryOptionsByTask.put(task, optionString == null ? "" : optionString);
    }

    /** Returns the most recent {@link RunResult} recorded for {@code task}, if any. */
    public Optional<RunResult> lastResultFor(ExplorerTask task) {
        Objects.requireNonNull(task, "task");
        return Optional.ofNullable(resultsByTask.get(task));
    }

    /** Stores or clears the latest {@link RunResult} for {@code task}. */
    public void setLastResult(ExplorerTask task, RunResult result) {
        Objects.requireNonNull(task, "task");
        if (result == null) {
            resultsByTask.remove(task);
        } else {
            resultsByTask.put(task, result);
        }
    }

    String initialFingerprint() {
        return initialFingerprint;
    }

    void rebindTab(DocumentTab restoredTab) {
        this.tab = Objects.requireNonNull(restoredTab, "restoredTab");
    }

    private void initTaskDefault(ExplorerTask task, SchemeCategory category) {
        SchemeDescriptor scheme = OptionCatalog.defaultSchemeFor(category);
        schemesByTask.put(task, scheme);
        optionsByTask.put(task, new OptionsModel(scheme).toOptionString());
    }

    private void initTaskSecondaryDefault(ExplorerTask task, SchemeCategory category) {
        SchemeDescriptor scheme = OptionCatalog.defaultSchemeFor(category);
        secondarySchemesByTask.put(task, scheme);
        secondaryOptionsByTask.put(task, new OptionsModel(scheme).toOptionString());
    }
}
