package waka.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.event.ActionEvent;
import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import waka.app.options.OptionsEditor;
import waka.app.options.SchemePicker;
import waka.app.shell.DocumentTab;
import waka.app.shell.HostedPanel;
import waka.app.shell.HostedPanelHost;
import waka.app.shell.ShellFrame;
import waka.app.shell.Toolbar;
import waka.core.options.OptionCatalog;
import waka.core.options.OptionChoice;
import waka.core.options.OptionSpec;
import waka.core.options.OptionWarning;
import waka.core.options.SchemeDescriptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the non-modal {@link OptionsEditor}, toolbar {@link SchemePicker} button, two-way
 * synchronization between the generated form and the toolbar option string, inline validation
 * errors, {@link HostedPanelHost} reparenting, module fence compliance, and review snapshots.
 */
class OptionsEditorTest extends OffScreenApplicationTest {

    private static final List<String> MONO_FAMILIES = List.of("Cascadia Mono", "Consolas");
    private static final String SILENT_FALLBACK_FAMILY = "System";

    @Test
    @DisplayName("toolbar scheme button is 28px tall, lists builtin schemes, and opens OptionsEditor docked")
    void schemeButtonListsBuiltinSchemesAndOpensDockedEditor() throws Exception {
        assertEquals(heightAsDrawn(28), boundsOf(toolbar().schemeButton()).getHeight(), FLOAT_NOISE,
                "schemeButton is a 28px control inside the 40px toolbar");
        assertEquals("RemoveUseless", onFxThread(() -> toolbar().schemeButton().getText()),
                "default scheme starts on RemoveUseless to preserve the -M 99.0 toolbar invariant");
        assertEquals(HostedPanelHost.Mode.CLOSED,
                onFxThread(() -> host().modeOf(editor().hostedPanel())));

        long windowsBefore = onFxThread(() -> Window.getWindows().stream().filter(Window::isShowing).count());
        onFxThread(() -> toolbar().schemeButton().fire());
        SchemePicker picker = toolbar().schemePicker();
        assertTrue(onFxThread(() -> picker.isShowing()),
                "clicking schemeButton opens the built-in scheme list");

        List<String> expectedBuiltinClasses = OptionCatalog.builtinSchemes().stream()
                .map(SchemeDescriptor::className)
                .toList();
        for (String fqcn : expectedBuiltinClasses) {
            assertNotNull(picker.itemFor(fqcn), "picker must include " + fqcn);
        }

        // Verify the open in-scene SchemePicker spawns no extra Window and stays off-screen.
        assertEquals(windowsBefore, onFxThread(() -> Window.getWindows().stream().filter(Window::isShowing).count()),
                "scheme picker must render inside the scene without creating a popup Window");
        Bounds menuScreenBounds = onFxThread(() -> {
            layOut();
            return picker.menuRegion().localToScreen(picker.menuRegion().getLayoutBounds());
        });
        assertFalse(onFxThread(() -> HiddenWindowTest.overlapsAScreen(new Rectangle2D(
                menuScreenBounds.getMinX(),
                menuScreenBounds.getMinY(),
                menuScreenBounds.getWidth(),
                menuScreenBounds.getHeight()))),
                "off-screen scheme picker overlay must not overlap any visible screen");

        // Escape and clicking outside on the scrim dismiss the overlay cleanly.
        onFxThread(() -> Event.fireEvent(picker.menuRegion(), new KeyEvent(
                KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false)));
        assertFalse(onFxThread(() -> picker.isShowing()), "Escape must close the scheme picker");

        onFxThread(() -> toolbar().schemeButton().fire());
        assertTrue(onFxThread(() -> picker.isShowing()));
        onFxThread(() -> Event.fireEvent(picker.region(), new MouseEvent(
                MouseEvent.MOUSE_CLICKED,
                0, 0, 0, 0,
                MouseButton.PRIMARY, 1,
                false, false, false, false,
                true, false, false,
                true, false, false,
                null)));
        assertFalse(onFxThread(() -> picker.isShowing()),
                "clicking outside on the scrim must close the scheme picker");

        onFxThread(() -> toolbar().schemeButton().fire());
        Button j48Item = picker.itemFor("weka.classifiers.trees.J48");
        onFxThread(j48Item::fire);

        assertFalse(onFxThread(() -> picker.isShowing()));
        assertEquals("weka.classifiers.trees.J48",
                onFxThread(() -> toolbar().scheme().className()));
        assertEquals("J48", onFxThread(() -> toolbar().schemeButton().getText()));
        assertEquals("-C 0.25 -M 2", onFxThread(() -> toolbar().optionField().getText()));
        assertEquals(HostedPanelHost.Mode.DOCKED,
                onFxThread(() -> host().modeOf(editor().hostedPanel())));
        assertFalse(onFxThread(OptionsEditorTest::hasAnyModalWindow),
                "OptionsEditor must never open a modal dialog");
    }

    @Test
    @DisplayName("renders forms for J48, RandomForest, SMO, and RemoveUseless with all OptionKinds")
    void rendersFormsForAllFourKeySchemes() throws Exception {
        onFxThread(() -> host().openDocked(editor().hostedPanel()));

        // 1. RemoveUseless (DOUBLE)
        selectScheme("weka.filters.unsupervised.attribute.RemoveUseless");
        TextField ruMaxVar = assertControl(TextField.class, "M");
        assertEquals("99.0", onFxThread(() -> ruMaxVar.getText()));

        // 2. J48 (DOUBLE, INT, BOOLEAN, plus collapsed advanced section)
        selectScheme("weka.classifiers.trees.J48");
        assertControl(TextField.class, "C");
        assertControl(TextField.class, "M");
        assertControl(CheckBox.class, "U");
        assertControl(CheckBox.class, "R");
        assertControl(CheckBox.class, "B");
        assertNotNull(onFxThread(() -> editor().advancedHeader()));
        assertFalse(onFxThread(() -> editor().advancedExpandedProperty().get()));
        onFxThread(() -> editor().advancedExpandedProperty().set(true));
        assertControl(TextField.class, "N");

        // 3. RandomForest (INT, BOOLEAN, DOUBLE)
        selectScheme("weka.classifiers.trees.RandomForest");
        TextField rfTrees = assertControl(TextField.class, "I");
        assertEquals("100", onFxThread(() -> rfTrees.getText()));
        assertControl(TextField.class, "K");
        assertControl(TextField.class, "depth");
        assertControl(TextField.class, "S");
        assertControl(TextField.class, "P");

        // 4. SMO (DOUBLE, mono NESTED_SCHEME for -K and -calibrator, CHOICE combo for -N, BOOLEAN -M)
        selectScheme("weka.classifiers.functions.SMO");
        assertControl(TextField.class, "C");
        TextField kernelField = assertControl(TextField.class, "K");
        TextField calibratorField = assertControl(TextField.class, "calibrator");
        @SuppressWarnings("unchecked")
        ComboBox<OptionChoice> filterCombo = assertControl(ComboBox.class, "N");
        assertControl(CheckBox.class, "M");

        assertTrue(onFxThread(() -> kernelField.getStyleClass().contains("waka-mono")),
                "SMO -K must render as a mono text field");
        assertTrue(onFxThread(() -> calibratorField.getStyleClass().contains("waka-mono")),
                "SMO -calibrator must render as a mono text field");

        String kernelFontFamily = onFxThread(() -> {
            layOut();
            return kernelField.getFont().getFamily();
        });
        assertNotEquals(SILENT_FALLBACK_FAMILY, kernelFontFamily,
                "SMO -K mono font must not fall back silently to System");
        assertTrue(MONO_FAMILIES.contains(kernelFontFamily),
                "SMO -K resolved to " + kernelFontFamily + " instead of " + MONO_FAMILIES);
        assertEquals(3, onFxThread(() -> filterCombo.getItems().size()));
        assertTrue(onFxThread(() -> kernelField.getText().contains("PolyKernel")));
    }

    @Test
    @DisplayName("editing form checkboxes, numbers, choices, and nested mono fields updates toolbar option string")
    void editingFormUpdatesToolbarOptionString() throws Exception {
        onFxThread(() -> host().openDocked(editor().hostedPanel()));
        selectScheme("weka.classifiers.trees.J48");

        CheckBox binarySplits = assertControl(CheckBox.class, "B");
        TextField minLeaf = assertControl(TextField.class, "M");
        TextField confidence = assertControl(TextField.class, "C");

        onFxThread(() -> binarySplits.setSelected(true));
        assertEquals("-B -C 0.25 -M 2", onFxThread(() -> toolbar().optionField().getText()));
        assertTrue(onFxThread(() -> editor().isRowModified("B")));

        onFxThread(() -> minLeaf.setText("5"));
        assertEquals("-B -C 0.25 -M 5", onFxThread(() -> toolbar().optionField().getText()));
        assertTrue(onFxThread(() -> editor().isRowModified("M")));

        onFxThread(() -> confidence.setText("0.15"));
        assertEquals("-B -C 0.15 -M 5", onFxThread(() -> toolbar().optionField().getText()));

        // Reset a single row back to default
        Button resetM = onFxThread(() -> editor().resetButtonFor("M"));
        assertFalse(onFxThread(resetM::isDisabled));
        onFxThread(resetM::fire);
        assertEquals("2", onFxThread(() -> minLeaf.getText()));
        assertFalse(onFxThread(() -> editor().isRowModified("M")));
        assertEquals("-B -C 0.15 -M 2", onFxThread(() -> toolbar().optionField().getText()));

        // Reset all options back to defaults
        onFxThread(() -> editor().resetAllButton().fire());
        assertEquals("-C 0.25 -M 2", onFxThread(() -> toolbar().optionField().getText()));
        assertFalse(onFxThread(binarySplits::isSelected));

        // SMO combo and mono -K field
        selectScheme("weka.classifiers.functions.SMO");
        @SuppressWarnings("unchecked")
        ComboBox<OptionChoice> filterCombo = assertControl(ComboBox.class, "N");
        TextField kernelField = assertControl(TextField.class, "K");

        onFxThread(() -> filterCombo.setValue(filterCombo.getItems().get(1)));
        assertTrue(onFxThread(() -> toolbar().optionField().getText().contains("-N 1")));

        onFxThread(() -> kernelField.setText(
                "weka.classifiers.functions.supportVector.RBFKernel -G 0.5"));
        // Weka normalises the nested kernel and adds its defaults (e.g. "-C 250007"), so check
        // the parts the user typed rather than the exact text.
        String withKernel = onFxThread(() -> toolbar().optionField().getText());
        assertTrue(withKernel.contains("weka.classifiers.functions.supportVector.RBFKernel"), withKernel);
        assertTrue(withKernel.contains("-G 0.5"), withKernel);
    }

    @Test
    @DisplayName("typing into the toolbar option string updates the form on Enter and on focus lost")
    void typingOptionStringUpdatesFormOnEnterAndFocusLost() throws Exception {
        onFxThread(() -> host().openDocked(editor().hostedPanel()));
        selectScheme("weka.classifiers.trees.J48");

        TextField confidence = assertControl(TextField.class, "C");
        TextField minLeaf = assertControl(TextField.class, "M");
        CheckBox binarySplits = assertControl(CheckBox.class, "B");
        CheckBox unpruned = assertControl(CheckBox.class, "U");

        // Commit via Enter (ActionEvent)
        onFxThread(() -> {
            toolbar().optionField().setText("-C 0.15 -M 7 -B");
            Event.fireEvent(toolbar().optionField(), new ActionEvent());
        });

        assertEquals("0.15", onFxThread(() -> confidence.getText()));
        assertEquals("7", onFxThread(() -> minLeaf.getText()));
        assertTrue(onFxThread(binarySplits::isSelected));
        assertFalse(onFxThread(unpruned::isSelected));
        assertFalse(onFxThread(() -> toolbar().errorRegion().isVisible()));

        // Commit via focus lost
        onFxThread(() -> {
            toolbar().optionField().requestFocus();
            toolbar().optionField().setText("-C 0.30 -M 4");
        });
        onFxThread(() -> shell().documentContent().requestFocus());

        assertEquals("0.3", onFxThread(() -> confidence.getText()));
        assertEquals("4", onFxThread(() -> minLeaf.getText()));
        assertFalse(onFxThread(binarySplits::isSelected));
    }

    @Test
    @DisplayName("invalid option strings and invalid nested/numeric fields show inline errors without popups")
    void invalidInputsShowInlineErrorsWithoutPopups() throws Exception {
        onFxThread(() -> host().openDocked(editor().hostedPanel()));
        selectScheme("weka.classifiers.trees.J48");

        // Invalid CLI string in toolbar optionField
        onFxThread(() -> {
            toolbar().optionField().setText("-M notANumber");
            Event.fireEvent(toolbar().optionField(), new ActionEvent());
        });

        TextField minLeaf = assertControl(TextField.class, "M");
        assertTrue(onFxThread(() -> toolbar().errorRegion().isVisible()),
                "invalid option string must show inline error strip below toolbar option field");
        assertFalse(onFxThread(() -> toolbar().errorLabel().getText().isBlank()));
        assertTrue(onFxThread(() -> toolbar().optionField().getStyleClass().contains("waka-input-error")));
        assertTrue(onFxThread(() -> editor().cliErrorLabel().isVisible()));
        assertEquals("2", onFxThread(() -> minLeaf.getText()),
                "invalid CLI input must not corrupt existing form values");
        assertFalse(onFxThread(OptionsEditorTest::hasAnyModalWindow));

        // Recovering with valid CLI clears inline error
        onFxThread(() -> {
            toolbar().optionField().setText("-C 0.25 -M 3");
            Event.fireEvent(toolbar().optionField(), new ActionEvent());
        });
        assertFalse(onFxThread(() -> toolbar().errorRegion().isVisible()));
        assertFalse(onFxThread(() -> editor().cliErrorLabel().isVisible()));
        assertEquals("3", onFxThread(() -> minLeaf.getText()));

        // Invalid numeric field inside form shows inline error under that field
        onFxThread(() -> minLeaf.setText("badInt"));
        Label minLeafError = onFxThread(() -> editor().errorLabelFor("M"));
        assertTrue(onFxThread(minLeafError::isVisible));
        assertFalse(onFxThread(() -> minLeafError.getText().isBlank()));
        assertEquals("-C 0.25 -M 3", onFxThread(() -> toolbar().optionField().getText()),
                "invalid form input must not push broken value into toolbar");

        // Invalid nested scheme in SMO -K shows inline error under -K
        selectScheme("weka.classifiers.functions.SMO");
        TextField kernelField = assertControl(TextField.class, "K");
        onFxThread(() -> kernelField.setText("com.example.NonExistentKernel"));
        Label kernelError = onFxThread(() -> editor().errorLabelFor("K"));
        assertTrue(onFxThread(kernelError::isVisible));
        assertTrue(onFxThread(() -> kernelError.getText().contains("-K")));
        assertFalse(onFxThread(OptionsEditorTest::hasAnyModalWindow));
    }

    @Test
    @DisplayName("HostedPanel transitions DOCKED -> POPOUT -> TAB -> CLOSED reparent the same OptionsEditor node")
    void hostedPanelTransitionsPreserveSameContentNodeAndStayOffScreen() throws Exception {
        HostedPanel panel = editor().hostedPanel();
        Region content = editor().region();

        onFxThread(() -> host().openDocked(panel));
        assertEquals(HostedPanelHost.Mode.DOCKED, onFxThread(() -> host().modeOf(panel)));
        assertSame(content, panel.content());

        onFxThread(() -> host().popOutButtonOf(panel).fire());
        assertEquals(HostedPanelHost.Mode.POPOUT, onFxThread(() -> host().modeOf(panel)));
        Stage popoutStage = onFxThread(() -> host().popoutStage(panel));
        assertNotNull(popoutStage);
        assertEquals(WakaApplication.OFFSCREEN_X, onFxThread(popoutStage::getX), FLOAT_NOISE);
        assertEquals(WakaApplication.OFFSCREEN_Y, onFxThread(popoutStage::getY), FLOAT_NOISE);
        assertSame(content, panel.content());

        onFxThread(() -> host().openAsTabButtonOf(panel).fire());
        assertEquals(HostedPanelHost.Mode.TAB, onFxThread(() -> host().modeOf(panel)));
        DocumentTab tab = onFxThread(() -> host().tabOf(panel));
        assertNotNull(tab);
        assertSame(content, panel.content());

        onFxThread(() -> host().closeButtonOf(panel).fire());
        assertEquals(HostedPanelHost.Mode.CLOSED, onFxThread(() -> host().modeOf(panel)));
    }

    @Test
    @DisplayName("app/src/main/java contains zero weka.* imports")
    void appSourcesContainZeroWekaImports() throws IOException {
        Path appMainJava = resolveAppMainJava();
        List<Path> files;
        try (Stream<Path> walk = Files.walk(appMainJava)) {
            files = walk.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".java"))
                    .sorted()
                    .toList();
        }
        assertFalse(files.isEmpty());
        for (Path file : files) {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                assertFalse(trimmed.startsWith("import weka."),
                        "Forbidden weka import in app: " + file + " -> " + trimmed);
            }
        }
    }

    @Test
    @DisplayName("writes S02-T03 review pictures for J48, SMO, and toolbar scheme selector in light and dark")
    void writesTheReviewPictures() throws Exception {
        HostedPanel panel = editor().hostedPanel();

        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
                host().openDocked(panel);
            });
            String theme = mode.name().toLowerCase(Locale.ROOT);

            selectScheme("weka.classifiers.trees.J48");
            Image j48Window = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            writePicture(j48Window, "s02-t03-options-j48-window-" + theme);

            Bounds toolbarBounds = boundsOf(toolbar().region());
            Image toolbarMagnified = onFxThread(() -> ShellSnapshot.magnified(
                    application.root(), toolbarBounds, 4.0));
            writePicture(toolbarMagnified, "s02-t03-toolbar-scheme-4x-" + theme);

            selectScheme("weka.classifiers.functions.SMO");
            Image smoWindow = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            writePicture(smoWindow, "s02-t03-options-smo-window-" + theme);

            onFxThread(() -> host().close(panel));
        }
    }

    @Test
    @DisplayName("shows inline warnings when Weka drops or modifies options without blocking Apply or opening dialogs")
    void showsInlineWarningsForDroppedAndAdjustedOptionsAndCapturesSnapshots() throws Exception {
        HostedPanel panel = editor().hostedPanel();
        onFxThread(() -> host().openDocked(panel));

        // 1. J48 -U -C 0.1 drops -C
        selectScheme("weka.classifiers.trees.J48");
        onFxThread(() -> {
            toolbar().optionField().setText("-U -C 0.1");
            Event.fireEvent(toolbar().optionField(), new ActionEvent());
        });

        assertTrue(onFxThread(() -> toolbar().warningRegion().isVisible()),
                "toolbar warning strip must appear when Weka drops -C");
        assertFalse(onFxThread(() -> toolbar().errorRegion().isVisible()));
        assertFalse(onFxThread(() -> toolbar().warningLabel().getText().isBlank()));
        assertTrue(onFxThread(() -> toolbar().optionField().getStyleClass().contains("waka-input-warn")));
        assertFalse(onFxThread(() -> toolbar().optionField().getText().contains("-C")));
        assertFalse(onFxThread(() -> toolbar().applyButton().isDisabled()));

        Label cWarning = onFxThread(() -> editor().warningLabelFor("C"));
        assertNotNull(cWarning);
        assertTrue(onFxThread(cWarning::isVisible),
                "field warning label for -C must appear in OptionsEditor");
        assertTrue(onFxThread(() -> cWarning.getText().contains("-C")));
        assertTrue(onFxThread(() -> cWarning.getText().contains("0.1")));
        assertTrue(onFxThread(() -> editor().cliWarningLabel().isVisible()));
        List<OptionWarning> j48Warnings = onFxThread(() -> editor().activeWarnings());
        assertEquals(1, j48Warnings.size());
        assertEquals("C", j48Warnings.getFirst().flag());
        assertFalse(onFxThread(OptionsEditorTest::hasAnyModalWindow));

        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
            });
            Image j48WarnShot = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            writePicture(j48WarnShot,
                    "s03-t05b-warning-j48-window-" + mode.name().toLowerCase(Locale.ROOT));
        }

        // 2. RemoveUseless -M 50.5 adjusts to -M 50.0
        selectScheme("weka.filters.unsupervised.attribute.RemoveUseless");
        assertFalse(onFxThread(() -> toolbar().warningRegion().isVisible()),
                "switching schemes must clear prior option warnings");

        onFxThread(() -> {
            toolbar().optionField().setText("-M 50.5");
            Event.fireEvent(toolbar().optionField(), new ActionEvent());
        });

        assertTrue(onFxThread(() -> toolbar().warningRegion().isVisible()),
                "toolbar warning strip must appear when Weka rounds -M 50.5");
        assertEquals("-M 50.0", onFxThread(() -> toolbar().optionField().getText()),
                "toolbar optionField must show Weka's effective -M 50.0 string");

        Label mWarning = onFxThread(() -> editor().warningLabelFor("M"));
        assertNotNull(mWarning);
        assertTrue(onFxThread(mWarning::isVisible));
        assertTrue(onFxThread(() -> mWarning.getText().contains("50.5")));
        assertTrue(onFxThread(() -> mWarning.getText().contains("50.0")));
        assertFalse(onFxThread(OptionsEditorTest::hasAnyModalWindow));

        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
            });
            Image ruWarnShot = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            writePicture(ruWarnShot,
                    "s03-t05b-warning-removeuseless-window-" + mode.name().toLowerCase(Locale.ROOT));
        }

        // 3. Direct form edits also surface and clear inline warnings
        TextField maxVarField = assertControl(TextField.class, "M");
        onFxThread(() -> maxVarField.setText("42.7"));
        assertEquals("-M 42.0", onFxThread(() -> toolbar().optionField().getText()));
        assertTrue(onFxThread(() -> toolbar().warningRegion().isVisible()));
        assertTrue(onFxThread(mWarning::isVisible));

        onFxThread(() -> maxVarField.setText("42.0"));
        assertFalse(onFxThread(() -> toolbar().warningRegion().isVisible()));
        assertFalse(onFxThread(mWarning::isVisible));
    }

    private void selectScheme(String className) throws Exception {
        SchemeDescriptor scheme = OptionCatalog.describe(className);
        onFxThread(() -> toolbar().schemeProperty().set(scheme));
    }

    private <T extends Node> T assertControl(Class<T> expectedType, String flag) throws Exception {
        Node control = onFxThread(() -> editor().controlFor(flag));
        assertNotNull(control, "Expected form control for -" + flag);
        return assertInstanceOf(expectedType, control);
    }

    private static boolean hasAnyModalWindow() {
        return Window.getWindows().stream()
                .filter(Window::isShowing)
                .anyMatch(w -> w instanceof Stage s && s.getModality() != Modality.NONE);
    }

    private static void writePicture(Image image, String name) throws Exception {
        Path file = ShellSnapshot.write(image, name);
        assertTrue(Files.exists(file), name + " was not written");
        assertTrue(Files.size(file) > 0, name + " was written empty");
    }

    private static Path resolveAppMainJava() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.isDirectory(cwd.resolve("src/main/java"))) {
            return cwd.resolve("src/main/java");
        }
        if (Files.isDirectory(cwd.resolve("app/src/main/java"))) {
            return cwd.resolve("app/src/main/java");
        }
        throw new IllegalStateException("Could not locate app/src/main/java from " + cwd);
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

    private OptionsEditor editor() {
        return application.optionsEditor();
    }
}
