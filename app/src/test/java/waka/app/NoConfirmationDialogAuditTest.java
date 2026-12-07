package waka.app;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javafx.event.Event;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import waka.app.packages.PackageDetailView;
import waka.app.packages.PackagesSideView;
import waka.app.runs.RunsSideView;
import waka.app.shell.ExplorerTask;
import waka.app.shell.RailMode;
import waka.app.shell.ShellFrame;
import waka.app.shell.Toolbar;
import waka.app.shell.UndoToast;
import waka.app.tasks.PreprocessView;
import waka.app.workspace.DatasetSession;
import waka.core.history.RunRecord;
import waka.core.packages.PackageInfo;
import waka.core.packages.PackageState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Comprehensive S06-T02 audit verifying:
 * <ul>
 *   <li>Zero modal confirmation dialogs, JavaFX Alert/Dialog APIs, or Swing dialogs in main sources.</li>
 *   <li>Zero {@code weka.core.Version} references in {@code core} and {@code app}, and zero
 *       {@code import [static] weka.} statements in {@code app/src/main/java}.</li>
 *   <li>Zero confirmation-prompt phrases in {@code strings.properties}.</li>
 *   <li>All mutating/destructive user flows use non-modal {@link UndoToast} with working Undo.</li>
 * </ul>
 */
class NoConfirmationDialogAuditTest extends OffScreenApplicationTest {

    private static final List<String> FORBIDDEN_DIALOG_TOKENS = List.of(
            "javafx.scene.control.Alert",
            "javafx.scene.control.Dialog",
            "AlertType",
            "DialogPane",
            "showAndWait(",
            "Modality.APPLICATION_MODAL",
            "Modality.WINDOW_MODAL",
            "initModality(",
            "JOptionPane",
            "javax.swing.");

    private static final List<String> FORBIDDEN_CONFIRM_PHRASES = List.of(
            "are you sure",
            "confirm delete",
            "do you want to delete");

    private static final Pattern APP_WEKA_IMPORT =
            Pattern.compile("(?m)^\\s*import\\s+(?:static\\s+)?weka\\.");

    @Test
    @DisplayName("static audit finds zero confirmation/modal dialog APIs in core and app main sources")
    void staticAuditForbidsDialogAndSwingApis() throws IOException {
        Path repoRoot = resolveRepoRoot();
        List<String> violations = new ArrayList<>();

        for (Path sourceDir : List.of(
                repoRoot.resolve("app/src/main/java"),
                repoRoot.resolve("core/src/main/java"))) {
            for (Path javaFile : listJavaFiles(sourceDir)) {
                String stripped = stripComments(Files.readString(javaFile, StandardCharsets.UTF_8));
                String relative = repoRoot.relativize(javaFile).toString().replace('\\', '/');
                for (String token : FORBIDDEN_DIALOG_TOKENS) {
                    if (stripped.contains(token)) {
                        violations.add(relative + " contains forbidden token: " + token);
                    }
                }
            }
        }

        assertTrue(violations.isEmpty(),
                "Forbidden confirmation/modal dialog APIs found: " + violations);
    }

    @Test
    @DisplayName("static audit forbids weka.core.Version everywhere and import [static] weka. in app")
    void staticAuditForbidsWekaVersionAndAppWekaImports() throws IOException {
        Path repoRoot = resolveRepoRoot();
        Path coreMain = repoRoot.resolve("core/src/main/java");
        Path appMain = repoRoot.resolve("app/src/main/java");
        List<String> violations = new ArrayList<>();

        for (Path sourceDir : List.of(coreMain, appMain)) {
            for (Path javaFile : listJavaFiles(sourceDir)) {
                String stripped = stripComments(Files.readString(javaFile, StandardCharsets.UTF_8));
                String relative = repoRoot.relativize(javaFile).toString().replace('\\', '/');
                if (stripped.contains("weka.core.Version")) {
                    violations.add(relative + " references weka.core.Version");
                }
                if (sourceDir.equals(appMain) && APP_WEKA_IMPORT.matcher(stripped).find()) {
                    violations.add(relative + " contains forbidden weka.* import");
                }
            }
        }

        assertTrue(violations.isEmpty(),
                "Weka version/module-fence violations found: " + violations);
    }

    @Test
    @DisplayName("strings.properties contains zero confirmation-prompt phrases")
    void stringsBundleForbidsConfirmationPromptPhrases() throws IOException {
        Path bundlePath = resolveRepoRoot()
                .resolve("core/src/main/resources/waka/core/i18n/strings.properties");
        assertTrue(Files.isRegularFile(bundlePath), "Missing bundle file: " + bundlePath);

        List<String> lines = Files.readAllLines(bundlePath, StandardCharsets.UTF_8);
        List<String> violations = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String trimmed = lines.get(i).stripLeading();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) {
                continue;
            }
            String lower = trimmed.toLowerCase(Locale.ROOT);
            for (String phrase : FORBIDDEN_CONFIRM_PHRASES) {
                if (lower.contains(phrase)) {
                    violations.add("line " + (i + 1) + " contains '" + phrase + "'");
                }
            }
        }

        assertTrue(violations.isEmpty(),
                "Confirmation prompt phrases found in strings.properties: " + violations);
    }

    @Test
    @DisplayName("dynamic audit verifies filter, attribute removal, tab close, run delete, and package actions use UndoToast with zero modals")
    void dynamicAuditVerifiesAllMutatingFlowsUseUndoToastWithoutModals(@TempDir Path tempDir)
            throws Exception {
        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        DatasetSession session = application.openDataset(irisPath).get(15, TimeUnit.SECONDS);
        PreprocessView preprocess = (PreprocessView) application.workspace()
                .taskView(ExplorerTask.PREPROCESS)
                .orElseThrow();

        // 1. Apply RemoveUseless filter in Preprocess -> 0 modal -> UndoToast restores dataset
        assertEquals("weka.filters.unsupervised.attribute.RemoveUseless",
                onFxThread(() -> toolbar().scheme().className()));
        onFxThread(() -> toolbar().applyButton().fire());
        assertFalse(onFxThread(NoConfirmationDialogAuditTest::hasModalDialog));
        waitUntil(() -> onFxThread(() ->
                !toolbar().isRunning() && application.engine().canUndo(session.datasetId())),
                15_000);

        assertFalse(onFxThread(NoConfirmationDialogAuditTest::hasModalDialog),
                "Applying RemoveUseless filter must never open a modal dialog");
        assertTrue(onFxThread(() -> session.tab().unsavedProperty().get()));
        assertTrue(onFxThread(() -> undoToast().isShowing()),
                "UndoToast must appear after applying RemoveUseless filter");

        onFxThread(() -> undoToast().undoButton().fire());
        assertFalse(onFxThread(() -> undoToast().isShowing()));
        assertFalse(onFxThread(() -> application.engine().canUndo(session.datasetId())));
        assertFalse(onFxThread(() -> session.tab().unsavedProperty().get()));
        assertEquals(5, onFxThread(() -> preprocess.attributeTable().getItems().size()));
        assertEquals(5, session.summary().numAttributes());

        // 2. Remove attribute in Preprocess -> 0 modal -> UndoToast restores all 5 attributes
        onFxThread(() -> preprocess.selectAttributeIndices(0));
        onFxThread(() -> preprocess.removeSelectedButton().fire());
        assertFalse(onFxThread(NoConfirmationDialogAuditTest::hasModalDialog),
                "Removing attributes must never open a modal confirmation dialog");
        waitUntil(() -> onFxThread(() ->
                !toolbar().isRunning() && preprocess.attributeTable().getItems().size() == 4),
                15_000);

        assertFalse(onFxThread(NoConfirmationDialogAuditTest::hasModalDialog));
        assertEquals(4, session.summary().numAttributes());
        assertTrue(onFxThread(() -> undoToast().isShowing()),
                "UndoToast must appear after removing attributes");

        onFxThread(() -> undoToast().undoButton().fire());
        assertFalse(onFxThread(() -> undoToast().isShowing()));
        assertEquals(5, onFxThread(() -> preprocess.attributeTable().getItems().size()));
        assertEquals(5, session.summary().numAttributes());

        // 3. Close dataset tab -> 0 modal -> UndoToast reopens tab
        onFxThread(() -> Event.fireEvent(session.tab().closeHitTarget(), mouseClick()));
        assertFalse(onFxThread(NoConfirmationDialogAuditTest::hasModalDialog),
                "Closing a dataset tab must never open a modal confirmation dialog");
        assertTrue(onFxThread(() -> shell().documentTabs().tabs().isEmpty()));
        assertTrue(onFxThread(() -> undoToast().isShowing()),
                "UndoToast must appear after closing a dataset tab");

        onFxThread(() -> undoToast().undoButton().fire());
        assertFalse(onFxThread(() -> undoToast().isShowing()));
        assertEquals(1, onFxThread(() -> shell().documentTabs().tabs().size()));
        assertEquals("iris.arff", onFxThread(() -> shell().documentTabs().activeTab().title()));
        assertTrue(onFxThread(() -> application.workspace().activeSession().isPresent()));
        assertEquals(5, onFxThread(() -> preprocess.attributeTable().getItems().size()));

        // 4. Run J48 in Classify, delete run in RunsSideView -> 0 modal -> UndoToast restores run
        onFxThread(() -> shell().segmentedBar().activeTaskProperty().set(ExplorerTask.CLASSIFY));
        assertEquals("weka.classifiers.trees.J48",
                onFxThread(() -> toolbar().scheme().className()));
        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> onFxThread(() ->
                !toolbar().isRunning() && application.runHistoryStore().listAll().size() == 1),
                25_000);
        assertFalse(onFxThread(NoConfirmationDialogAuditTest::hasModalDialog));

        onFxThread(() -> Event.fireEvent(shell().rail().item(RailMode.RUNS), mouseClick()));
        RunsSideView runsView = application.runsSideView();
        RunRecord savedRun = onFxThread(() -> runsView.records().getFirst());

        onFxThread(() -> runsView.deleteButtonFor(savedRun.runId()).fire());
        assertFalse(onFxThread(NoConfirmationDialogAuditTest::hasModalDialog),
                "Deleting a run must never open a modal confirmation dialog");
        assertTrue(onFxThread(() -> runsView.records().isEmpty()));
        assertTrue(onFxThread(() -> application.runHistoryStore().listAll().isEmpty()));
        assertTrue(onFxThread(() -> undoToast().isShowing()),
                "UndoToast must appear after deleting a run");

        onFxThread(() -> undoToast().undoButton().fire());
        assertFalse(onFxThread(() -> undoToast().isShowing()));
        assertEquals(1, onFxThread(() -> runsView.records().size()));
        assertEquals(1, onFxThread(() -> application.runHistoryStore().listAll().size()));

        // 5. Install / unload / load / uninstall package in Packages UI -> 0 modal -> UndoToast works
        TestPackageZipBuilder.seedOfflineEnvironment(wekaHome(), tempDir);
        onFxThread(() -> Event.fireEvent(shell().rail().item(RailMode.PACKAGES), mouseClick()));
        PackagesSideView packagesView = application.packagesSideView();
        onFxThread(() -> packagesView.refreshButton().fire());
        waitUntil(() -> onFxThread(() ->
                !packagesView.isBusy() && packagesView.packages().size() == 3),
                15_000);

        onFxThread(() -> Event.fireEvent(
                packagesView.rowFor(TestPackageZipBuilder.ECHO_PKG), mouseClick()));
        PackageDetailView detailView = application.packageDetailView();
        assertFalse(onFxThread(NoConfirmationDialogAuditTest::hasModalDialog));

        onFxThread(() -> detailView.installButton().fire());
        waitUntil(() -> onFxThread(() -> !detailView.isBusy()
                && packageState(TestPackageZipBuilder.ECHO_PKG) == PackageState.INSTALLED_LOADED),
                25_000);
        assertFalse(onFxThread(NoConfirmationDialogAuditTest::hasModalDialog),
                "Installing a package must never open a modal dialog");

        // Unload -> UndoToast -> Undo reloads package
        onFxThread(() -> detailView.loadToggleButton().fire());
        waitUntil(() -> onFxThread(() -> !detailView.isBusy()
                && packageState(TestPackageZipBuilder.ECHO_PKG) == PackageState.INSTALLED_NOT_LOADED),
                15_000);
        assertFalse(onFxThread(NoConfirmationDialogAuditTest::hasModalDialog),
                "Unloading a package must never open a modal dialog");
        assertTrue(onFxThread(() -> undoToast().isShowing()),
                "UndoToast must appear after unloading a package");

        onFxThread(() -> undoToast().undoButton().fire());
        waitUntil(() -> onFxThread(() -> !detailView.isBusy()
                && packageState(TestPackageZipBuilder.ECHO_PKG) == PackageState.INSTALLED_LOADED),
                15_000);
        assertFalse(onFxThread(() -> undoToast().isShowing()));

        // Uninstall -> UndoToast -> Undo reinstalls package
        onFxThread(() -> detailView.uninstallButton().fire());
        waitUntil(() -> onFxThread(() -> !detailView.isBusy()
                && packageState(TestPackageZipBuilder.ECHO_PKG) == PackageState.AVAILABLE),
                20_000);
        assertFalse(onFxThread(NoConfirmationDialogAuditTest::hasModalDialog),
                "Uninstalling a package must never open a modal dialog");
        assertTrue(onFxThread(() -> undoToast().isShowing()),
                "UndoToast must appear after uninstalling a package");

        onFxThread(() -> undoToast().undoButton().fire());
        waitUntil(() -> onFxThread(() -> !detailView.isBusy()
                && packageState(TestPackageZipBuilder.ECHO_PKG) == PackageState.INSTALLED_LOADED),
                25_000);
        assertFalse(onFxThread(() -> undoToast().isShowing()));
        assertEquals(1L, onFxThread(() -> Window.getWindows().stream().filter(Window::isShowing).count()),
                "Audit flows must never leave extra windows open");
    }

    private PackageState packageState(String packageName) {
        return application.packageService()
                .findPackage(packageName)
                .map(PackageInfo::state)
                .orElse(null);
    }

    private ShellFrame shell() {
        return application.shell();
    }

    private Toolbar toolbar() {
        return shell().toolbar();
    }

    private UndoToast undoToast() {
        return shell().undoToast();
    }

    private static boolean hasModalDialog() {
        return Window.getWindows().stream()
                .filter(Window::isShowing)
                .anyMatch(w -> w instanceof Stage s && s.getModality() != Modality.NONE);
    }

    @FunctionalInterface
    private interface Condition {
        boolean check() throws Exception;
    }

    private static void waitUntil(Condition condition, long timeoutMillis) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        while (System.nanoTime() < deadline) {
            if (condition.check()) {
                return;
            }
            Thread.sleep(25);
        }
        assertTrue(condition.check(), "Timed out after " + timeoutMillis + "ms");
    }

    private static Path copyIrisTo(Path tempDir, String fileName) throws IOException {
        Path target = tempDir.resolve(fileName);
        try (InputStream in = NoConfirmationDialogAuditTest.class
                .getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }

    private static MouseEvent mouseClick() {
        return new MouseEvent(
                MouseEvent.MOUSE_CLICKED,
                0, 0, 0, 0,
                MouseButton.PRIMARY, 1,
                false, false, false, false,
                true, false, false,
                true, false, false,
                null);
    }

    private static List<Path> listJavaFiles(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".java"))
                    .sorted()
                    .toList();
        }
    }

    private static Path resolveRepoRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.isDirectory(cwd.resolve("core/src/main/resources"))) {
            return cwd;
        }
        Path parent = cwd.getParent();
        if (parent != null && Files.isDirectory(parent.resolve("core/src/main/resources"))) {
            return parent;
        }
        throw new IllegalStateException("Could not locate repository root from " + cwd);
    }

    private static String stripComments(String javaSource) {
        StringBuilder out = new StringBuilder(javaSource.length());
        int len = javaSource.length();
        boolean inString = false;
        boolean inChar = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;

        for (int i = 0; i < len; i++) {
            char c = javaSource.charAt(i);
            char next = i + 1 < len ? javaSource.charAt(i + 1) : '\0';

            if (inLineComment) {
                if (c == '\n') {
                    inLineComment = false;
                    out.append(c);
                }
                continue;
            }
            if (inBlockComment) {
                if (c == '*' && next == '/') {
                    inBlockComment = false;
                    i++;
                } else if (c == '\n') {
                    out.append(c);
                }
                continue;
            }
            if (inString) {
                out.append(c);
                if (c == '\\' && i + 1 < len) {
                    out.append(next);
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (inChar) {
                out.append(c);
                if (c == '\\' && i + 1 < len) {
                    out.append(next);
                    i++;
                } else if (c == '\'') {
                    inChar = false;
                }
                continue;
            }
            if (c == '/' && next == '/') {
                inLineComment = true;
                i++;
                continue;
            }
            if (c == '/' && next == '*') {
                inBlockComment = true;
                i++;
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '\'') {
                inChar = true;
            }
            out.append(c);
        }
        return out.toString();
    }
}
