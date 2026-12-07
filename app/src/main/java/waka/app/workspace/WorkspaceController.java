package waka.app.workspace;

import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javafx.application.Platform;
import javafx.beans.value.ObservableBooleanValue;

import waka.app.shell.DocumentTab;
import waka.app.shell.DocumentTabs;
import waka.app.shell.ExplorerTask;
import waka.app.shell.RailMode;
import waka.app.shell.RunBlockView;
import waka.app.shell.ShellFrame;
import waka.app.tasks.AssociateView;
import waka.app.tasks.ClassifyView;
import waka.app.tasks.ClusterView;
import waka.app.tasks.PreprocessView;
import waka.app.tasks.SelectAttributesView;
import waka.app.tasks.TaskView;
import waka.app.tasks.VisualizeView;
import waka.core.data.DatasetSummary;
import waka.core.engine.RunHandle;
import waka.core.engine.RunRequest;
import waka.core.engine.RunResult;
import waka.core.engine.RunStatus;
import waka.core.engine.WekaEngine;
import waka.core.i18n.Strings;
import waka.core.options.OptionApplyResult;
import waka.core.options.OptionCatalog;
import waka.core.options.OptionsModel;
import waka.core.options.SchemeCategory;
import waka.core.options.SchemeDescriptor;

/**
 * Coordinates open {@link DatasetSession} tabs, {@link TaskView} switching, scheme/option
 * synchronization, asynchronous dataset operations, and live {@link WekaEngine} runs.
 */
public final class WorkspaceController {

    private static final DateTimeFormatter RUN_TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final ShellFrame shell;
    private final WekaEngine engine;
    private final Supplier<Optional<Path>> fileChooser;
    private final DatasetsSideView datasetsSideView;
    private final SelectAttributesView selectAttributesView;

    private final List<DatasetSession> sessions = new ArrayList<>();
    private final Map<ExplorerTask, TaskView> taskViews = new EnumMap<>(ExplorerTask.class);

    private DatasetSession activeSession;
    private RunHandle activeRunHandle;
    private Consumer<RunResult> onRunCompletedListener;
    private boolean syncingToolbar;
    private boolean editingSearchOptions;
    private boolean disposed;

    public WorkspaceController(
            ShellFrame shell,
            WekaEngine engine,
            ObservableBooleanValue darkTheme,
            Supplier<Optional<Path>> fileChooser) {
        this.shell = Objects.requireNonNull(shell, "shell");
        this.engine = Objects.requireNonNull(engine, "engine");
        Objects.requireNonNull(darkTheme, "darkTheme");
        this.fileChooser = Objects.requireNonNull(fileChooser, "fileChooser");

        this.datasetsSideView = new DatasetsSideView(this::promptAndOpenDataset, this::selectSession);
        shell.sidePanel().setModeContent(RailMode.DATASETS, datasetsSideView.region());
        shell.welcomeOpenButton().setOnAction(event -> promptAndOpenDataset());

        shell.toolbar().applyButton().setOnAction(event -> applyCurrentTask());
        shell.toolbar().stopButton().setOnAction(event -> stopCurrentRun());

        registerTaskView(
                ExplorerTask.PREPROCESS,
                new PreprocessView(engine, darkTheme, this::removeAttributesOnActiveSession));
        registerTaskView(
                ExplorerTask.CLASSIFY,
                new ClassifyView(shell.hostedPanels(), this.fileChooser));
        registerTaskView(
                ExplorerTask.CLUSTER,
                new ClusterView(shell.hostedPanels()));
        registerTaskView(
                ExplorerTask.ASSOCIATE,
                new AssociateView(
                        shell.hostedPanels(),
                        () -> activateTask(
                                ExplorerTask.PREPROCESS,
                                OptionCatalog.describe(
                                        "weka.filters.unsupervised.attribute.Discretize"))));
        this.selectAttributesView = new SelectAttributesView(
                shell.hostedPanels(),
                this::openSearchOptionsEditor);
        registerTaskView(ExplorerTask.SELECT_ATTRIBUTES, selectAttributesView);
        registerTaskView(
                ExplorerTask.VISUALIZE,
                new VisualizeView(engine, darkTheme));

        wireListeners();
    }

    /** Returns the underlying {@link WekaEngine} owned by the application. */
    public WekaEngine engine() {
        return engine;
    }

    /** Loads {@code file} asynchronously, opens a dataset tab, and activates its session. */
    public CompletableFuture<DatasetSession> openDataset(Path file) {
        Objects.requireNonNull(file, "file");
        CompletableFuture<DatasetSession> resultFuture = new CompletableFuture<>();
        if (disposed) {
            resultFuture.cancel(false);
            return resultFuture;
        }

        String fileName = file.getFileName() != null ? file.getFileName().toString() : file.toString();
        runOnFx(() -> shell.statusBar().activityTextProperty().set(
                Strings.format("statusBar.loading", fileName)));

        engine.loadDataset(file).whenComplete((summary, error) -> Platform.runLater(() -> {
            if (error != null) {
                Throwable cause = unwrap(error);
                shell.statusBar().activityTextProperty().set(
                        Strings.format("statusBar.loadFailed", cleanMessage(cause)));
                resultFuture.completeExceptionally(cause);
                return;
            }
            if (disposed) {
                engine.closeDataset(summary.id());
                resultFuture.cancel(false);
                return;
            }
            DatasetSession session = registerSessionOnFx(summary);
            shell.statusBar().activityTextProperty().set(Strings.get("statusBar.ready"));
            resultFuture.complete(session);
        }));

        return resultFuture;
    }

    /** Currently active dataset session, or empty when no dataset tab is active. */
    public Optional<DatasetSession> activeSession() {
        return Optional.ofNullable(activeSession);
    }

    /** Unmodifiable snapshot of currently open dataset sessions in tab order. */
    public List<DatasetSession> sessions() {
        return List.copyOf(sessions);
    }

    /** Registers the {@link TaskView} responsible for presenting {@code task}. */
    public void registerTaskView(ExplorerTask task, TaskView view) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(view, "view");
        taskViews.put(task, view);
        if (activeSession != null && activeSession.activeTask() == task) {
            view.bindSession(activeSession);
            shell.setTaskView(view.region());
        }
    }

    /** Returns the registered {@link TaskView} for {@code task}, if present. */
    public Optional<TaskView> taskView(ExplorerTask task) {
        Objects.requireNonNull(task, "task");
        return Optional.ofNullable(taskViews.get(task));
    }

    /** Registers an optional listener notified after each {@link WekaEngine#execute} run finishes. */
    public void setOnRunCompleted(Consumer<RunResult> listener) {
        this.onRunCompletedListener = listener;
    }

    /** Executes the active Explorer task (filter in Preprocess, or algorithm run otherwise). */
    public void applyCurrentTask() {
        if (disposed || activeSession == null || shell.toolbar().isRunning()) {
            return;
        }
        DatasetSession targetSession = activeSession;
        ExplorerTask task = targetSession.activeTask();
        SchemeDescriptor scheme = shell.toolbar().scheme();
        String optionString = commitToolbarOptions(scheme);
        if (optionString == null) {
            return;
        }

        targetSession.setSchemeAndOptions(task, scheme, optionString);

        if (task == ExplorerTask.PREPROCESS) {
            if (scheme != null) {
                applyFilterOnSession(targetSession, scheme, optionString);
            }
            return;
        }

        TaskView view = taskViews.get(task);
        if (view == null) {
            return;
        }
        Optional<RunRequest> reqOpt = view.buildRunRequest(targetSession, scheme, optionString);
        if (reqOpt.isEmpty()) {
            return;
        }

        RunRequest request = reqOpt.get();
        shell.toolbar().runningProperty().set(true);
        shell.statusBar().activityTextProperty().set(Strings.format(
                "statusBar.running",
                scheme != null ? scheme.displayName() : task.label()));
        view.onRunStarted(request.runId());

        RunHandle handle = engine.execute(request, progress -> Platform.runLater(() -> {
            if (activeSession == targetSession) {
                view.onRunProgress(progress);
            }
            if (progress != null && !progress.message().isBlank()) {
                shell.statusBar().activityTextProperty().set(progress.message());
            }
        }));
        activeRunHandle = handle;
        handle.future().whenComplete((result, error) -> Platform.runLater(() ->
                handleRunCompleted(handle, targetSession, task, view, result, error)));
    }

    /** Cancels the active {@link WekaEngine} run, if one is running. */
    public void stopCurrentRun() {
        RunHandle handle = activeRunHandle;
        if (handle != null) {
            handle.cancel();
        }
    }

    /** Switches the active task tab and optionally selects {@code optionalScheme}. */
    public void activateTask(ExplorerTask task, SchemeDescriptor optionalScheme) {
        Objects.requireNonNull(task, "task");
        if (activeSession != null) {
            if (optionalScheme != null) {
                SchemeDescriptor existing = activeSession.schemeFor(task);
                String options = optionalScheme.equals(existing)
                        ? activeSession.optionStringFor(task)
                        : new OptionsModel(optionalScheme).toOptionString();
                activeSession.setSchemeAndOptions(task, optionalScheme, options);
            }
            activeSession.setActiveTask(task);
        } else if (optionalScheme != null) {
            shell.toolbar().schemeProperty().set(optionalScheme);
        }

        if (shell.segmentedBar().activeTask() == task) {
            onTaskChanged(task);
        } else {
            shell.segmentedBar().activeTaskProperty().set(task);
        }
    }

    /** Stops any active run and closes the underlying {@link WekaEngine}. */
    public void shutdown() {
        if (disposed) {
            return;
        }
        disposed = true;
        stopCurrentRun();
        engine.close();
    }

    /**
     * Refreshes {@link waka.app.options.SchemePicker} and {@link SelectAttributesView} from
     * {@link OptionCatalog} after package changes without requiring an application restart.
     */
    public void refreshSchemeCatalog() {
        if (disposed) {
            return;
        }
        for (DatasetSession session : sessions) {
            sanitizeSessionSchemes(session);
        }

        if (activeSession == null) {
            List<SchemeDescriptor> allSchemes = OptionCatalog.allSchemes();
            syncingToolbar = true;
            try {
                shell.toolbar().schemePicker().setSchemes(allSchemes);
                SchemeDescriptor current = shell.toolbar().scheme();
                boolean stillAvailable = current != null && isSchemeAvailable(current.className(), allSchemes);
                if (!stillAvailable) {
                    editingSearchOptions = false;
                    SchemeDescriptor fallback = OptionCatalog.defaultSchemeFor(SchemeCategory.FILTER);
                    shell.toolbar().schemeProperty().set(fallback);
                    shell.optionsEditor().setScheme(fallback);
                    shell.toolbar().optionField().setText(shell.optionsEditor().optionStringProperty().get());
                }
            } finally {
                syncingToolbar = false;
            }
            selectAttributesView.refreshSearchSchemes();
            return;
        }

        ExplorerTask currentTask = activeSession.activeTask();
        List<SchemeDescriptor> categorySchemes = schemesForTask(currentTask);
        shell.setToolbarShown(!categorySchemes.isEmpty());

        syncingToolbar = true;
        try {
            shell.toolbar().schemePicker().setSchemes(categorySchemes);
            if (!categorySchemes.isEmpty()) {
                SchemeDescriptor targetScheme = activeSession.schemeFor(currentTask);
                String targetOptions = activeSession.optionStringFor(currentTask);
                if (targetScheme == null) {
                    targetScheme = defaultSchemeForTask(currentTask);
                    targetOptions = new OptionsModel(targetScheme).toOptionString();
                    activeSession.setSchemeAndOptions(currentTask, targetScheme, targetOptions);
                }
                if (!targetScheme.equals(shell.toolbar().scheme())) {
                    editingSearchOptions = false;
                    shell.toolbar().schemeProperty().set(targetScheme);
                    Optional<String> err = shell.optionsEditor().applyOptionString(targetOptions);
                    if (err.isPresent()) {
                        shell.toolbar().optionField().setText(targetOptions);
                    }
                }
            }
        } finally {
            syncingToolbar = false;
        }

        if (currentTask == ExplorerTask.SELECT_ATTRIBUTES) {
            selectAttributesView.onEvaluatorSchemeChanged(
                    activeSession.schemeFor(ExplorerTask.SELECT_ATTRIBUTES));
        }
        selectAttributesView.refreshSearchSchemes();
    }

    private void wireListeners() {
        shell.segmentedBar().activeTaskProperty().addListener((obs, oldTask, newTask) -> {
            if (newTask != null) {
                onTaskChanged(newTask);
            }
        });

        shell.documentTabs().activeTabProperty().addListener((obs, oldTab, newTab) ->
                onActiveTabChanged(newTab));

        shell.documentTabs().addOnTabClosedObserver((closedTab, closedMeta) -> {
            if (closedTab.userData() instanceof DatasetSession session) {
                sessions.remove(session);
                if (activeSession == session) {
                    activeSession = null;
                }
                datasetsSideView.setSessions(sessions, activeSession);
            }
        });

        shell.documentTabs().addOnTabRestoredObserver(restoredTab -> {
            if (restoredTab.userData() instanceof DatasetSession session) {
                session.rebindTab(restoredTab);
                insertSessionInTabOrder(session, restoredTab);
                datasetsSideView.setSessions(sessions, activeSession);
            }
        });

        shell.toolbar().schemeProperty().addListener((obs, oldScheme, newScheme) -> {
            if (syncingToolbar || newScheme == null) {
                return;
            }
            editingSearchOptions = false;
            if (activeSession == null) {
                return;
            }
            ExplorerTask task = activeSession.activeTask();
            activeSession.setSchemeAndOptions(
                    task, newScheme, shell.optionsEditor().optionStringProperty().get());
            if (task == ExplorerTask.SELECT_ATTRIBUTES) {
                selectAttributesView.onEvaluatorSchemeChanged(newScheme);
            }
        });

        shell.toolbar().optionField().textProperty().addListener((obs, oldText, newText) -> {
            if (syncingToolbar || editingSearchOptions || activeSession == null) {
                return;
            }
            ExplorerTask task = activeSession.activeTask();
            activeSession.setSchemeAndOptions(
                    task, shell.toolbar().scheme(), newText == null ? "" : newText);
        });

        shell.toolbar().schemePicker().showingProperty().addListener((obs, wasShowing, isShowing) -> {
            if (isShowing && editingSearchOptions) {
                restoreOptionsEditorToPrimaryScheme();
            }
        });

        shell.toolbar().optionField().focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (isFocused && editingSearchOptions) {
                restoreOptionsEditorToPrimaryScheme();
            }
        });

        shell.optionsEditor().optionStringProperty().addListener((obs, oldCli, newCli) -> {
            if (!editingSearchOptions || syncingToolbar) {
                return;
            }
            SchemeDescriptor activeSearch = selectAttributesView.searchSchemeCombo().getValue();
            if (activeSearch == null
                    || !shell.optionsEditor().model().scheme().className()
                            .equals(activeSearch.className())) {
                editingSearchOptions = false;
                return;
            }
            String nextSearchCli = newCli == null ? "" : newCli;
            selectAttributesView.updateSearchOptions(nextSearchCli);
            restoreToolbarPrimaryDisplay();
        });

        shell.optionsEditor().cliErrorProperty().addListener((obs, oldErr, newErr) -> {
            if (editingSearchOptions && !syncingToolbar) {
                shell.toolbar().setCliError("");
            }
        });

        shell.optionsEditor().cliWarningProperty().addListener((obs, oldWarn, newWarn) -> {
            if (editingSearchOptions && !syncingToolbar) {
                shell.toolbar().setCliWarning("");
            }
        });

        selectAttributesView.setOnSearchSchemeChanged((searchScheme, searchOptions) -> {
            if (editingSearchOptions && searchScheme != null) {
                openSearchOptionsEditor(searchScheme, searchOptions);
            }
        });

        selectAttributesView.setOnSearchOptionsCommitted((searchScheme, searchOptions) -> {
            if (editingSearchOptions && searchScheme != null
                    && shell.optionsEditor().model().scheme().className()
                            .equals(searchScheme.className())) {
                shell.optionsEditor().applyOptionString(searchOptions == null ? "" : searchOptions);
            }
        });
    }

    private DatasetSession registerSessionOnFx(DatasetSummary summary) {
        DocumentTab tab = shell.documentTabs().open(summary.displayName(), false);
        DatasetSession session = new DatasetSession(summary, tab);
        tab.setUserData(session);
        sessions.add(session);
        shell.documentTabs().activeTabProperty().set(tab);
        return session;
    }

    private void onActiveTabChanged(DocumentTab newTab) {
        editingSearchOptions = false;
        if (newTab != null && newTab.userData() instanceof DatasetSession session) {
            this.activeSession = session;
            datasetsSideView.setSessions(sessions, session);

            ExplorerTask task = session.activeTask();
            syncingToolbar = true;
            try {
                if (shell.segmentedBar().activeTask() != task) {
                    shell.segmentedBar().activeTaskProperty().set(task);
                }
                syncSchemePickerAndToolbarForSession(session, task);
            } finally {
                syncingToolbar = false;
            }

            TaskView view = taskViews.get(task);
            if (view != null) {
                view.bindSession(session);
                if (task == ExplorerTask.SELECT_ATTRIBUTES) {
                    selectAttributesView.onEvaluatorSchemeChanged(
                            session.schemeFor(ExplorerTask.SELECT_ATTRIBUTES));
                }
                shell.setTaskView(view.region());
            } else {
                shell.setTaskView(null);
            }
            shell.refreshStatusBarDataset();
            return;
        }

        if (newTab == null) {
            this.activeSession = null;
            shell.setTaskView(null);
            shell.setToolbarShown(true);
            datasetsSideView.setSessions(sessions, null);
            shell.toolbar().schemePicker().setSchemes(OptionCatalog.allSchemes());
            for (TaskView view : taskViews.values()) {
                view.bindSession(null);
            }
            shell.refreshStatusBarDataset();
            return;
        }

        // A HostedPanel opened as a document tab owns the viewport without discarding dataset sessions.
        this.activeSession = null;
        shell.setTaskView(null);
        shell.setToolbarShown(true);
        datasetsSideView.setSessions(sessions, null);
        shell.refreshStatusBarDataset();
    }

    private void onTaskChanged(ExplorerTask newTask) {
        if (activeSession == null) {
            return;
        }
        editingSearchOptions = false;
        activeSession.setActiveTask(newTask);
        // Visualize runs no scheme, so the scheme toolbar (and its Apply) would only show the
        // previous task's scheme and invite a meaningless run.
        shell.setToolbarShown(!schemesForTask(newTask).isEmpty());
        syncingToolbar = true;
        try {
            syncSchemePickerAndToolbarForSession(activeSession, newTask);
        } finally {
            syncingToolbar = false;
        }

        TaskView view = taskViews.get(newTask);
        if (view != null) {
            view.bindSession(activeSession);
            if (newTask == ExplorerTask.SELECT_ATTRIBUTES) {
                selectAttributesView.onEvaluatorSchemeChanged(
                        activeSession.schemeFor(ExplorerTask.SELECT_ATTRIBUTES));
            }
            shell.setTaskView(view.region());
        } else {
            shell.setTaskView(null);
        }
    }

    private void syncSchemePickerAndToolbarForSession(DatasetSession session, ExplorerTask task) {
        List<SchemeDescriptor> categorySchemes = schemesForTask(task);
        shell.toolbar().schemePicker().setSchemes(categorySchemes);

        SchemeDescriptor targetScheme = session.schemeFor(task);
        String targetOptions = session.optionStringFor(task);
        if (targetScheme == null && !categorySchemes.isEmpty()) {
            targetScheme = categorySchemes.getFirst();
            targetOptions = new OptionsModel(targetScheme).toOptionString();
            session.setSchemeAndOptions(task, targetScheme, targetOptions);
        }
        if (targetScheme != null) {
            if (!targetScheme.equals(shell.toolbar().scheme())) {
                shell.toolbar().schemeProperty().set(targetScheme);
            } else {
                shell.optionsEditor().setScheme(targetScheme);
            }
            String currentOptions = shell.toolbar().optionField().getText();
            if (!Objects.equals(targetOptions, currentOptions)) {
                Optional<String> err = shell.optionsEditor().applyOptionString(targetOptions);
                if (err.isPresent()) {
                    shell.toolbar().optionField().setText(targetOptions);
                }
            }
        }
    }

    private String commitToolbarOptions(SchemeDescriptor scheme) {
        String rawText = shell.toolbar().optionField().getText();
        String normalized = rawText == null ? "" : rawText;
        if (scheme != null && editingSearchOptions) {
            OptionsModel evalModel = new OptionsModel(scheme);
            OptionApplyResult applyResult = evalModel.applyOptionStringDetailed(normalized);
            if (applyResult.error().isPresent()) {
                shell.toolbar().setCliError(applyResult.error().get());
                return null;
            }
            shell.toolbar().setCliError("");
            String effective = applyResult.effectiveOptionString();
            if (!effective.equals(shell.toolbar().optionField().getText())) {
                syncingToolbar = true;
                try {
                    shell.toolbar().optionField().setText(effective);
                } finally {
                    syncingToolbar = false;
                }
            }
            return effective;
        }
        if (scheme != null
                && shell.optionsEditor().model().scheme().className().equals(scheme.className())) {
            Optional<String> err = shell.optionsEditor().applyOptionString(normalized);
            if (err.isPresent()) {
                return null;
            }
            return shell.optionsEditor().optionStringProperty().get();
        }
        return normalized;
    }

    private void openSearchOptionsEditor(
            SchemeDescriptor searchScheme, String currentSearchOptions) {
        if (disposed || searchScheme == null) {
            return;
        }
        if (activeSession != null && activeSession.activeTask() == ExplorerTask.SELECT_ATTRIBUTES) {
            if (!editingSearchOptions) {
                String currentEvalText = shell.toolbar().optionField().getText();
                activeSession.setSchemeAndOptions(
                        ExplorerTask.SELECT_ATTRIBUTES,
                        shell.toolbar().scheme(),
                        currentEvalText == null ? "" : currentEvalText);
            }
            activeSession.setSecondarySchemeAndOptions(
                    ExplorerTask.SELECT_ATTRIBUTES,
                    searchScheme,
                    currentSearchOptions == null ? "" : currentSearchOptions);
        }

        syncingToolbar = true;
        editingSearchOptions = true;
        try {
            shell.optionsEditor().setScheme(searchScheme);
            String targetCli = currentSearchOptions == null ? "" : currentSearchOptions.trim();
            Optional<String> err = shell.optionsEditor().applyOptionString(targetCli);
            if (err.isEmpty()) {
                selectAttributesView.updateSearchOptions(
                        shell.optionsEditor().optionStringProperty().get());
            }
            restoreToolbarPrimaryDisplay();
        } finally {
            syncingToolbar = false;
        }
        shell.openOptionsEditor();
    }

    private void restoreOptionsEditorToPrimaryScheme() {
        if (!editingSearchOptions) {
            return;
        }
        editingSearchOptions = false;
        SchemeDescriptor primaryScheme = shell.toolbar().scheme();
        if (primaryScheme == null) {
            return;
        }
        String primaryOptions = activeSession != null
                ? activeSession.optionStringFor(activeSession.activeTask())
                : shell.toolbar().optionField().getText();
        syncingToolbar = true;
        try {
            shell.optionsEditor().setScheme(primaryScheme);
            if (primaryOptions != null && !primaryOptions.isBlank()) {
                Optional<String> err = shell.optionsEditor().applyOptionString(primaryOptions);
                if (err.isPresent()) {
                    shell.toolbar().optionField().setText(primaryOptions);
                }
            } else {
                shell.toolbar().optionField().setText("");
            }
        } finally {
            syncingToolbar = false;
        }
    }

    private void restoreToolbarPrimaryDisplay() {
        String evalOptions = activeSession != null
                ? activeSession.optionStringFor(activeSession.activeTask())
                : "";
        boolean prevSync = syncingToolbar;
        syncingToolbar = true;
        try {
            if (!Objects.equals(evalOptions, shell.toolbar().optionField().getText())) {
                shell.toolbar().optionField().setText(evalOptions);
            }
            shell.toolbar().setCliError("");
            shell.toolbar().setCliWarning("");
        } finally {
            syncingToolbar = prevSync;
        }
    }

    private void applyFilterOnSession(
            DatasetSession targetSession, SchemeDescriptor scheme, String optionString) {
        shell.toolbar().runningProperty().set(true);
        shell.statusBar().activityTextProperty().set(
                Strings.format("statusBar.filtering", scheme.displayName()));

        engine.applyFilter(targetSession.datasetId(), scheme.className(), optionString)
                .whenComplete((updated, error) -> Platform.runLater(() -> {
                    shell.toolbar().runningProperty().set(false);
                    if (error != null) {
                        Throwable cause = unwrap(error);
                        shell.toolbar().setCliError(cleanMessage(cause));
                        shell.statusBar().activityTextProperty().set(Strings.get("statusBar.ready"));
                        return;
                    }
                    shell.toolbar().setCliError("");
                    onDatasetMutated(targetSession, updated);
                    shell.statusBar().activityTextProperty().set(Strings.get("statusBar.ready"));
                    shell.undoToast().show(
                            Strings.format("toast.filterApplied", scheme.displayName()),
                            () -> undoDatasetMutation(targetSession));
                }));
    }

    private void removeAttributesOnActiveSession(int[] indices) {
        if (disposed || activeSession == null || indices == null || indices.length == 0
                || shell.toolbar().isRunning()) {
            return;
        }
        DatasetSession targetSession = activeSession;
        shell.toolbar().runningProperty().set(true);
        shell.statusBar().activityTextProperty().set(Strings.get("statusBar.removingAttributes"));

        engine.removeAttributes(targetSession.datasetId(), indices)
                .whenComplete((updated, error) -> Platform.runLater(() -> {
                    shell.toolbar().runningProperty().set(false);
                    if (error != null) {
                        Throwable cause = unwrap(error);
                        shell.toolbar().setCliError(cleanMessage(cause));
                        shell.statusBar().activityTextProperty().set(Strings.get("statusBar.ready"));
                        return;
                    }
                    shell.toolbar().setCliError("");
                    onDatasetMutated(targetSession, updated);
                    shell.statusBar().activityTextProperty().set(Strings.get("statusBar.ready"));
                    shell.undoToast().show(
                            Strings.format("toast.attributesRemoved", Integer.toString(indices.length)),
                            () -> undoDatasetMutation(targetSession));
                }));
    }

    private void undoDatasetMutation(DatasetSession targetSession) {
        if (disposed) {
            return;
        }
        Optional<DatasetSummary> restored = engine.undoDatasetChange(targetSession.datasetId());
        if (restored.isPresent()) {
            onDatasetMutated(targetSession, restored.get());
            shell.statusBar().activityTextProperty().set(Strings.get("statusBar.ready"));
        }
    }

    private void onDatasetMutated(DatasetSession session, DatasetSummary updated) {
        session.setSummary(updated);
        boolean modified = engine.canUndo(session.datasetId())
                || !updated.fingerprint().equals(session.initialFingerprint());
        session.tab().unsavedProperty().set(modified);
        datasetsSideView.setSessions(sessions, activeSession);
        if (session == activeSession) {
            shell.refreshStatusBarDataset();
            for (TaskView view : taskViews.values()) {
                view.onDatasetUpdated(updated);
            }
        }
    }

    private void handleRunCompleted(
            RunHandle handle,
            DatasetSession runSession,
            ExplorerTask task,
            TaskView view,
            RunResult result,
            Throwable error) {
        if (activeRunHandle == handle) {
            activeRunHandle = null;
        }
        shell.toolbar().runningProperty().set(false);

        if (result != null) {
            runSession.setLastResult(task, result);
            if (activeSession == runSession) {
                view.onRunCompleted(result);
            }
            if (result.status() == RunStatus.COMPLETED) {
                shell.statusBar().activityTextProperty().set(Strings.get("statusBar.ready"));
            } else if (result.status() == RunStatus.CANCELLED) {
                shell.statusBar().activityTextProperty().set(Strings.get("statusBar.cancelled"));
            } else {
                shell.statusBar().activityTextProperty().set(Strings.get("statusBar.failed"));
            }
            if (!result.verbatimOutput().isBlank()) {
                String schemeLabel = result.schemeDisplayName().isBlank()
                        ? result.schemeClassName()
                        : result.schemeDisplayName();
                String optionSummary = result.canonicalOptionString();
                if (!result.secondarySchemeClassName().isBlank()) {
                    schemeLabel = schemeLabel + " + "
                            + resolveSchemeDisplayName(result.secondarySchemeClassName());
                    if (!result.secondaryCanonicalOptionString().isBlank()) {
                        optionSummary = optionSummary.isBlank()
                                ? result.secondaryCanonicalOptionString()
                                : optionSummary + " | " + result.secondaryCanonicalOptionString();
                    }
                }
                String timeText = RUN_TIME_FORMAT.format(result.startedAt());
                shell.bottomPanel().addRunBlock(new RunBlockView(
                        result.datasetName(),
                        schemeLabel,
                        optionSummary,
                        timeText,
                        result.verbatimOutput()));
                shell.bottomPanel().openProperty().set(true);
            }
            if (onRunCompletedListener != null) {
                onRunCompletedListener.accept(result);
            }
            return;
        }

        if (error != null) {
            shell.statusBar().activityTextProperty().set(Strings.get("statusBar.failed"));
        } else {
            shell.statusBar().activityTextProperty().set(Strings.get("statusBar.ready"));
        }
    }

    private void promptAndOpenDataset() {
        fileChooser.get().ifPresent(this::openDataset);
    }

    private void selectSession(DatasetSession session) {
        if (session != null && shell.documentTabs().tabs().contains(session.tab())) {
            shell.documentTabs().activeTabProperty().set(session.tab());
        }
    }

    private void insertSessionInTabOrder(DatasetSession session, DocumentTab tab) {
        sessions.remove(session);
        List<DocumentTab> tabs = shell.documentTabs().tabs();
        int tabPos = tabs.indexOf(tab);
        int insertIndex = 0;
        for (DatasetSession existing : sessions) {
            int existingPos = tabs.indexOf(existing.tab());
            if (existingPos >= 0 && existingPos < tabPos) {
                insertIndex++;
            }
        }
        sessions.add(insertIndex, session);
    }

    private static List<SchemeDescriptor> schemesForTask(ExplorerTask task) {
        return switch (task) {
            case PREPROCESS -> OptionCatalog.schemesFor(SchemeCategory.FILTER);
            case CLASSIFY -> OptionCatalog.schemesFor(SchemeCategory.CLASSIFIER);
            case CLUSTER -> OptionCatalog.schemesFor(SchemeCategory.CLUSTERER);
            case ASSOCIATE -> OptionCatalog.schemesFor(SchemeCategory.ASSOCIATOR);
            case SELECT_ATTRIBUTES -> OptionCatalog.schemesFor(SchemeCategory.ATTRIBUTE_EVALUATOR);
            case VISUALIZE -> List.of();
        };
    }

    private static SchemeDescriptor defaultSchemeForTask(ExplorerTask task) {
        return switch (task) {
            case PREPROCESS -> OptionCatalog.defaultSchemeFor(SchemeCategory.FILTER);
            case CLASSIFY -> OptionCatalog.defaultSchemeFor(SchemeCategory.CLASSIFIER);
            case CLUSTER -> OptionCatalog.defaultSchemeFor(SchemeCategory.CLUSTERER);
            case ASSOCIATE -> OptionCatalog.defaultSchemeFor(SchemeCategory.ASSOCIATOR);
            case SELECT_ATTRIBUTES -> OptionCatalog.defaultSchemeFor(SchemeCategory.ATTRIBUTE_EVALUATOR);
            case VISUALIZE -> null;
        };
    }

    private static void sanitizeSessionSchemes(DatasetSession session) {
        for (ExplorerTask task : ExplorerTask.values()) {
            List<SchemeDescriptor> valid = schemesForTask(task);
            if (valid.isEmpty()) {
                continue;
            }
            SchemeDescriptor current = session.schemeFor(task);
            if (current != null && !containsClass(valid, current.className())) {
                SchemeDescriptor fallback = defaultSchemeForTask(task);
                session.setSchemeAndOptions(
                        task, fallback, new OptionsModel(fallback).toOptionString());
            }
        }
        List<SchemeDescriptor> validSearches = OptionCatalog.schemesFor(SchemeCategory.ATTRIBUTE_SEARCH);
        SchemeDescriptor secondary = session.secondarySchemeFor(ExplorerTask.SELECT_ATTRIBUTES);
        if (secondary != null && !containsClass(validSearches, secondary.className())) {
            SchemeDescriptor fallbackSearch =
                    OptionCatalog.defaultSchemeFor(SchemeCategory.ATTRIBUTE_SEARCH);
            session.setSecondarySchemeAndOptions(
                    ExplorerTask.SELECT_ATTRIBUTES,
                    fallbackSearch,
                    new OptionsModel(fallbackSearch).toOptionString());
        }
    }

    private static boolean isSchemeAvailable(String className, List<SchemeDescriptor> allSchemes) {
        if (containsClass(allSchemes, className)) {
            return true;
        }
        for (SchemeCategory category : SchemeCategory.values()) {
            if (containsClass(OptionCatalog.schemesFor(category), className)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsClass(List<SchemeDescriptor> list, String className) {
        for (SchemeDescriptor descriptor : list) {
            if (descriptor.className().equals(className)) {
                return true;
            }
        }
        return false;
    }

    private static void runOnFx(Runnable action) {
        if (Platform.isFxApplicationThread()) {
            action.run();
        } else {
            Platform.runLater(action);
        }
    }

    private static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static String cleanMessage(Throwable error) {
        String msg = error.getMessage();
        return msg == null || msg.isBlank() ? error.getClass().getSimpleName() : msg.trim();
    }

    private static String resolveSchemeDisplayName(String className) {
        try {
            return OptionCatalog.describe(className).displayName();
        } catch (RuntimeException ignored) {
            int dot = className.lastIndexOf('.');
            return dot >= 0 && dot + 1 < className.length()
                    ? className.substring(dot + 1)
                    : className;
        }
    }
}
