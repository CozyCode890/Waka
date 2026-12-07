package waka.app;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import javafx.event.Event;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Background;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import waka.app.settings.SettingsView;
import waka.app.shell.StatusBar;
import waka.core.i18n.Strings;
import waka.core.settings.AppSettings;
import waka.core.settings.SettingsStore;
import waka.core.update.UpdateChecker;
import waka.core.update.UpdateInfo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies S06-T01a update checking behavior in tests, opt-out persistence in {@link SettingsView},
 * non-modal update notices in {@link waka.app.about.AboutView} and {@link StatusBar}, and the
 * Windows 10 {@code .mica-off} fallback.
 */
class UpdateNoticeTest extends OffScreenApplicationTest {

    private static final URI STUB_ENDPOINT =
            URI.create("https://example.invalid/repos/CozyCode890/Waka/releases/latest");

    @Test
    @DisplayName("startup update check is disabled in tests and StatusBar update notice starts hidden")
    void startupUpdateCheckDisabledBySystemProperty() throws Exception {
        assertFalse(UpdateChecker.isEnabledBySystemProperty(),
                "Automated tests must disable automatic startup network checks via -Dwaka.updateCheck=false");
        assertTrue(onFxThread(() -> application.checkForUpdatesProperty().get()));
        assertFalse(onFxThread(() -> statusBar().updateNoticeLabel().isVisible()));
        assertFalse(onFxThread(() -> statusBar().updateNoticeLabel().isManaged()));
        assertTrue(onFxThread(() -> statusBar().region().lookupAll(".button").isEmpty()));
    }

    @Test
    @DisplayName("toggling checkForUpdates in Settings persists to settings.json and restores on restart")
    void checkForUpdatesTogglePersistsAndRestores() throws Exception {
        SettingsView settings = application.settingsView();
        onFxThread(() -> application.shell().hostedPanels().openDocked(settings.hostedPanel()));

        assertTrue(onFxThread(() -> settings.checkForUpdatesToggle().isSelected()));
        assertEquals(Strings.get("settings.updates.on"),
                onFxThread(() -> settings.checkForUpdatesToggle().getText()));

        onFxThread(() -> settings.checkForUpdatesToggle().fire());

        assertFalse(onFxThread(() -> application.checkForUpdatesProperty().get()));
        assertEquals(Strings.get("settings.updates.off"),
                onFxThread(() -> settings.checkForUpdatesToggle().getText()));

        AppSettings saved = new SettingsStore(configDir()).load();
        assertFalse(saved.checkForUpdates());

        // Restart WakaApplication against the same temporary configDir and verify opt-out restores
        FxToolkit.cleanupApplication(application);
        FxToolkit.registerStage(Stage::new);
        application = (WakaApplication) FxToolkit.setupApplication(WakaApplication.class);
        WaitForAsyncUtils.waitForFxEvents();

        assertFalse(onFxThread(() -> application.checkForUpdatesProperty().get()));
        assertFalse(onFxThread(() -> application.settingsView().checkForUpdatesToggle().isSelected()));
        assertEquals(Strings.get("settings.updates.off"),
                onFxThread(() -> application.settingsView().checkForUpdatesToggle().getText()));
    }

    @Test
    @DisplayName("stub UpdateChecker updates AboutView and shows clickable Label notice in StatusBar")
    void stubUpdateCheckerUpdatesAboutAndStatusBarNoticeWithoutButtonsOrModals() throws Exception {
        String releaseUrl = "https://github.com/CozyCode890/Waka/releases/tag/v0.2.0";
        String releaseJson = """
                {
                  "tag_name": "v0.2.0",
                  "html_url": "%s",
                  "published_at": "2026-06-01T12:00:00Z"
                }
                """.formatted(releaseUrl);

        List<String> openedUrls = new ArrayList<>();
        application.setExternalUrlOpener(openedUrls::add);
        application.setUpdateChecker(new UpdateChecker(
                "0.1.0", STUB_ENDPOINT, endpoint -> Optional.of(releaseJson)));

        Optional<UpdateInfo> result = application.triggerUpdateCheck().get(5, TimeUnit.SECONDS);
        assertTrue(result.isPresent());
        assertTrue(result.get().updateAvailable());

        assertTrue(onFxThread(() -> application.aboutView().updateStatusLabel().getText()).contains("0.2.0"));
        Label noticeLabel = onFxThread(() -> statusBar().updateNoticeLabel());
        assertInstanceOf(Label.class, noticeLabel);
        assertTrue(onFxThread(noticeLabel::isVisible));
        assertTrue(onFxThread(noticeLabel::isManaged));
        assertTrue(onFxThread(noticeLabel::getText).contains("0.2.0"));
        assertTrue(onFxThread(() -> statusBar().region().lookupAll(".button").isEmpty()),
                "StatusBar must never contain Button/.button nodes");

        onFxThread(() -> Event.fireEvent(noticeLabel, mouseClick()));
        assertEquals(List.of(releaseUrl), openedUrls);
        assertFalse(onFxThread(UpdateNoticeTest::hasAnyModalWindow));

        // Up-to-date response clears the StatusBar notice cleanly
        String upToDateJson = """
                {
                  "tag_name": "v0.1.0",
                  "html_url": "https://github.com/CozyCode890/Waka/releases/tag/v0.1.0",
                  "published_at": "2026-05-01T12:00:00Z"
                }
                """;
        application.setUpdateChecker(new UpdateChecker(
                "0.1.0", STUB_ENDPOINT, endpoint -> Optional.of(upToDateJson)));

        Optional<UpdateInfo> upToDate = application.triggerUpdateCheck().get(5, TimeUnit.SECONDS);
        assertTrue(upToDate.isPresent());
        assertFalse(upToDate.get().updateAvailable());
        assertFalse(onFxThread(noticeLabel::isVisible));
        assertFalse(onFxThread(noticeLabel::isManaged));
        assertTrue(onFxThread(() -> application.aboutView().updateStatusLabel().getText()).contains("0.1.0"));
    }

    @Test
    @DisplayName("Windows 10 unsupported backdrop report falls back to solid .mica-off without changing settings")
    void windows10BackdropFailureAppliesMicaOffFallbackWithoutMutatingSettings() throws Exception {
        onFxThread(() -> application.micaEnabledProperty().set(true));
        if (application.lastMaterialReport() != null
                && application.lastMaterialReport().backdropResult() == 0) {
            assertTrue(onFxThread(() -> application.root().getStyleClass().contains("mica-on")));

            // Supported report leaves .mica-on intact
            onFxThread(() -> application.applyMaterialFallbackIfUnsupported(
                    new MicaWindow.Report(1L, true, 0, 0, 0, 0)));
            assertTrue(onFxThread(() -> application.root().getStyleClass().contains("mica-on")));
            assertFalse(onFxThread(() -> application.root().getStyleClass().contains("mica-off")));
        }

        // Simulated Windows 10 DWMWA_SYSTEMBACKDROP_TYPE failure (E_INVALIDARG = 0x80070057)
        onFxThread(() -> application.applyMaterialFallbackIfUnsupported(
                new MicaWindow.Report(1L, true, 0, 0x80070057, 0, 0)));

        List<String> classes = onFxThread(() -> List.copyOf(application.root().getStyleClass()));
        assertFalse(classes.contains("mica-on"));
        assertTrue(classes.contains("mica-off"));
        assertTrue(onFxThread(() -> application.micaEnabledProperty().get()),
                "Windows 10 fallback must not overwrite the saved micaEnabled preference");

        Background fallbackBg = onFxThread(() -> {
            layOut();
            return application.root().getBackground();
        });
        assertNotNull(fallbackBg, "root with .mica-off must paint an opaque solid background");
        assertFalse(fallbackBg.getFills().isEmpty());
        assertNotEquals(Color.TRANSPARENT, fallbackBg.getFills().getFirst().getFill());
    }

    private StatusBar statusBar() {
        return application.shell().statusBar();
    }

    private static boolean hasAnyModalWindow() {
        return Window.getWindows().stream()
                .filter(Window::isShowing)
                .anyMatch(w -> w instanceof Stage s && s.getModality() != Modality.NONE);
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
}
