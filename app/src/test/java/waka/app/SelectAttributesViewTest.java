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
import javafx.scene.control.Button;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.text.Font;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import waka.app.options.OptionsEditor;
import waka.app.options.SchemePicker;
import waka.app.shell.BottomPanel;
import waka.app.shell.ExplorerTask;
import waka.app.shell.HostedPanelHost;
import waka.app.shell.RunBlockView;
import waka.app.shell.Toolbar;
import waka.app.tasks.SelectAttributesView;
import waka.core.engine.RunStatus;
import waka.core.engine.TaskKind;
import waka.core.history.RunRecord;
import waka.core.options.SchemeDescriptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Off-screen integration tests for {@link SelectAttributesView}, non-modal {@link OptionsEditor}
 * synchronization between {@code ASSearch} and {@code ASEvaluation}, pairing hints,
 * {@link waka.core.history.RunHistoryStore} persistence, {@link BottomPanel} run blocks, and
 * light/dark {@link ShellSnapshot} capture.
 */
class SelectAttributesViewTest extends OffScreenApplicationTest {

    private static final List<String> MONO_FAMILIES = List.of("Cascadia Mono", "Consolas");
    private static final String SILENT_FALLBACK_FAMILY = "System";

    @Test
    @DisplayName("edits BestFirst options via non-modal OptionsEditor, syncs back to evaluator, runs CfsSubsetEval + BestFirst, and snapshots")
    void runsSelectAttributesWithSearchOptionsEditorAndSnapshots(@TempDir Path tempDir)
            throws Exception {
        Path irisPath = copyIrisTo(tempDir, "iris.arff");
        application.openDataset(irisPath).get(15, TimeUnit.SECONDS);

        onFxThread(() -> application.shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.SELECT_ATTRIBUTES));

        SelectAttributesView view = selectAttributesView();

        SchemeDescriptor defaultEval = onFxThread(() -> toolbar().scheme());
        assertEquals("weka.attributeSelection.CfsSubsetEval", defaultEval.className());
        SchemeDescriptor defaultSearch = onFxThread(() -> view.searchSchemeCombo().getValue());
        assertNotNull(defaultSearch);
        assertEquals("weka.attributeSelection.BestFirst", defaultSearch.className());
        String initialEvalOptions = onFxThread(() -> toolbar().optionField().getText());

        // 1. Open non-modal OptionsEditor for BestFirst via editSearchOptionsButton()
        onFxThread(() -> view.editSearchOptionsButton().fire());

        assertEquals(HostedPanelHost.Mode.DOCKED,
                onFxThread(() -> host().modeOf(editor().hostedPanel())));
        assertFalse(onFxThread(() -> hasModalDialog()),
                "OptionsEditor for ASSearch must be non-modal");
        assertEquals("weka.attributeSelection.BestFirst",
                onFxThread(() -> editor().model().scheme().className()));

        Node nControl = onFxThread(() -> editor().controlFor("N"));
        TextField nField = assertInstanceOf(TextField.class, nControl);
        onFxThread(() -> nField.setText("8"));

        String syncedSearchOptions = onFxThread(() -> view.searchOptionField().getText());
        assertTrue(syncedSearchOptions.contains("-N 8"),
                "Expected searchOptionField to sync -N 8 from OptionsEditor, got: "
                        + syncedSearchOptions);
        assertEquals(initialEvalOptions, onFxThread(() -> toolbar().optionField().getText()),
                "Editing ASSearch options must not overwrite ASEvaluation options in toolbar");

        // 2. Going back to Toolbar evaluator picker syncs OptionsEditor back to Evaluator
        onFxThread(() -> toolbar().schemeButton().fire());
        SchemePicker picker = toolbar().schemePicker();
        assertTrue(onFxThread(() -> picker.isShowing()));
        Button infoGainItem = onFxThread(() ->
                picker.itemFor("weka.attributeSelection.InfoGainAttributeEval"));
        assertNotNull(infoGainItem);
        onFxThread(() -> infoGainItem.fire());

        assertEquals("weka.attributeSelection.InfoGainAttributeEval",
                onFxThread(() -> toolbar().scheme().className()));
        assertEquals("weka.attributeSelection.InfoGainAttributeEval",
                onFxThread(() -> editor().model().scheme().className()),
                "OptionsEditor must synchronize back to the Evaluator chosen in Toolbar");
        assertTrue(onFxThread(() -> visibleWithin(view.applySuggestedSearchButton(), view.region())),
                "Selecting InfoGainAttributeEval with BestFirst must show non-modal Ranker hint");

        // Switch back to CfsSubsetEval via Toolbar and close docked OptionsEditor
        onFxThread(() -> toolbar().schemeButton().fire());
        Button cfsItem = onFxThread(() ->
                picker.itemFor("weka.attributeSelection.CfsSubsetEval"));
        assertNotNull(cfsItem);
        onFxThread(() -> {
            cfsItem.fire();
            host().close(editor().hostedPanel());
        });

        assertFalse(onFxThread(() -> visibleWithin(view.applySuggestedSearchButton(), view.region())),
                "Pairing suggestion banner must hide once CfsSubsetEval + BestFirst is compatible");

        // 3. Click Apply and verify selected attributes table, mono verbatim output, history, and BottomPanel
        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        List<String> selectedAttrs = onFxThread(() -> List.copyOf(view.selectedAttributesTable().getItems()));
        assertTrue(selectedAttrs.contains("petallength"),
                "selectedAttributesTable must list petallength, got: " + selectedAttrs);
        assertTrue(selectedAttrs.contains("petalwidth"),
                "selectedAttributesTable must list petalwidth, got: " + selectedAttrs);
        assertFalse(selectedAttrs.contains("class"),
                "selectedAttributesTable must not list class attribute");

        TextArea area = view.outputPanel().verbatimArea();
        String verbatim = onFxThread(() -> area.getText());
        assertTrue(verbatim.contains("Selected attributes:"),
                "Output must contain Weka attribute selection results, was:\n" + verbatim);
        assertTrue(verbatim.contains("petallength"));
        assertTrue(verbatim.contains("petalwidth"));
        assertTrue(verbatim.contains("Best first"));
        assertMonoFont(area);

        List<RunRecord> records = application.runHistoryStore().listAll();
        assertEquals(1, records.size(), "RunHistoryStore must record SELECT_ATTRIBUTES run");
        RunRecord saved = records.getFirst();
        assertEquals(TaskKind.SELECT_ATTRIBUTES, saved.taskKind());
        assertEquals(RunStatus.COMPLETED, saved.status());
        assertEquals("weka.attributeSelection.CfsSubsetEval", saved.schemeClassName());
        assertEquals("weka.attributeSelection.BestFirst", saved.secondarySchemeClassName());
        assertTrue(saved.secondaryCanonicalOptionString().contains("-N 8"));

        List<RunBlockView> blocks = onFxThread(() -> bottomPanel().runBlocks());
        assertEquals(1, blocks.size(), "BottomPanel must receive SELECT_ATTRIBUTES RunBlockView");
        assertEquals("iris.arff", blocks.getFirst().dataset());
        assertTrue(blocks.getFirst().scheme().contains("CfsSubsetEval"));

        captureSnapshots("s04-t03-select-attributes");

        // 4. Verify 10-fold Cross-validation mode runs cleanly
        onFxThread(() -> view.evalModeCombo().getSelectionModel().select(1));
        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 20_000);

        String cvVerbatim = onFxThread(() -> area.getText());
        assertTrue(cvVerbatim.toLowerCase(Locale.ROOT).contains("cross-validation"),
                "CV output must report cross-validation, was:\n" + cvVerbatim);
        assertTrue(cvVerbatim.contains("petallength"));
        assertTrue(cvVerbatim.contains("petalwidth"));
        assertEquals(2, application.runHistoryStore().listAll().size());
        assertEquals(2, onFxThread(() -> bottomPanel().runBlocks().size()));
    }

    private void assertMonoFont(TextArea area) throws Exception {
        assertTrue(onFxThread(() -> area.getStyleClass().contains("waka-mono")));
        String family = onFxThread(() -> {
            layOut();
            return area.getFont().getFamily();
        });
        List<String> loadable = onFxThread(() -> Font.getFamilies());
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

    /**
     * Visibility inside the task view only: a docked OptionsEditor hides the whole task view slot,
     * which is shell layout, not the banner logic under test.
     */
    private static boolean visibleWithin(Node node, Node root) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (!current.isVisible()) {
                return false;
            }
            if (current == root) {
                return true;
            }
        }
        return false;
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
        try (InputStream in = SelectAttributesViewTest.class
                .getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }

    private SelectAttributesView selectAttributesView() {
        return (SelectAttributesView) application.workspace()
                .taskView(ExplorerTask.SELECT_ATTRIBUTES)
                .orElseThrow();
    }

    private HostedPanelHost host() {
        return application.shell().hostedPanels();
    }

    private OptionsEditor editor() {
        return application.optionsEditor();
    }

    private BottomPanel bottomPanel() {
        return application.shell().bottomPanel();
    }

    private Toolbar toolbar() {
        return application.shell().toolbar();
    }
}
