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

import javafx.scene.Node;
import javafx.scene.control.TextArea;
import javafx.scene.image.Image;
import javafx.scene.text.Font;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import waka.app.shell.BottomPanel;
import waka.app.shell.ExplorerTask;
import waka.app.shell.RunBlockView;
import waka.app.shell.Toolbar;
import waka.app.tasks.AssociateView;
import waka.app.tasks.ClusterView;
import waka.app.workspace.DatasetSession;
import waka.core.data.AttributeType;
import waka.core.engine.RunResult;
import waka.core.engine.RunStatus;
import waka.core.engine.TaskKind;
import waka.core.history.RunRecord;
import waka.core.options.SchemeDescriptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Off-screen integration tests for {@link ClusterView}, {@link AssociateView}, the non-modal
 * Discretize shortcut workflow, {@link waka.core.history.RunHistoryStore} persistence,
 * {@link BottomPanel} run blocks, and light/dark {@link ShellSnapshot} capture.
 */
class ClusterAndAssociateViewTest extends OffScreenApplicationTest {

    private static final List<String> MONO_FAMILIES = List.of("Cascadia Mono", "Consolas");
    private static final String SILENT_FALLBACK_FAMILY = "System";

    @Test
    @DisplayName("runs Cluster SimpleKMeans and Associate Apriori (raw failure -> Discretize shortcut -> success)")
    void runsClusterAndAssociateEndToEndWithDiscretizeShortcut(@TempDir Path tempDir)
            throws Exception {
        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        DatasetSession session = application.openDataset(irisPath).get(15, TimeUnit.SECONDS);

        // 1. Cluster tab: SimpleKMeans on iris.arff
        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.CLUSTER));

        SchemeDescriptor clusterScheme = onFxThread(() -> toolbar().scheme());
        assertEquals("weka.clusterers.SimpleKMeans", clusterScheme.className());

        ClusterView cluster = clusterView();
        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        TextArea clusterArea = cluster.outputPanel().verbatimArea();
        String clusterOutput = onFxThread(() -> clusterArea.getText());
        assertTrue(clusterOutput.contains("SimpleKMeans"),
                "cluster output must contain SimpleKMeans, was:\n" + clusterOutput);
        assertTrue(clusterOutput.contains("Clustered Instances"),
                "cluster output must contain Clustered Instances, was:\n" + clusterOutput);
        assertMonoFont(clusterArea);

        List<RunRecord> afterClusterRecords = application.runHistoryStore().listAll();
        assertEquals(1, afterClusterRecords.size(), "RunHistoryStore must record CLUSTER run");
        assertEquals(TaskKind.CLUSTER, afterClusterRecords.getFirst().taskKind());
        assertEquals(RunStatus.COMPLETED, afterClusterRecords.getFirst().status());

        List<RunBlockView> clusterBlocks = onFxThread(() -> bottomPanel().runBlocks());
        assertEquals(1, clusterBlocks.size(), "BottomPanel must receive CLUSTER RunBlockView");
        assertEquals("iris.arff", clusterBlocks.getFirst().dataset());
        assertEquals("SimpleKMeans", clusterBlocks.getFirst().scheme());

        captureSnapshots("s04-t01-cluster");

        // 2. Associate tab: Apriori on raw iris.arff fails cleanly with Discretize shortcut
        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.ASSOCIATE));

        SchemeDescriptor associateScheme = onFxThread(() -> toolbar().scheme());
        assertEquals("weka.associations.Apriori", associateScheme.className());

        AssociateView associate = associateView();
        assertFalse(onFxThread(() -> treeVisible(associate.discretizeShortcutButton())),
                "Discretize shortcut must be hidden before any numeric capability failure");

        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        assertFalse(onFxThread(ClusterAndAssociateViewTest::hasModalDialog),
                "Apriori numeric error must never show a modal dialog");
        RunResult failedAssociate = session.lastResultFor(ExplorerTask.ASSOCIATE).orElseThrow();
        assertEquals(RunStatus.FAILED, failedAssociate.status());
        assertTrue(failedAssociate.errorMessage().toLowerCase(Locale.ROOT).contains("numeric"),
                "Expected numeric attributes error message, got: " + failedAssociate.errorMessage());
        assertTrue(onFxThread(() -> treeVisible(associate.discretizeShortcutButton())),
                "Discretize shortcut button must become visible on numeric attribute failure");
        assertEquals(1, application.runHistoryStore().listAll().size(),
                "Failed run must not be appended to RunHistoryStore");

        // 3. One-click shortcut switches to Preprocess with Discretize selected, apply Discretize
        onFxThread(() -> associate.discretizeShortcutButton().fire());

        assertEquals(ExplorerTask.PREPROCESS,
                onFxThread(() -> application.shell().segmentedBar().activeTask()));
        assertEquals("weka.filters.unsupervised.attribute.Discretize",
                onFxThread(() -> toolbar().scheme().className()));

        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> onFxThread(() ->
                !toolbar().isRunning()
                        && session.summary().attributes().stream()
                                .noneMatch(attr -> attr.type() == AttributeType.NUMERIC)),
                15_000);

        // 4. Return to Associate, run Apriori on discretized iris.arff, verify output + history
        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.ASSOCIATE));

        assertFalse(onFxThread(() -> treeVisible(associate.discretizeShortcutButton())),
                "Discretize shortcut must hide once numeric attributes are gone");

        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        TextArea associateArea = associate.outputPanel().verbatimArea();
        String associateOutput = onFxThread(() -> associateArea.getText());
        assertTrue(associateOutput.contains("Best rules found:"),
                "Associate output must contain 'Best rules found:', was:\n" + associateOutput);
        assertFalse(onFxThread(() -> treeVisible(associate.discretizeShortcutButton())));
        assertMonoFont(associateArea);

        List<RunRecord> allRecords = application.runHistoryStore().listAll();
        assertEquals(2, allRecords.size(), "RunHistoryStore must record ASSOCIATE run");
        assertTrue(allRecords.stream().anyMatch(r ->
                r.taskKind() == TaskKind.ASSOCIATE && r.status() == RunStatus.COMPLETED));

        List<RunBlockView> allBlocks = onFxThread(() -> bottomPanel().runBlocks());
        assertEquals(2, allBlocks.size(), "BottomPanel must contain both CLUSTER and ASSOCIATE blocks");
        assertTrue(allBlocks.stream().anyMatch(b -> "Apriori".equals(b.scheme())));

        captureSnapshots("s04-t02-associate");
    }

    private void assertMonoFont(TextArea area) throws Exception {
        assertTrue(onFxThread(() -> area.getStyleClass().contains("waka-mono")));
        String family = onFxThread(() -> {
            layOut();
            return area.getFont().getFamily();
        });
        List<String> loadable = onFxThread(Font::getFamilies);
        assertNotEquals(SILENT_FALLBACK_FAMILY, family);
        assertTrue(loadable.contains(family));
        assertTrue(MONO_FAMILIES.contains(family));
    }

    private void captureSnapshots(String baseName) throws Exception {
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
            });
            String theme = mode.name().toLowerCase(Locale.ROOT);
            Image wholeWindow = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            Path file = ShellSnapshot.write(wholeWindow, baseName + "-" + theme);
            assertTrue(Files.exists(file));
            assertTrue(Files.size(file) > 0);
        }
    }

    private static boolean treeVisible(Node node) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (!current.isVisible()) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasModalDialog() {
        return Window.getWindows().stream()
                .filter(Window::isShowing)
                .anyMatch(w -> w instanceof Stage s && s.getModality() != Modality.NONE);
    }

    @FunctionalInterface
    private interface Check {
        boolean check() throws Exception;
    }

    private static void waitUntil(Check condition, long timeoutMillis) throws Exception {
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
        try (InputStream in = ClusterAndAssociateViewTest.class
                .getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }

    private ClusterView clusterView() {
        return (ClusterView) application.workspace()
                .taskView(ExplorerTask.CLUSTER)
                .orElseThrow();
    }

    private AssociateView associateView() {
        return (AssociateView) application.workspace()
                .taskView(ExplorerTask.ASSOCIATE)
                .orElseThrow();
    }

    private BottomPanel bottomPanel() {
        return application.shell().bottomPanel();
    }

    private Toolbar toolbar() {
        return application.shell().toolbar();
    }
}
