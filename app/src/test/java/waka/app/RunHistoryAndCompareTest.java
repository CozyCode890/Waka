package waka.app;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import javafx.event.Event;
import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import waka.app.runs.RunComparisonView;
import waka.app.runs.RunsSideView;
import waka.app.shell.DocumentTab;
import waka.app.shell.ExplorerTask;
import waka.app.shell.HostedPanel;
import waka.app.shell.HostedPanelHost;
import waka.app.shell.RailMode;
import waka.app.shell.ShellFrame;
import waka.app.shell.Toolbar;
import waka.core.history.OptionDiff;
import waka.core.history.RunComparison;
import waka.core.history.RunHistoryStore;
import waka.core.history.RunRecord;
import waka.core.i18n.Strings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end off-screen tests for {@link RunHistoryStore}, {@link RunsSideView},
 * {@link RunComparisonView}, restart persistence on the same {@code configDir}, {@link HostedPanelHost}
 * reparenting (DOCKED -> POPOUT -> TAB -> CLOSED), non-modal deletion with {@link waka.app.shell.UndoToast},
 * and light/dark {@link ShellSnapshot} capture.
 */
class RunHistoryAndCompareTest extends OffScreenApplicationTest {

    @Test
    @DisplayName("persists J48 runs across restart, compares options/metrics across hosts, and deletes with Undo")
    void persistsRunsComparesAcrossHostsAndUndoesDelete(@TempDir Path tempDir) throws Exception {
        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        application.openDataset(irisPath).get(15, TimeUnit.SECONDS);

        onFxThread(() -> shell().segmentedBar().activeTaskProperty().set(ExplorerTask.CLASSIFY));
        assertEquals("weka.classifiers.trees.J48",
                onFxThread(() -> toolbar().scheme().className()));

        // Run 1: J48 -C 0.25 -M 2
        onFxThread(() -> {
            toolbar().optionField().setText("-C 0.25 -M 2");
            toolbar().applyButton().fire();
        });
        waitUntil(() -> onFxThread(() ->
                !toolbar().isRunning() && application.runHistoryStore().listAll().size() == 1),
                25_000);

        // Run 2: J48 -U -M 5
        onFxThread(() -> {
            toolbar().optionField().setText("-U -M 5");
            toolbar().applyButton().fire();
        });
        waitUntil(() -> onFxThread(() ->
                !toolbar().isRunning() && application.runHistoryStore().listAll().size() == 2),
                25_000);

        assertTrue(Files.isRegularFile(configDir().resolve("history").resolve("index.json")));
        List<RunRecord> savedRuns = onFxThread(() -> application.runHistoryStore().listAll());
        assertEquals(2, savedRuns.size());
        for (RunRecord record : savedRuns) {
            assertTrue(Files.isRegularFile(
                    configDir().resolve("history").resolve("outputs").resolve(record.runId() + ".txt")));
        }

        // Restart WakaApplication against the same temporary configDir
        FxToolkit.cleanupApplication(application);
        FxToolkit.registerStage(Stage::new);
        application = (WakaApplication) FxToolkit.setupApplication(WakaApplication.class);
        WaitForAsyncUtils.waitForFxEvents();

        onFxThread(() -> Event.fireEvent(shell().rail().item(RailMode.RUNS), mouseClick()));
        assertEquals(RailMode.RUNS, onFxThread(() -> shell().rail().activeMode()));

        RunsSideView runsView = application.runsSideView();
        List<RunRecord> reloadedRecords = onFxThread(runsView::records);
        assertEquals(2, reloadedRecords.size(), "RunsSideView must reload both persisted runs");

        RunRecord prunedRun = reloadedRecords.stream()
                .filter(r -> r.canonicalOptionString().contains("-C"))
                .findFirst()
                .orElseThrow();
        RunRecord unprunedRun = reloadedRecords.stream()
                .filter(r -> r.canonicalOptionString().contains("-U"))
                .findFirst()
                .orElseThrow();

        // Filter check in RunsSideView
        onFxThread(() -> runsView.filterField().setText("-U"));
        assertEquals(1, onFxThread(() -> runsView.records().size()));
        onFxThread(() -> runsView.filterField().setText(""));
        assertEquals(2, onFxThread(() -> runsView.records().size()));

        // Select both runs and open RunComparisonView via Compare button
        assertTrue(onFxThread(() -> runsView.compareButton().isDisabled()));
        onFxThread(() -> {
            runsView.selectForCompare(prunedRun.runId(), unprunedRun.runId());
            assertFalse(runsView.compareButton().isDisabled());
            runsView.compareButton().fire();
        });

        RunComparisonView comparisonView = application.runComparisonView();
        HostedPanel comparisonPanel = comparisonView.hostedPanel();
        Region originalContent = comparisonView.region();

        assertSame(originalContent, comparisonPanel.content());
        assertEquals(HostedPanelHost.Mode.DOCKED, onFxThread(() -> host().modeOf(comparisonPanel)));
        assertSame(onFxThread(() -> stage().getScene()), onFxThread(originalContent::getScene));

        RunComparison comparison = onFxThread(() -> comparisonView.currentComparison().orElseThrow());
        assertTrue(comparison.sameDataset());
        assertTrue(comparison.sameScheme());
        assertEquals(
                List.of(
                        new OptionDiff("-C", "0.25", null),
                        new OptionDiff("-M", "2", "5"),
                        new OptionDiff("-U", null, "true")),
                comparison.optionDiffs());
        assertFalse(comparison.metricDeltas().isEmpty());
        assertTrue(comparison.metricDeltas().stream().anyMatch(d -> "accuracyPct".equals(d.metricKey())));
        assertFalse(onFxThread(() -> comparisonView.optionDiffGrid().getChildren().isEmpty()));
        assertFalse(onFxThread(() -> comparisonView.metricDeltaGrid().getChildren().isEmpty()));
        assertTrue(onFxThread(() -> comparisonView.leftVerbatimArea().getText().contains("J48")));
        assertTrue(onFxThread(() -> comparisonView.rightVerbatimArea().getText().contains("J48")));

        // Capture light/dark ShellSnapshot while RunsSideView and docked RunComparisonView are open
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
                layOut();
            });
            Image shot = onFxThread(() -> stage().getScene().snapshot(null));
            Path written = ShellSnapshot.write(
                    shot, "s03-t05-run-compare-" + mode.name().toLowerCase(Locale.ROOT));
            assertTrue(Files.exists(written) && Files.size(written) > 0);
        }

        // DOCKED -> POPOUT (off-screen) on the exact same content node
        onFxThread(() -> host().popOutButtonOf(comparisonPanel).fire());
        assertEquals(HostedPanelHost.Mode.POPOUT, onFxThread(() -> host().modeOf(comparisonPanel)));
        Stage popoutStage = onFxThread(() -> host().popoutStage(comparisonPanel));
        assertNotNull(popoutStage);
        assertTrue(onFxThread(popoutStage::isShowing));
        assertSame(originalContent, comparisonPanel.content());
        assertSame(onFxThread(popoutStage::getScene), onFxThread(originalContent::getScene));
        assertEquals(WakaApplication.OFFSCREEN_X, onFxThread(popoutStage::getX), FLOAT_NOISE);
        assertEquals(WakaApplication.OFFSCREEN_Y, onFxThread(popoutStage::getY), FLOAT_NOISE);
        Rectangle2D popoutBounds = onFxThread(() -> new Rectangle2D(
                popoutStage.getX(),
                popoutStage.getY(),
                Math.max(1.0, Double.isFinite(popoutStage.getWidth()) ? popoutStage.getWidth() : 1.0),
                Math.max(1.0, Double.isFinite(popoutStage.getHeight()) ? popoutStage.getHeight() : 1.0)));
        assertFalse(onFxThread(() -> HiddenWindowTest.overlapsAScreen(popoutBounds)));

        // POPOUT -> TAB on the exact same content node
        onFxThread(() -> host().openAsTabButtonOf(comparisonPanel).fire());
        assertEquals(HostedPanelHost.Mode.TAB, onFxThread(() -> host().modeOf(comparisonPanel)));
        assertFalse(onFxThread(popoutStage::isShowing));
        assertNull(onFxThread(() -> host().popoutStage(comparisonPanel)));
        DocumentTab hostedTab = onFxThread(() -> host().tabOf(comparisonPanel));
        assertNotNull(hostedTab);
        assertEquals(Strings.get("runs.compare.panelTitle"), hostedTab.title());
        assertSame(originalContent, comparisonPanel.content());
        assertSame(onFxThread(() -> stage().getScene()), onFxThread(originalContent::getScene));

        // TAB -> CLOSED
        onFxThread(() -> host().closeButtonOf(comparisonPanel).fire());
        assertEquals(HostedPanelHost.Mode.CLOSED, onFxThread(() -> host().modeOf(comparisonPanel)));
        assertNull(onFxThread(() -> host().tabOf(comparisonPanel)));
        assertNull(onFxThread(originalContent::getParent));
        assertFalse(onFxThread(() -> shell().undoToast().isShowing()));

        // Delete one run -> non-modal UndoToast -> Undo restores both record and output
        onFxThread(() -> runsView.deleteButtonFor(prunedRun.runId()).fire());
        assertFalse(onFxThread(RunHistoryAndCompareTest::hasModalDialog),
                "deleting a run must never open a modal confirmation dialog");
        assertEquals(1, onFxThread(() -> runsView.records().size()));
        assertEquals(1, onFxThread(() -> application.runHistoryStore().listAll().size()));
        assertTrue(onFxThread(() -> shell().undoToast().isShowing()));

        onFxThread(() -> shell().undoToast().undoButton().fire());
        assertFalse(onFxThread(() -> shell().undoToast().isShowing()));
        assertEquals(2, onFxThread(() -> runsView.records().size()));
        assertEquals(2, onFxThread(() -> application.runHistoryStore().listAll().size()));
        assertTrue(onFxThread(() -> application.runHistoryStore()
                .loadVerbatimOutput(prunedRun.runId()).contains("J48 pruned tree")));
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

    private static boolean hasModalDialog() {
        return Window.getWindows().stream()
                .filter(Window::isShowing)
                .anyMatch(w -> w instanceof Stage s && s.getModality() != Modality.NONE);
    }

    private static Path copyIrisTo(Path tempDir, String fileName) throws IOException {
        Path target = tempDir.resolve(fileName);
        try (InputStream in = RunHistoryAndCompareTest.class.getResourceAsStream("/datasets/iris.arff")) {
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

    private ShellFrame shell() {
        return application.shell();
    }

    private Toolbar toolbar() {
        return shell().toolbar();
    }

    private HostedPanelHost host() {
        return shell().hostedPanels();
    }
}
