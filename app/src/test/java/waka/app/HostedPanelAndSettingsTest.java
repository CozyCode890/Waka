package waka.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import waka.app.settings.SettingsView;
import waka.app.shell.DocumentTab;
import waka.app.shell.HostedPanel;
import waka.app.shell.HostedPanelHost;
import waka.app.shell.RailMode;
import waka.app.shell.RailSide;
import waka.app.shell.ShellFrame;
import waka.core.i18n.Strings;
import waka.core.settings.AppSettings;
import waka.core.settings.SettingsStore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link HostedPanelHost} live reparenting across Docked, Pop-out, and Tab modes,
 * off-screen parking of pop-out stages, {@link SettingsView} live binding and persistence via
 * {@link SettingsStore}, and startup restoration of saved settings.
 */
class HostedPanelAndSettingsTest extends OffScreenApplicationTest {

    @Test
    @DisplayName("Settings opens from the bottom rail button and app.settings without modal dialogs")
    void settingsOpensFromRailPinAndCommand() throws Exception {
        HostedPanel settingsPanel = application.settingsView().hostedPanel();
        assertEquals(HostedPanelHost.Mode.CLOSED, onFxThread(() -> host().modeOf(settingsPanel)));

        onFxThread(() -> Event.fireEvent(shell().rail().item(RailMode.SETTINGS), mouseClick()));

        assertEquals(RailMode.SETTINGS, onFxThread(() -> shell().rail().activeMode()));
        assertEquals(HostedPanelHost.Mode.DOCKED, onFxThread(() -> host().modeOf(settingsPanel)));
        assertTrue(onFxThread(() -> application.settingsView().region().getScene() == stage().getScene()));
        assertFalse(onFxThread(() -> Window.getWindows().stream()
                .filter(Window::isShowing)
                .anyMatch(w -> w instanceof Stage s && s.getModality() != Modality.NONE)),
                "Settings must open inside a hosted panel, never as a modal dialog");

        onFxThread(() -> host().closeButtonOf(settingsPanel).fire());
        assertEquals(HostedPanelHost.Mode.CLOSED, onFxThread(() -> host().modeOf(settingsPanel)));

        assertTrue(onFxThread(() -> application.commands().execute("app.settings")));
        assertEquals(HostedPanelHost.Mode.DOCKED, onFxThread(() -> host().modeOf(settingsPanel)));
    }

    @Test
    @DisplayName("HostedPanel reparents the exact same content node across DOCKED -> POPOUT -> TAB -> CLOSED")
    void reparentsSameContentNodeAcrossAllThreeHosts() throws Exception {
        SettingsView settings = application.settingsView();
        HostedPanel panel = settings.hostedPanel();
        Region originalContent = settings.region();

        onFxThread(() -> host().openDocked(panel));
        assertEquals(HostedPanelHost.Mode.DOCKED, onFxThread(() -> host().modeOf(panel)));
        assertSame(originalContent, panel.content());
        assertSame(onFxThread(() -> stage().getScene()), onFxThread(originalContent::getScene));
        assertNotNull(onFxThread(() -> host().openAsTabButtonOf(panel)));
        assertNotNull(onFxThread(() -> host().popOutButtonOf(panel)));
        assertNotNull(onFxThread(() -> host().closeButtonOf(panel)));

        // DOCKED -> POPOUT via header button
        onFxThread(() -> host().popOutButtonOf(panel).fire());
        assertEquals(HostedPanelHost.Mode.POPOUT, onFxThread(() -> host().modeOf(panel)));

        Stage popoutStage = onFxThread(() -> host().popoutStage(panel));
        assertNotNull(popoutStage);
        assertTrue(onFxThread(popoutStage::isShowing));
        assertSame(originalContent, panel.content(), "pop-out must reparent the same content node");
        assertSame(onFxThread(popoutStage::getScene), onFxThread(originalContent::getScene));

        // Verify off-screen parking of the pop-out stage
        assertEquals(WakaApplication.OFFSCREEN_X, onFxThread(popoutStage::getX), FLOAT_NOISE,
                "pop-out stage must park off-screen at OFFSCREEN_X");
        assertEquals(WakaApplication.OFFSCREEN_Y, onFxThread(popoutStage::getY), FLOAT_NOISE,
                "pop-out stage must park off-screen at OFFSCREEN_Y");
        Rectangle2D popoutBounds = onFxThread(() -> new Rectangle2D(
                popoutStage.getX(),
                popoutStage.getY(),
                Math.max(1.0, Double.isFinite(popoutStage.getWidth()) ? popoutStage.getWidth() : 1.0),
                Math.max(1.0, Double.isFinite(popoutStage.getHeight()) ? popoutStage.getHeight() : 1.0)));
        assertFalse(onFxThread(() -> HiddenWindowTest.overlapsAScreen(popoutBounds)),
                "pop-out stage must never overlap any visible screen in automated tests");

        // POPOUT -> TAB via header button
        onFxThread(() -> host().openAsTabButtonOf(panel).fire());
        assertEquals(HostedPanelHost.Mode.TAB, onFxThread(() -> host().modeOf(panel)));
        assertFalse(onFxThread(popoutStage::isShowing), "pop-out stage must close after moving to tab");
        assertNull(onFxThread(() -> host().popoutStage(panel)));

        DocumentTab hostedTab = onFxThread(() -> host().tabOf(panel));
        assertNotNull(hostedTab);
        assertEquals(Strings.get("settings.title"), hostedTab.title());
        assertSame(hostedTab, onFxThread(() -> shell().documentTabs().activeTab()));
        assertSame(originalContent, panel.content(), "tab host must reparent the same content node");
        assertSame(onFxThread(() -> stage().getScene()), onFxThread(originalContent::getScene));

        // TAB -> CLOSED via header close button
        onFxThread(() -> host().closeButtonOf(panel).fire());
        assertEquals(HostedPanelHost.Mode.CLOSED, onFxThread(() -> host().modeOf(panel)));
        assertNull(onFxThread(() -> host().tabOf(panel)));
        assertFalse(onFxThread(() -> shell().documentTabs().tabs().contains(hostedTab)));
        assertNull(onFxThread(originalContent::getParent), "closed panel content must be detached");
        assertFalse(onFxThread(() -> shell().undoToast().isShowing()),
                "closing a hosted panel tab must not trigger dataset undo toast");

        // Closing via the DocumentTab X button also closes cleanly
        onFxThread(() -> host().openAsTab(panel));
        DocumentTab reopenedTab = onFxThread(() -> host().tabOf(panel));
        assertNotNull(reopenedTab);
        onFxThread(() -> Event.fireEvent(reopenedTab.closeHitTarget(), mouseClick()));
        assertEquals(HostedPanelHost.Mode.CLOSED, onFxThread(() -> host().modeOf(panel)));
        assertFalse(onFxThread(() -> shell().undoToast().isShowing()));
    }

    @Test
    @DisplayName("stop() closes any open pop-out stages")
    void stopClosesAllPopouts() throws Exception {
        HostedPanel panel = application.settingsView().hostedPanel();
        onFxThread(() -> host().popOut(panel));

        Stage popoutStage = onFxThread(() -> host().popoutStage(panel));
        assertNotNull(popoutStage);
        assertTrue(onFxThread(popoutStage::isShowing));

        onFxThread(() -> host().closeAllPopouts());
        assertFalse(onFxThread(popoutStage::isShowing));
        assertEquals(HostedPanelHost.Mode.CLOSED, onFxThread(() -> host().modeOf(panel)));
    }

    @Test
    @DisplayName("changing Settings applies immediately, persists to settings.json, and restores on restart")
    void settingsApplyImmediatelyPersistAndRestoreOnRestart() throws Exception {
        SettingsView settings = application.settingsView();
        onFxThread(() -> host().openDocked(settings.hostedPanel()));

        onFxThread(() -> settings.themeButton(ThemeService.Mode.DARK).fire());
        assertEquals(ThemeService.Mode.DARK, onFxThread(() -> application.themeService().getMode()));
        assertTrue(onFxThread(() -> application.themeService().isDark()));
        assertTrue(onFxThread(() -> application.root().getStyleClass().contains("theme-dark")));

        onFxThread(() -> settings.railSideButton(RailSide.LEFT).fire());
        assertEquals(RailSide.LEFT, onFxThread(() -> shell().railSide()));
        assertEquals(0, boundsOf(shell().rail().region()).getMinX(), FLOAT_NOISE,
                "switching rail side in Settings must move the rail immediately");

        onFxThread(() -> settings.micaToggle().fire());
        assertFalse(onFxThread(() -> application.micaEnabledProperty().get()));
        assertTrue(onFxThread(() -> application.root().getStyleClass().contains("mica-off")));

        onFxThread(() -> settings.bottomPanelHeightSpinner().getValueFactory().setValue(288));
        assertEquals(288.0, onFxThread(() -> shell().bottomPanel().panelHeightProperty().get()), FLOAT_NOISE);
        assertEquals(heightAsDrawn(288), boundsOf(shell().bottomPanel().region()).getHeight(), FLOAT_NOISE,
                "changing bottom panel height in Settings must resize BottomPanel immediately");

        Path settingsFile = configDir().resolve("settings.json");
        assertTrue(Files.exists(settingsFile), "changing settings must write settings.json");
        AppSettings saved = new SettingsStore(configDir()).load();
        assertEquals("DARK", saved.theme());
        assertEquals("LEFT", saved.railSide());
        assertFalse(saved.micaEnabled());
        assertEquals(288.0, saved.bottomPanelHeight(), FLOAT_NOISE);

        // Restart WakaApplication against the same temporary configDir and verify restoration
        FxToolkit.cleanupApplication(application);
        FxToolkit.registerStage(Stage::new);
        application = (WakaApplication) FxToolkit.setupApplication(WakaApplication.class);
        WaitForAsyncUtils.waitForFxEvents();

        assertEquals(ThemeService.Mode.DARK, onFxThread(() -> application.themeService().getMode()));
        assertTrue(onFxThread(() -> application.themeService().isDark()));
        assertTrue(onFxThread(() -> application.root().getStyleClass().contains("theme-dark")));
        assertEquals(RailSide.LEFT, onFxThread(() -> shell().railSide()));
        assertEquals(0, boundsOf(shell().rail().region()).getMinX(), FLOAT_NOISE);
        assertFalse(onFxThread(() -> application.micaEnabledProperty().get()));
        assertTrue(onFxThread(() -> application.root().getStyleClass().contains("mica-off")));
        assertEquals(288.0, onFxThread(() -> shell().bottomPanel().panelHeightProperty().get()), FLOAT_NOISE);
        assertEquals(heightAsDrawn(288), boundsOf(shell().bottomPanel().region()).getHeight(), FLOAT_NOISE);
        assertEquals(WakaApplication.OFFSCREEN_X, onFxThread(() -> stage().getX()), FLOAT_NOISE);
        assertEquals(WakaApplication.OFFSCREEN_Y, onFxThread(() -> stage().getY()), FLOAT_NOISE);
    }

    @Test
    @DisplayName("the accent label names the colour the swatch shows, in light and in dark")
    void accentLabelFollowsTheTheme() throws Exception {
        HostedPanel settingsPanel = application.settingsView().hostedPanel();
        onFxThread(() -> host().openDocked(settingsPanel));

        onFxThread(() -> application.themeService().setMode(ThemeService.Mode.LIGHT));
        layOut();
        assertEquals("#005FB8", onFxThread(() -> application.settingsView().accentValueLabel().getText()),
                "light theme accent");

        onFxThread(() -> application.themeService().setMode(ThemeService.Mode.DARK));
        layOut();
        assertEquals("#4CC2FF", onFxThread(() -> application.settingsView().accentValueLabel().getText()),
                "dark theme accent");
    }

    @Test
    @DisplayName("writes the s01-t25 Settings and hosted-header review pictures in light and dark")
    void writesTheReviewPictures() throws Exception {
        HostedPanel settingsPanel = application.settingsView().hostedPanel();

        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
                shell().rail().activeModeProperty().set(RailMode.SETTINGS);
                host().openDocked(settingsPanel);
            });
            String theme = mode.name().toLowerCase(Locale.ROOT);

            Image dockedWindow = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            writePicture(dockedWindow, "s01-t25-settings-window-" + theme);

            Bounds headerBounds = boundsOf(host().headerOf(settingsPanel));
            Image headerMagnified = onFxThread(() -> ShellSnapshot.magnified(
                    application.root(), headerBounds, 4.0));
            writePicture(headerMagnified, "s01-t25-hosted-header-4x-" + theme);

            onFxThread(() -> host().openAsTab(settingsPanel));
            Image tabWindow = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            writePicture(tabWindow, "s01-t25-settings-tab-" + theme);

            onFxThread(() -> host().close(settingsPanel));
        }
    }

    private static void writePicture(Image image, String name) throws Exception {
        Path written = ShellSnapshot.write(image, name);
        assertTrue(Files.exists(written), name + " was not written");
        assertTrue(Files.size(written) > 0, name + " was written empty");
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

    private HostedPanelHost host() {
        return shell().hostedPanels();
    }
}
