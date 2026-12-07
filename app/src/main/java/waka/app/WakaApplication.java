package waka.app;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import waka.app.about.AboutView;
import waka.app.options.OptionsEditor;
import waka.app.packages.PackageDetailView;
import waka.app.packages.PackagesSideView;
import waka.app.runs.RunComparisonView;
import waka.app.runs.RunsSideView;
import waka.app.settings.SettingsView;
import waka.app.shell.BottomPanelProvider;
import waka.app.shell.HostedPanel;
import waka.app.shell.RailMode;
import waka.app.shell.RailSide;
import waka.app.shell.RunBlockView;
import waka.app.shell.ShellFrame;
import waka.app.workspace.DatasetSession;
import waka.app.workspace.WorkspaceController;
import waka.core.AppMetadata;
import waka.core.WakaPaths;
import waka.core.commands.CommandDescriptor;
import waka.core.commands.CommandRegistry;
import waka.core.engine.DefaultWekaEngine;
import waka.core.engine.RunResult;
import waka.core.engine.RunStatus;
import waka.core.engine.WekaEngine;
import waka.core.history.RunComparison;
import waka.core.history.RunHistoryStore;
import waka.core.history.RunRecord;
import waka.core.i18n.Strings;
import waka.core.keymap.Keymap;
import waka.core.packages.PackageEvent;
import waka.core.packages.PackageInfo;
import waka.core.packages.PackageService;
import waka.core.packages.WekaPackageService;
import waka.core.settings.AppSettings;
import waka.core.settings.SettingsStore;
import waka.core.update.UpdateChecker;
import waka.core.update.UpdateInfo;

/**
 * The application. One window, one {@link StageStyle#UNIFIED} stage, the native Windows caption
 * kept and recoloured.
 *
 * <p>UNIFIED rather than a custom-drawn header: {@code GlassScene.getClearColor()} returns an
 * opaque white for every stage style except TRANSPARENT and UNIFIED, and TRANSPARENT forces
 * JavaFX's slow uploading painter unconditionally. So translucency and a custom header are
 * mutually exclusive until JavaFX 28, so translucency wins and the custom title bar waits until
 * then.
 *
 * <p>The root is {@link ShellFrame}: the shell regions arranged, sized, and filled one at a time.
 * What this class still owns is the window itself - the stage style, the material, the theme, and
 * where the window is allowed to appear - and it owns the {@code waka-root} style class, because
 * that is the contract {@code waka.css} uses to decide whether the root paints the opaque base or
 * lets the Mica backdrop through.
 *
 * <p>The shell contains no text at all, which is deliberate: every visible string must come from
 * the language pack from the very first screen.
 */
public final class WakaApplication extends Application {

    /**
     * The window title, and also how {@link MicaWindow} finds the native window handle, so
     * nothing else on the desktop may be using it.
     */
    public static final String WINDOW_TITLE = "Waka";

    /**
     * Where the window goes when it must not be seen. The person at the keyboard studies on this
     * machine while this application is built, so every automated run parks the window off the
     * desktop and bringing it onto the screen requires explicit user permission in that session.
     *
     * <p>Note what this costs, because it will be measured later: a JavaFX window parked here is
     * throttled by the window manager - S00 measured 16.35ms visible against 31.64ms hidden for
     * identical work. Frame times taken from a hidden window are junk, so any S03
     * measurement has to stop and ask for the screen instead of quietly measuring nothing.
     */
    public static final double OFFSCREEN_X = -4000;
    public static final double OFFSCREEN_Y = -4000;

    /** Set by {@code -Dwaka.visible=true}, and by nothing else. */
    static final String VISIBLE_PROPERTY = "waka.visible";

    /**
     * Set by {@code -Dwaka.mica=false} to start with the opaque theme. A real setting with a
     * stored value arrives later in S01; this exists so the requirement that the app
     * must look finished with Mica off can be looked at now.
     */
    static final String MICA_PROPERTY = "waka.mica";

    private static final double INITIAL_WIDTH = 1280;
    private static final double INITIAL_HEIGHT = 800;
    private static final DateTimeFormatter RUN_TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final ThemeService theme = new ThemeService();
    private final BooleanProperty micaEnabled = new SimpleBooleanProperty(this, "micaEnabled", true);
    private final BooleanProperty checkForUpdates = new SimpleBooleanProperty(
            this, "checkForUpdates", AppSettings.DEFAULT_CHECK_FOR_UPDATES);
    private final ShellFrame shell = new ShellFrame();
    private final CommandRegistry commands = new CommandRegistry();
    private Keymap keymap = Keymap.loadDefaults();
    private final KeymapDispatcher keymapDispatcher = new KeymapDispatcher(this::keymap, commands);

    private Stage stage;
    private Region root;
    private MicaWindow.Report lastMaterialReport;
    private SettingsStore settingsStore;
    private SettingsView settingsView;
    private AboutView aboutView;
    private RunHistoryStore runHistoryStore;
    private RunsSideView runsSideView;
    private RunComparisonView runComparisonView;
    private PackageService packageService;
    private PackagesSideView packagesSideView;
    private PackageDetailView packageDetailView;
    private AutoCloseable packageLogSinkHandle;
    private AutoCloseable packageEventHandle;
    private WekaEngine engine;
    private WorkspaceController workspace;
    private String configuredAccent = AppSettings.DEFAULT_ACCENT;
    private boolean loadingSettings;
    private volatile boolean stopped;
    private Consumer<String> externalUrlOpener = url -> getHostServices().showDocument(url);
    private UpdateChecker updateChecker;

    public static void main(String[] arguments) {
        launch(WakaApplication.class, arguments);
    }

    /**
     * Whether this run is allowed to put a window on the visible screen. False unless
     * {@code -Dwaka.visible=true} was passed, which is the default that matters: a test run, a
     * build on this machine and a forgotten flag all land on "stay off the desktop".
     */
    public static boolean isVisibleRunAllowed() {
        return Boolean.getBoolean(VISIBLE_PROPERTY);
    }

    @Override
    public void start(Stage stage) {
        this.stopped = false;
        this.stage = stage;
        Path configDir = WakaPaths.configDir();
        loadAndApplySettings(configDir);

        stage.initStyle(StageStyle.UNIFIED);
        stage.setTitle(WINDOW_TITLE);

        // The material contract, not the shell's business: waka.css keys the opaque-base and
        // let-the-backdrop-through rules on .waka-root, and this class is what decides the
        // material, so this class is what puts the class on the node.
        root = shell.region();
        root.getStyleClass().add("waka-root");

        Scene scene = new Scene(root, INITIAL_WIDTH, INITIAL_HEIGHT);

        // Transparent at the scene level in both materials. Whether the window ends up showing
        // the Mica backdrop or an opaque fill is decided by waka.css, so that all colour
        // values live in exactly one file.
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(stylesheet());

        settingsView = new SettingsView(
                theme,
                shell.railSideProperty(),
                micaEnabled,
                shell.bottomPanel().panelHeightProperty(),
                configDir,
                configuredAccent);
        settingsView.bindCheckForUpdates(checkForUpdates);
        shell.registerSettingsPanel(settingsView.hostedPanel());
        shell.hostedPanels().bindAppearance(stylesheet(), theme.darkProperty(), stage);

        aboutView = new AboutView(WakaPaths.audioDir(), this::openExternalUrl);
        aboutView.setOnCheckForUpdates(() -> runUpdateCheck(true));
        shell.registerAboutPanel(aboutView.hostedPanel());
        shell.statusBar().setOnVersionClicked(shell::openAbout);
        settingsView.setOnOpenAbout(shell::openAbout);

        packageService = new WekaPackageService();
        settingsView.setPackageEnvironment(packageService.environmentInfo());

        engine = new DefaultWekaEngine();
        workspace = new WorkspaceController(
                shell, engine, theme.darkProperty(), this::chooseDatasetFile);

        packageDetailView = new PackageDetailView(
                packageService,
                this::handlePackageMutated,
                this::updateStatusActivity,
                this::showPackageUndoToast);
        packagesSideView = new PackagesSideView(
                packageService,
                this::openPackageDetail,
                this::choosePackageArchiveFile,
                this::handleArchiveInstalled,
                this::updateStatusActivity);
        shell.sidePanel().setModeContent(RailMode.PACKAGES, packagesSideView.region());
        packageEventHandle = packageService.addEventListener(this::handlePackageEvent);
        packageService.loadInstalledPackages().whenComplete((ignored, error) -> {
            if (stopped) {
                return;
            }
            attachPackageLogSink();
            if (error != null && !(unwrap(error) instanceof CancellationException)) {
                shell.bottomPanel().packageLogView().appendLine(cleanMessage(unwrap(error)));
            }
            Platform.runLater(() -> {
                if (stopped) {
                    return;
                }
                packagesSideView.refreshPackages();
                packageDetailView.refreshIfShowing();
                syncWorkspaceAfterPackageMutation();
            });
        });

        runHistoryStore = new RunHistoryStore(configDir);
        runComparisonView = new RunComparisonView();
        runsSideView = new RunsSideView(
                runHistoryStore,
                this::inspectRunRecord,
                this::compareRunRecords,
                this::handleRunDeletedForUndo);
        shell.sidePanel().setModeContent(RailMode.RUNS, runsSideView.region());
        workspace.setOnRunCompleted(this::handleRunCompleted);

        registerCommands();
        reloadKeymap(configDir);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (shell.commandPalette().handleKeyPressed(event)) {
                event.consume();
                return;
            }
            if (shell.toolbar().schemePicker().handleKeyPressed(event)) {
                event.consume();
                return;
            }
            keymapDispatcher.handle(event);
        });

        stage.setScene(scene);
        placeWindow(stage);

        // The appearance has to be re-applied, not just set: the theme can change while the
        // application runs, either because the user picked a mode or because Windows changed
        // underneath an AUTO mode.
        theme.darkProperty().addListener((property, wasDark, isDark) -> refreshAppearance(stage, root));
        micaEnabled.addListener((property, wasEnabled, isEnabled) -> refreshAppearance(stage, root));
        attachSettingsAutoSave();

        // Before show(), not after. show() is when JavaFX first applies the stylesheet, and a
        // root with no theme class on it has no -waka-* tokens defined: every rule that refers
        // to one fails with "String cannot be cast to Paint", is logged as a warning and
        // swallowed, and the window is painted once with nothing styled. Doing it here means the
        // first frame is already correct.
        applyStylesheet(dark());

        stage.show();

        // Only now does a native window handle exist. Everything before show() can only fail.
        applyWindowMaterial(stage);
        theme.followWindowsWhileFocused(stage);
        if (checkForUpdates.get() && UpdateChecker.isEnabledBySystemProperty()) {
            triggerUpdateCheck();
        }
    }

    @Override
    public void stop() {
        stopped = true;
        shell.toolbar().schemePicker().hide();
        shell.hostedPanels().closeAllPopouts();
        shell.statusBar().stopHeapPolling();
        shell.undoToast().dismiss();
        shell.bottomPanel().terminalView().shutdown();
        closeQuietly(packageEventHandle);
        closeQuietly(packageLogSinkHandle);
        if (aboutView != null) {
            aboutView.dispose();
        }
        if (packageDetailView != null) {
            packageDetailView.dispose();
        }
        if (packageService != null) {
            packageService.close();
        }
        if (workspace != null) {
            workspace.shutdown();
        } else if (engine != null) {
            engine.close();
        }
    }

    /** The registry of commands available to the command palette and keymap. */
    public CommandRegistry commands() {
        return commands;
    }

    /** The active keymap loaded from the bundled defaults and user overrides. */
    public Keymap keymap() {
        return keymap;
    }

    /** Loads keybindings from {@code configDir} and updates the command palette badges. */
    public void reloadKeymap(Path configDir) {
        Objects.requireNonNull(configDir, "configDir");
        this.keymap = Keymap.load(configDir);
        shell.commandPalette().bind(commands, keymap);
    }

    /** Auto, light or dark, and whether Mica is on. The Settings screen binds here. */
    public ThemeService themeService() {
        return theme;
    }

    public BooleanProperty micaEnabledProperty() {
        return micaEnabled;
    }

    /** Whether startup checks GitHub Releases for a newer Waka version. */
    public BooleanProperty checkForUpdatesProperty() {
        return checkForUpdates;
    }

    /** Overrides the {@link UpdateChecker} used for release checks (intended for stub testing). */
    public void setUpdateChecker(UpdateChecker checker) {
        this.updateChecker = Objects.requireNonNull(checker, "checker");
    }

    /** Runs an asynchronous update check and updates {@link #aboutView()} and {@link StatusBar}. */
    public CompletableFuture<Optional<UpdateInfo>> triggerUpdateCheck() {
        return runUpdateCheck(false);
    }

    /** The one window. Null until {@link #start(Stage)} has run. */
    public Stage stage() {
        return stage;
    }

    /** The scene root, which carries the theme and material style classes. */
    public Region root() {
        return root;
    }

    /** The shell regions. */
    public ShellFrame shell() {
        return shell;
    }

    /** The settings store backing {@code settings.json} for this run. */
    public SettingsStore settingsStore() {
        return settingsStore;
    }

    /** The Settings view hosted inside {@link ShellFrame#hostedPanels()}. */
    public SettingsView settingsView() {
        return settingsView;
    }

    /** The non-modal About view hosted inside {@link ShellFrame#hostedPanels()}. */
    public AboutView aboutView() {
        return aboutView;
    }

    /** Overrides how external URLs (GitHub, Weka homepage, official video) are opened. */
    public void setExternalUrlOpener(Consumer<String> opener) {
        this.externalUrlOpener = Objects.requireNonNull(opener, "opener");
    }

    /** The non-modal scheme options editor hosted inside {@link ShellFrame#hostedPanels()}. */
    public OptionsEditor optionsEditor() {
        return shell.optionsEditor();
    }

    /** Opens a dataset file asynchronously into a new workspace tab and returns its session. */
    public CompletableFuture<DatasetSession> openDataset(Path file) {
        if (workspace == null) {
            return CompletableFuture.failedFuture(
                    new IllegalStateException("Workspace is not initialized yet"));
        }
        return workspace.openDataset(file);
    }

    /** Coordinates open dataset sessions, Explorer task views, and engine runs. */
    public WorkspaceController workspace() {
        return workspace;
    }

    /** The UI-free Weka execution engine backing workspace operations. */
    public WekaEngine engine() {
        return engine;
    }

    /** Persistent run history store backed by {@code history/index.json} and output files. */
    public RunHistoryStore runHistoryStore() {
        return runHistoryStore;
    }

    /** Side panel view listing saved runs with filtering, comparison, and non-modal Undo delete. */
    public RunsSideView runsSideView() {
        return runsSideView;
    }

    /** Side-by-side run comparison view hosted inside {@link ShellFrame#hostedPanels()}. */
    public RunComparisonView runComparisonView() {
        return runComparisonView;
    }

    /** UI-free Weka package manager service backing {@link #packagesSideView()}. */
    public PackageService packageService() {
        return packageService;
    }

    /** Side panel view listing Weka packages with filtering and archive installation. */
    public PackagesSideView packagesSideView() {
        return packagesSideView;
    }

    /** Non-modal package details, version pinning, and dependency preview hosted panel. */
    public PackageDetailView packageDetailView() {
        return packageDetailView;
    }

    /**
     * What the window manager answered the last time the material was applied. Null before the
     * window is shown. Kept because "Mica is not showing" has four possible causes, and a
     * recorded HRESULT is the difference between reading one number and guessing for an hour.
     */
    public MicaWindow.Report lastMaterialReport() {
        return lastMaterialReport;
    }

    /**
     * Put the AtlantaFX base theme, this application's own stylesheet, the root's style classes
     * and the native window material into agreement. Called on every change rather than on
     * startup only, because all four have to move together: a dark palette under a light caption
     * is the kind of half-applied theme that looks like a bug in the window manager.
     */
    private void refreshAppearance(Stage stage, Region root) {
        applyStylesheet(theme.isDark());
        if (stage.isShowing()) {
            applyWindowMaterial(stage);
        }
    }

    /**
     * The half that can run before the window exists: which AtlantaFX theme is underneath, and
     * which palette {@code waka.css} should pick.
     */
    private void applyStylesheet(boolean dark) {
        // AtlantaFX arrives as the user-agent stylesheet, which JavaFX ranks below every scene
        // stylesheet. That is what lets waka.css override the whole -color-* palette without
        // fighting specificity. Primer is the most neutral of the seven themes AtlantaFX ships,
        // and every graded colour and radius is overridden anyway.
        Application.setUserAgentStylesheet(dark
                ? new PrimerDark().getUserAgentStylesheet()
                : new PrimerLight().getUserAgentStylesheet());

        root.getStyleClass().removeAll("theme-dark", "theme-light", "mica-on", "mica-off");
        root.getStyleClass().addAll(dark ? "theme-dark" : "theme-light",
                micaEnabled.get() ? "mica-on" : "mica-off");
    }

    /** The half that needs a native window handle, so it can only run after {@code show()}. */
    private void applyWindowMaterial(Stage stage) {
        lastMaterialReport = MicaWindow.apply(stage, WINDOW_TITLE, theme.isDark(), micaEnabled.get());
        applyMaterialFallbackIfUnsupported(lastMaterialReport);
        if (!lastMaterialReport.everyCallSucceeded()) {
            // Not fatal: a window with no backdrop is still a usable window, and on a Windows 10
            // machine this is the expected answer rather than a failure.
            System.out.println(lastMaterialReport.describe());
        }
    }

    /**
     * Switches the root from {@code .mica-on} to opaque {@code .mica-off} surfaces when DWM rejects
     * {@code DWMWA_SYSTEMBACKDROP_TYPE} (for example on Windows 10), leaving {@link #micaEnabled}
     * intact in settings and leaving Windows 11 ({@code backdropResult == 0}) untouched.
     */
    void applyMaterialFallbackIfUnsupported(MicaWindow.Report report) {
        if (root != null && report != null && report.micaRequested() && report.backdropResult() != 0) {
            root.getStyleClass().removeAll("mica-on", "mica-off");
            root.getStyleClass().add("mica-off");
        }
    }

    private boolean dark() {
        return theme.isDark();
    }

    /**
     * Centre the window, or park it off the desktop when this run is not allowed to be seen.
     * Centring is done by hand because the window is positioned before {@code show()}, and a
     * stage that has never been shown has no width to centre.
     */
    private static void placeWindow(Stage stage) {
        if (!isVisibleRunAllowed()) {
            stage.setX(OFFSCREEN_X);
            stage.setY(OFFSCREEN_Y);
            return;
        }
        Rectangle2D visible = Screen.getPrimary().getVisualBounds();
        stage.setX(visible.getMinX() + (visible.getWidth() - INITIAL_WIDTH) / 2);
        stage.setY(visible.getMinY() + (visible.getHeight() - INITIAL_HEIGHT) / 2);
    }

    private void registerCommands() {
        commands.register(
                new CommandDescriptor(
                        "view.toggleSidePanel",
                        "command.category.view",
                        "command.view.toggleSidePanel"),
                () -> shell.sidePanel().toggle());
        commands.register(
                new CommandDescriptor(
                        "view.toggleBottomPanel",
                        "command.category.view",
                        "command.view.toggleBottomPanel"),
                () -> shell.bottomPanel().toggle());
        commands.register(
                new CommandDescriptor(
                        "view.commandPalette",
                        "command.category.view",
                        "command.view.commandPalette"),
                () -> {
                    if (shell.commandPalette().isOpen()) {
                        shell.commandPalette().close();
                    } else {
                        shell.commandPalette().open();
                    }
                });
        commands.register(
                new CommandDescriptor(
                        "view.toggleRailSide",
                        "command.category.view",
                        "command.view.toggleRailSide"),
                () -> shell.railSideProperty().set(shell.railSide().opposite()));
        commands.register(
                new CommandDescriptor(
                        "app.settings",
                        "command.category.app",
                        "command.app.settings"),
                () -> {
                    shell.rail().activeModeProperty().set(RailMode.SETTINGS);
                    shell.sidePanel().openProperty().set(true);
                    shell.openSettings();
                });
        commands.register(
                new CommandDescriptor(
                        "app.packages",
                        "command.category.app",
                        "command.app.packages"),
                () -> {
                    shell.rail().activeModeProperty().set(RailMode.PACKAGES);
                    shell.sidePanel().openProperty().set(true);
                });
        commands.register(
                new CommandDescriptor(
                        "app.about",
                        "command.category.app",
                        "command.app.about"),
                shell::openAbout);
        commands.register(
                new CommandDescriptor(
                        "app.checkUpdates",
                        "command.category.app",
                        "command.app.checkUpdates"),
                () -> {
                    shell.openAbout();
                    runUpdateCheck(true);
                });
    }

    private void loadAndApplySettings(Path configDir) {
        settingsStore = new SettingsStore(configDir);
        boolean hasSavedSettings = Files.exists(settingsStore.file());
        AppSettings loaded = settingsStore.load();
        configuredAccent = loaded.accent();

        loadingSettings = true;
        try {
            theme.setMode(parseThemeMode(loaded.theme()));
            boolean forceMicaOff = "false".equalsIgnoreCase(System.getProperty(MICA_PROPERTY));
            micaEnabled.set(!forceMicaOff && loaded.micaEnabled());
            checkForUpdates.set(loaded.checkForUpdates());
            shell.railSideProperty().set(parseRailSide(loaded.railSide()));
            shell.bottomPanel().panelHeightProperty().set(loaded.bottomPanelHeight());
            if (hasSavedSettings) {
                shell.sidePanel().openProperty().set(loaded.sidePanelOpen());
                shell.bottomPanel().openProperty().set(loaded.bottomPanelOpen());
            }
        } finally {
            loadingSettings = false;
        }
    }

    private void attachSettingsAutoSave() {
        theme.modeProperty().addListener((obs, oldVal, newVal) -> saveCurrentSettings());
        shell.railSideProperty().addListener((obs, oldVal, newVal) -> saveCurrentSettings());
        micaEnabled.addListener((obs, oldVal, newVal) -> saveCurrentSettings());
        checkForUpdates.addListener((obs, oldVal, newVal) -> saveCurrentSettings());
        shell.bottomPanel().panelHeightProperty().addListener((obs, oldVal, newVal) -> saveCurrentSettings());
        shell.sidePanel().openProperty().addListener((obs, oldVal, newVal) -> saveCurrentSettings());
        shell.bottomPanel().openProperty().addListener((obs, oldVal, newVal) -> saveCurrentSettings());
    }

    private void saveCurrentSettings() {
        if (settingsStore == null || loadingSettings) {
            return;
        }
        AppSettings snapshot = new AppSettings(
                theme.getMode().name(),
                configuredAccent,
                shell.railSide().name(),
                micaEnabled.get(),
                shell.sidePanel().isOpen(),
                shell.bottomPanel().isOpen(),
                Geometry.SIDE_PANEL_WIDTH,
                shell.bottomPanel().panelHeightProperty().get(),
                checkForUpdates.get());
        settingsStore.save(snapshot);
    }

    private static ThemeService.Mode parseThemeMode(String raw) {
        if (raw == null) {
            return ThemeService.Mode.AUTO;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "LIGHT" -> ThemeService.Mode.LIGHT;
            case "DARK" -> ThemeService.Mode.DARK;
            default -> ThemeService.Mode.AUTO;
        };
    }

    private static RailSide parseRailSide(String raw) {
        if (raw == null) {
            return RailSide.DEFAULT;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "LEFT" -> RailSide.LEFT;
            case "RIGHT" -> RailSide.RIGHT;
            default -> RailSide.DEFAULT;
        };
    }

    private Optional<Path> chooseDatasetFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(Strings.get("dialog.openDataset.title"));
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter(
                        Strings.get("dialog.openDataset.filterSupported"),
                        "*.arff", "*.csv", "*.arff.gz", "*.arff.bz2", "*.csv.gz", "*.csv.bz2"),
                new FileChooser.ExtensionFilter(
                        Strings.get("dialog.openDataset.filterAll"),
                        "*.*"));
        File chosen = chooser.showOpenDialog(stage);
        return Optional.ofNullable(chosen).map(File::toPath);
    }

    private Optional<Path> choosePackageArchiveFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(Strings.get("dialog.installPackage.title"));
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter(
                        Strings.get("dialog.installPackage.filterZip"),
                        "*.zip"),
                new FileChooser.ExtensionFilter(
                        Strings.get("dialog.openDataset.filterAll"),
                        "*.*"));
        File chosen = chooser.showOpenDialog(stage);
        return Optional.ofNullable(chosen).map(File::toPath);
    }

    private synchronized void attachPackageLogSink() {
        if (!stopped && packageLogSinkHandle == null && packageService != null) {
            packageLogSinkHandle = packageService.addLogSink(
                    shell.bottomPanel().packageLogView()::appendLine);
        }
    }

    private void handlePackageEvent(PackageEvent event) {
        if (stopped) {
            return;
        }
        Platform.runLater(() -> {
            if (stopped) {
                return;
            }
            if (packagesSideView != null) {
                packagesSideView.refreshPackages();
            }
            if (packageDetailView != null) {
                packageDetailView.refreshIfShowing();
            }
            syncWorkspaceAfterPackageMutation();
        });
    }

    private void openPackageDetail(PackageInfo pkg) {
        if (pkg == null || packageDetailView == null) {
            return;
        }
        packageDetailView.showPackage(pkg);
        shell.openHostedPanel(packageDetailView.hostedPanel());
    }

    private void handleArchiveInstalled(PackageInfo installed) {
        if (installed == null) {
            return;
        }
        if (packageDetailView != null) {
            packageDetailView.markInstalledFromArchive(installed.name());
            packageDetailView.showPackage(installed);
            shell.openHostedPanel(packageDetailView.hostedPanel());
        }
        syncWorkspaceAfterPackageMutation();
    }

    private void handlePackageMutated(PackageInfo updated) {
        if (packagesSideView != null) {
            packagesSideView.refreshPackages();
            if (updated != null) {
                packagesSideView.selectPackage(updated.name());
            }
        }
        syncWorkspaceAfterPackageMutation();
    }

    private void syncWorkspaceAfterPackageMutation() {
        if (workspace != null) {
            workspace.refreshSchemeCatalog();
        }
        if (settingsView != null && packageService != null) {
            settingsView.setPackageEnvironment(packageService.environmentInfo());
        }
    }

    private void showPackageUndoToast(String message, Runnable onUndo) {
        if (message != null && onUndo != null) {
            shell.undoToast().show(message, onUndo);
        }
    }

    private void updateStatusActivity(String text) {
        if (text != null) {
            shell.statusBar().activityTextProperty().set(text);
        }
    }

    private static void closeQuietly(AutoCloseable handle) {
        if (handle == null) {
            return;
        }
        try {
            handle.close();
        } catch (Exception ignored) {
            // Best-effort shutdown cleanup.
        }
    }

    private static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current != current.getCause()) {
            current = current.getCause();
        }
        return current;
    }

    private static String cleanMessage(Throwable error) {
        String msg = error.getMessage();
        return msg == null || msg.isBlank() ? error.getClass().getSimpleName() : msg.trim();
    }

    private void handleRunCompleted(RunResult result) {
        if (result != null && result.status() == RunStatus.COMPLETED) {
            runHistoryStore.save(result);
            runsSideView.refresh();
        }
    }

    private void inspectRunRecord(RunRecord record) {
        if (record == null) {
            return;
        }
        String verbatim = runHistoryStore.loadVerbatimOutput(record.runId());
        String body = verbatim.isBlank() ? record.evalSummary() : verbatim;
        if (body.isBlank()) {
            return;
        }
        String schemeLabel = record.schemeDisplayName().isBlank()
                ? record.schemeClassName()
                : record.schemeDisplayName();
        String timeText = RUN_TIME_FORMAT.format(record.startedAt());
        shell.bottomPanel().addRunBlock(new RunBlockView(
                record.datasetName(),
                schemeLabel,
                record.canonicalOptionString(),
                timeText,
                body));
        shell.bottomPanel().activeProviderProperty().set(BottomPanelProvider.WEKA_OUTPUT);
        shell.bottomPanel().openProperty().set(true);
    }

    private void compareRunRecords(RunRecord left, RunRecord right) {
        if (left == null || right == null) {
            return;
        }
        RunComparison comparison = runHistoryStore.compare(left.runId(), right.runId());
        runComparisonView.showComparison(comparison);
        openOrFocusHostedPanel(runComparisonView.hostedPanel());
    }

    private void openOrFocusHostedPanel(HostedPanel panel) {
        shell.openHostedPanel(panel);
    }

    private void handleRunDeletedForUndo(RunRecord deleted, String verbatimOutput) {
        if (deleted == null) {
            return;
        }
        String schemeLabel = deleted.schemeDisplayName().isBlank()
                ? deleted.schemeClassName()
                : deleted.schemeDisplayName();
        shell.undoToast().show(
                Strings.format("toast.runDeleted", schemeLabel),
                () -> {
                    runHistoryStore.restore(deleted, verbatimOutput == null ? "" : verbatimOutput);
                    runsSideView.refresh();
                });
    }

    private CompletableFuture<Optional<UpdateInfo>> runUpdateCheck(boolean userInitiated) {
        if (updateChecker == null && !UpdateChecker.isEnabledBySystemProperty()) {
            if (userInitiated && aboutView != null) {
                aboutView.showUpdateStatus(Strings.get("about.updates.unavailable"), null);
            }
            return CompletableFuture.completedFuture(Optional.empty());
        }
        UpdateChecker checker = updateChecker != null ? updateChecker : new UpdateChecker();
        if (userInitiated && aboutView != null) {
            aboutView.showUpdateStatus(Strings.get("about.updates.checking"), null);
        }
        return checker.checkLatestAsync()
                .exceptionally(ignored -> Optional.empty())
                .thenCompose(optionalInfo -> {
                    Optional<UpdateInfo> safeInfo = optionalInfo == null ? Optional.empty() : optionalInfo;
                    CompletableFuture<Optional<UpdateInfo>> uiApplied = new CompletableFuture<>();
                    Runnable applyOnFx = () -> {
                        try {
                            applyUpdateResult(safeInfo.orElse(null), userInitiated);
                        } finally {
                            uiApplied.complete(safeInfo);
                        }
                    };
                    if (Platform.isFxApplicationThread()) {
                        applyOnFx.run();
                    } else {
                        Platform.runLater(applyOnFx);
                    }
                    return uiApplied;
                });
    }

    private void applyUpdateResult(UpdateInfo info, boolean userInitiated) {
        if (info == null) {
            if (userInitiated && aboutView != null) {
                aboutView.showUpdateStatus(Strings.get("about.updates.unavailable"), null);
            }
            return;
        }
        if (info.updateAvailable()) {
            String releaseUrl = info.releaseUrl().isBlank()
                    ? AppMetadata.GITHUB_RELEASES_URL
                    : info.releaseUrl();
            if (aboutView != null) {
                aboutView.showUpdateStatus(
                        Strings.format("about.updates.available", info.latestVersion()),
                        releaseUrl);
            }
            shell.statusBar().showUpdateNotice(
                    Strings.format("statusBar.updateAvailable", info.latestVersion()),
                    () -> openExternalUrl(releaseUrl));
        } else {
            if (aboutView != null) {
                aboutView.showUpdateStatus(
                        Strings.format("about.updates.upToDate", info.currentVersion()),
                        null);
            }
            shell.statusBar().clearUpdateNotice();
        }
    }

    private void openExternalUrl(String url) {
        if (url != null && !url.isBlank() && externalUrlOpener != null) {
            externalUrlOpener.accept(url);
        }
    }

    private static String stylesheet() {
        return WakaApplication.class.getResource("waka.css").toExternalForm();
    }
}
