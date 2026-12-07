package waka.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javafx.event.Event;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import waka.app.options.SchemePicker;
import waka.app.packages.PackageDetailView;
import waka.app.packages.PackageLogView;
import waka.app.packages.PackagesSideView;
import waka.app.settings.SettingsView;
import waka.app.shell.BottomPanelProvider;
import waka.app.shell.ExplorerTask;
import waka.app.shell.HostedPanelHost;
import waka.app.shell.RailMode;
import waka.app.shell.ShellFrame;
import waka.app.shell.Toolbar;
import waka.app.tasks.ClassifyView;
import waka.app.tasks.SelectAttributesView;
import waka.core.i18n.Strings;
import waka.core.options.OptionCatalog;
import waka.core.options.SchemeCategory;
import waka.core.packages.DependencyPreview;
import waka.core.packages.PackageEnvironmentInfo;
import waka.core.packages.PackageInfo;
import waka.core.packages.PackageState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end offline tests for S05-T02: hybrid Packages UI ({@link PackagesSideView} +
 * {@link PackageDetailView}), live {@link PackageLogView}, hot {@link SchemePicker} &amp;
 * {@link SelectAttributesView} refresh without restart, {@link SettingsView} {@code WEKA_HOME}/props
 * card, non-modal {@code UndoToast} for unload/uninstall, and Light/Dark {@link ShellSnapshot}
 * captures.
 */
class PackagesViewTest extends OffScreenApplicationTest {

    @Test
    @DisplayName("verifies Settings WEKA_HOME/props, hybrid Packages UI, live Package Log, hot SchemePicker Classify, and UndoToast")
    void verifiesPackagesHybridFlowHotCatalogRefreshSettingsAndSnapshots(@TempDir Path tempDir)
            throws Exception {
        // 1. Verify isolated wekaHome() and SettingsView WEKA_HOME / effectiveProps
        PackageEnvironmentInfo envInfo = application.packageService().environmentInfo();
        Path expectedWekaHome = wekaHome().toAbsolutePath().normalize();
        assertEquals(expectedWekaHome, envInfo.wekaHome());
        assertTrue(envInfo.offlineMode());

        SettingsView settings = application.settingsView();
        assertEquals(expectedWekaHome.toString(),
                onFxThread(() -> settings.wekaHomeField().getText()));
        List<String> propLines = onFxThread(() -> settings.wekaPropsRegion().lookupAll(".label").stream()
                .filter(Label.class::isInstance)
                .map(Label.class::cast)
                .map(Label::getText)
                .toList());
        assertTrue(propLines.stream().anyMatch(s -> s.contains("WEKA_HOME") && s.contains(expectedWekaHome.toString())),
                "effectiveProps must show WEKA_HOME, got: " + propLines);
        assertTrue(propLines.stream().anyMatch(s -> s.contains("waka.offline") && s.contains("true")),
                "effectiveProps must show waka.offline = true, got: " + propLines);

        onFxThread(() -> {
            shell().rail().activeModeProperty().set(RailMode.SETTINGS);
            shell().openSettings();
        });
        captureSnapshots("s05-t02-settings-wekahome");
        onFxThread(() -> host().close(settings.hostedPanel()));

        // 2. Seed offline repCache + synthetic classifier ZIPs inside isolated wekaHome()
        TestPackageZipBuilder.SeededEnvironment seeded =
                TestPackageZipBuilder.seedOfflineEnvironment(wekaHome(), tempDir);

        // Switch to PACKAGES mode and verify Package Log starts in empty state
        // Loading installed packages at startup already writes to the log, so clear it first:
        // everything checked below must come from the install activity in this test.
        PackageLogView logView = shell().bottomPanel().packageLogView();
        onFxThread(() -> logView.clearButton().fire());
        assertFalse(onFxThread(() -> logView.outputArea().isVisible()),
                "Package Log shows its empty state after Clear");

        onFxThread(() -> Event.fireEvent(shell().rail().item(RailMode.PACKAGES), mouseClick()));
        assertEquals(RailMode.PACKAGES, onFxThread(() -> shell().rail().activeMode()));

        PackagesSideView sideView = application.packagesSideView();
        onFxThread(() -> sideView.refreshButton().fire());
        waitUntil(() -> onFxThread(() ->
                !sideView.isBusy() && sideView.packages().size() == 3), 15_000);

        String diagnostics = "wekaHome=" + wekaHome() + " onDisk=" + java.util.Arrays.toString(wekaHome().resolve("packages").toFile().list()) + " sysWekaHome=" + System.getProperty("WEKA_HOME") + " packages=" + onFxThread(() -> sideView.packages())
                + " log=" + onFxThread(() -> logView.outputArea().getText());
        for (String pkgName : List.of(
                TestPackageZipBuilder.ECHO_PKG,
                TestPackageZipBuilder.DEP_PKG,
                TestPackageZipBuilder.THIRD_PKG)) {
            assertEquals(Strings.get("packages.state.available"),
                    onFxThread(() -> sideView.stateBadgeFor(pkgName).getText()),
                    diagnostics);
        }

        // 3. Open PackageDetailView non-modally for offlineDepPkg, test version pinning + preview
        onFxThread(() -> Event.fireEvent(
                sideView.rowFor(TestPackageZipBuilder.DEP_PKG), mouseClick()));
        PackageDetailView detailView = application.packageDetailView();
        assertEquals(HostedPanelHost.Mode.DOCKED,
                onFxThread(() -> host().modeOf(detailView.hostedPanel())));
        assertFalse(onFxThread(PackagesViewTest::hasAnyModalWindow),
                "PackageDetailView must open as a non-modal HostedPanel");

        List<String> versions = onFxThread(() -> List.copyOf(detailView.versionCombo().getItems()));
        assertTrue(versions.contains("1.0.0") && versions.contains("1.1.0"),
                "Expected both 1.0.0 and 1.1.0 in version pin combo, got: " + versions);

        onFxThread(() -> detailView.versionCombo().setValue("1.0.0"));
        DependencyPreview preview100 = onFxThread(() -> detailView.currentPreview().orElseThrow());
        assertEquals("1.0.0", preview100.targetVersion());
        assertTrue(preview100.toInstall().stream()
                .anyMatch(d -> TestPackageZipBuilder.ECHO_PKG.equals(d.packageName()) && !d.satisfied()),
                "Dependency preview for offlineDepPkg 1.0.0 must require offlineEchoPkg: " + preview100);

        onFxThread(() -> detailView.versionCombo().setValue("1.1.0"));
        DependencyPreview preview110 = onFxThread(() -> detailView.currentPreview().orElseThrow());
        assertEquals("1.1.0", preview110.targetVersion());

        // Pin back to 1.0.0 and click Install
        onFxThread(() -> detailView.versionCombo().setValue("1.0.0"));
        onFxThread(() -> detailView.installButton().fire());
        waitUntil(() -> onFxThread(() -> {
            PackageInfo dep = application.packageService()
                    .findPackage(TestPackageZipBuilder.DEP_PKG).orElse(null);
            return !detailView.isBusy()
                    && dep != null
                    && dep.state() == PackageState.INSTALLED_LOADED
                    && "1.0.0".equals(dep.installedVersion());
        }), 25_000);

        PackageInfo echoInstalled = application.packageService()
                .findPackage(TestPackageZipBuilder.ECHO_PKG).orElseThrow();
        assertEquals(PackageState.INSTALLED_LOADED, echoInstalled.state());
        assertTrue(echoInstalled.providedClasses().contains(TestPackageZipBuilder.ECHO_CLASS));

        // Verify providedClasses renders in Consolas mono inside PackageDetailView
        List<Label> providedLabels = onFxThread(() -> detailView.providedClassesRegion()
                .lookupAll(".waka-package-provided-class").stream()
                .filter(Label.class::isInstance)
                .map(Label.class::cast)
                .toList());
        assertTrue(providedLabels.stream()
                .anyMatch(lbl -> TestPackageZipBuilder.DEP_CLASS.equals(lbl.getText())));
        assertTrue(onFxThread(() -> providedLabels.getFirst().getStyleClass().contains("waka-mono")));

        // Verify Package Log received real install logs via PackageService.addLogSink
        onFxThread(() -> shell().bottomPanel().activeProviderProperty()
                .set(BottomPanelProvider.PACKAGE_LOG));
        assertTrue(onFxThread(() -> logView.outputArea().isVisible()));
        assertTrue(onFxThread(() -> logView.outputArea().getStyleClass().contains("waka-mono")));
        String logText = onFxThread(() -> logView.outputArea().getText());
        assertFalse(logText.isBlank(), "Package Log must capture install output");
        assertTrue(logText.contains(TestPackageZipBuilder.DEP_PKG),
                "Expected package name in Package Log, was:\n" + logText);

        // 4. Click Unload on offlineDepPkg -> 0 modal -> UndoToast -> Undo restores load
        onFxThread(() -> detailView.loadToggleButton().fire());
        waitUntil(() -> onFxThread(() -> {
            PackageInfo dep = application.packageService()
                    .findPackage(TestPackageZipBuilder.DEP_PKG).orElse(null);
            return !detailView.isBusy()
                    && dep != null
                    && dep.state() == PackageState.INSTALLED_NOT_LOADED;
        }), 15_000);
        assertFalse(onFxThread(PackagesViewTest::hasAnyModalWindow),
                "Unloading a package must never open a modal dialog");
        assertTrue(onFxThread(() -> shell().undoToast().isShowing()),
                "Unloading a package must show non-modal UndoToast");

        // Verify 3 states + filters + search while all 3 states exist simultaneously
        assertEquals(Strings.get("packages.state.installedLoaded"),
                onFxThread(() -> sideView.stateBadgeFor(TestPackageZipBuilder.ECHO_PKG).getText()));
        assertEquals(Strings.get("packages.state.installedNotLoaded"),
                onFxThread(() -> sideView.stateBadgeFor(TestPackageZipBuilder.DEP_PKG).getText()));
        assertEquals(Strings.get("packages.state.available"),
                onFxThread(() -> sideView.stateBadgeFor(TestPackageZipBuilder.THIRD_PKG).getText()));
        assertTrue(onFxThread(() -> sideView.stateBadgeFor(TestPackageZipBuilder.ECHO_PKG)
                .getStyleClass().contains("waka-package-badge-loaded")));
        assertTrue(onFxThread(() -> sideView.stateBadgeFor(TestPackageZipBuilder.DEP_PKG)
                .getStyleClass().contains("waka-package-badge-unloaded")));
        assertTrue(onFxThread(() -> sideView.stateBadgeFor(TestPackageZipBuilder.THIRD_PKG)
                .getStyleClass().contains("waka-package-badge-available")));

        onFxThread(() -> sideView.stateFilterCombo().setValue(PackagesSideView.StateFilter.INSTALLED));
        assertEquals(List.of(TestPackageZipBuilder.ECHO_PKG),
                onFxThread(() -> sideView.packages().stream().map(PackageInfo::name).toList()));

        onFxThread(() -> sideView.stateFilterCombo().setValue(PackagesSideView.StateFilter.NOT_LOADED));
        assertEquals(List.of(TestPackageZipBuilder.DEP_PKG),
                onFxThread(() -> sideView.packages().stream().map(PackageInfo::name).toList()));

        onFxThread(() -> sideView.stateFilterCombo().setValue(PackagesSideView.StateFilter.AVAILABLE));
        assertEquals(List.of(TestPackageZipBuilder.THIRD_PKG),
                onFxThread(() -> sideView.packages().stream().map(PackageInfo::name).toList()));

        onFxThread(() -> {
            sideView.stateFilterCombo().setValue(PackagesSideView.StateFilter.ALL);
            sideView.searchField().setText("Echo");
        });
        assertEquals(List.of(TestPackageZipBuilder.ECHO_PKG),
                onFxThread(() -> sideView.packages().stream().map(PackageInfo::name).toList()));
        onFxThread(() -> sideView.searchField().setText(""));
        assertEquals(3, onFxThread(() -> sideView.packages().size()));

        // Undo unload via UndoToast
        onFxThread(() -> shell().undoToast().undoButton().fire());
        waitUntil(() -> onFxThread(() -> {
            PackageInfo dep = application.packageService()
                    .findPackage(TestPackageZipBuilder.DEP_PKG).orElse(null);
            return !detailView.isBusy()
                    && dep != null
                    && dep.state() == PackageState.INSTALLED_LOADED;
        }), 15_000);

        // Unload again briefly (toast dismissed) so Light/Dark snapshots capture all 3 states cleanly
        onFxThread(() -> detailView.loadToggleButton().fire());
        waitUntil(() -> onFxThread(() -> {
            PackageInfo dep = application.packageService()
                    .findPackage(TestPackageZipBuilder.DEP_PKG).orElse(null);
            return !detailView.isBusy()
                    && dep != null
                    && dep.state() == PackageState.INSTALLED_NOT_LOADED;
        }), 15_000);
        onFxThread(() -> shell().undoToast().dismiss());
        captureSnapshots("s05-t02-packages-window");

        // Close Packages detail panel and open iris.arff without restarting
        onFxThread(() -> host().close(detailView.hostedPanel()));

        Path irisPath = TestPackageZipBuilder.copyIrisDataset(tempDir);
        application.openDataset(irisPath).get(15, TimeUnit.SECONDS);

        onFxThread(() -> shell().segmentedBar().activeTaskProperty().set(ExplorerTask.CLASSIFY));

        // 5. Open SchemePicker -> verify OfflineEchoClassifier appeared dynamically -> select & Apply
        SchemePicker picker = toolbar().schemePicker();
        onFxThread(() -> toolbar().schemeButton().fire());
        assertTrue(onFxThread(picker::isShowing));
        Button echoItem = onFxThread(() -> picker.itemFor(TestPackageZipBuilder.ECHO_CLASS));
        assertNotNull(echoItem, "SchemePicker must dynamically include OfflineEchoClassifier without restart");
        onFxThread(echoItem::fire);

        assertEquals(TestPackageZipBuilder.ECHO_CLASS,
                onFxThread(() -> toolbar().scheme().className()));
        onFxThread(() -> toolbar().applyButton().fire());
        waitUntil(() -> !onFxThread(() -> toolbar().isRunning()), 25_000);

        ClassifyView classifyView = ClassifyView.class.cast(
                application.workspace().taskView(ExplorerTask.CLASSIFY).orElseThrow());
        String classifyOutput = onFxThread(() -> classifyView.outputPanel().verbatimArea().getText());
        assertTrue(classifyOutput.contains("OfflineEchoClassifier"),
                "Expected OfflineEchoClassifier output, got:\n" + classifyOutput);
        assertTrue(classifyOutput.contains("Correctly Classified Instances"),
                "Expected evaluation summary, got:\n" + classifyOutput);

        // Also check SelectAttributesView.refreshSearchSchemes preserves valid selection
        onFxThread(() -> shell().segmentedBar().activeTaskProperty()
                .set(ExplorerTask.SELECT_ATTRIBUTES));
        SelectAttributesView selectAttr = SelectAttributesView.class.cast(
                application.workspace().taskView(ExplorerTask.SELECT_ATTRIBUTES).orElseThrow());
        assertNotNull(onFxThread(() -> selectAttr.searchSchemeCombo().getValue()));
        String searchBefore = onFxThread(() -> selectAttr.searchSchemeCombo().getValue().className());
        onFxThread(selectAttr::refreshSearchSchemes);
        assertEquals(searchBefore,
                onFxThread(() -> selectAttr.searchSchemeCombo().getValue().className()));

        onFxThread(() -> shell().segmentedBar().activeTaskProperty().set(ExplorerTask.CLASSIFY));
        onFxThread(() -> {
            Button item = toolbar().schemePicker().itemFor(TestPackageZipBuilder.ECHO_CLASS);
            assertNotNull(item);
            item.fire();
        });
        assertEquals(TestPackageZipBuilder.ECHO_CLASS,
                onFxThread(() -> toolbar().scheme().className()));

        // 6. Uninstall offlineEchoPkg -> hot fallback to J48 + 0 modal + UndoToast restores it
        onFxThread(() -> {
            Event.fireEvent(sideView.rowFor(TestPackageZipBuilder.ECHO_PKG), mouseClick());
            assertEquals(HostedPanelHost.Mode.DOCKED, host().modeOf(detailView.hostedPanel()));
            detailView.uninstallButton().fire();
        });
        waitUntil(() -> onFxThread(() -> {
            PackageInfo echo = application.packageService()
                    .findPackage(TestPackageZipBuilder.ECHO_PKG).orElse(null);
            return !detailView.isBusy()
                    && echo != null
                    && echo.state() == PackageState.AVAILABLE;
        }), 20_000);
        assertFalse(onFxThread(PackagesViewTest::hasAnyModalWindow),
                "Uninstalling a package must never open a modal dialog");
        assertTrue(onFxThread(() -> shell().undoToast().isShowing()),
                "Uninstalling a package must show UndoToast");

        // SchemePicker & Classify toolbar must revert from removed package classifier to default (J48)
        assertNull(onFxThread(() -> picker.itemFor(TestPackageZipBuilder.ECHO_CLASS)),
                "Uninstalled classifier must be removed from SchemePicker immediately");
        assertNotEquals(TestPackageZipBuilder.ECHO_CLASS,
                onFxThread(() -> toolbar().scheme().className()));
        assertEquals(OptionCatalog.defaultSchemeFor(SchemeCategory.CLASSIFIER).className(),
                onFxThread(() -> toolbar().scheme().className()));

        // Click Undo -> restores offlineEchoPkg and hot-registers OfflineEchoClassifier again
        onFxThread(() -> shell().undoToast().undoButton().fire());
        waitUntil(() -> onFxThread(() -> {
            PackageInfo echo = application.packageService()
                    .findPackage(TestPackageZipBuilder.ECHO_PKG).orElse(null);
            return !detailView.isBusy()
                    && echo != null
                    && echo.state() == PackageState.INSTALLED_LOADED
                    && picker.itemFor(TestPackageZipBuilder.ECHO_CLASS) != null;
        }), 25_000);

        // 7. Install local-only ZIP (not in repCache) -> Uninstall -> Undo restores via archive backup
        CompletableFuture<PackageInfo> localInstall = onFxThread(() -> {
            return sideView.installArchive(seeded.localOnlyZip());
        });
        localInstall.get(20, TimeUnit.SECONDS);
        waitUntil(() -> onFxThread(() -> {
            PackageInfo local = application.packageService()
                    .findPackage(TestPackageZipBuilder.LOCAL_PKG).orElse(null);
            return !sideView.isBusy()
                    && local != null
                    && local.state() == PackageState.INSTALLED_LOADED
                    && picker.itemFor(TestPackageZipBuilder.LOCAL_CLASS) != null;
        }), 15_000);

        onFxThread(() -> {
            Event.fireEvent(sideView.rowFor(TestPackageZipBuilder.LOCAL_PKG), mouseClick());
            detailView.uninstallButton().fire();
        });
        waitUntil(() -> onFxThread(() -> !detailView.isBusy()
                && application.packageService().findPackage(TestPackageZipBuilder.LOCAL_PKG).isEmpty()
                && shell().undoToast().isShowing()), 20_000);
        assertNull(onFxThread(() -> picker.itemFor(TestPackageZipBuilder.LOCAL_CLASS)));

        onFxThread(() -> shell().undoToast().undoButton().fire());
        waitUntil(() -> onFxThread(() -> {
            PackageInfo local = application.packageService()
                    .findPackage(TestPackageZipBuilder.LOCAL_PKG).orElse(null);
            return !detailView.isBusy()
                    && local != null
                    && local.state() == PackageState.INSTALLED_LOADED
                    && picker.itemFor(TestPackageZipBuilder.LOCAL_CLASS) != null;
        }), 25_000);

        // 8. Clear button in Package Log restores empty state
        onFxThread(() -> logView.clearButton().fire());
        assertFalse(onFxThread(() -> logView.outputArea().isVisible()));
        assertTrue(onFxThread(() -> logView.outputArea().getText().isEmpty()));
    }

    private void captureSnapshots(String baseName) throws Exception {
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
                layOut();
            });
            Image shot = onFxThread(() -> stage().getScene().snapshot(null));
            Path file = ShellSnapshot.write(
                    shot, baseName + "-" + mode.name().toLowerCase(Locale.ROOT));
            assertTrue(Files.exists(file), "Missing snapshot: " + file);
            assertTrue(Files.size(file) > 0, "Empty snapshot: " + file);
        }
    }

    private static boolean hasAnyModalWindow() {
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
