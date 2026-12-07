package waka.app;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javafx.event.Event;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.media.MediaPlayer;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import waka.app.about.AboutView;
import waka.app.about.AudioPlayerPane;
import waka.app.shell.DocumentTab;
import waka.app.shell.HostedPanel;
import waka.app.shell.HostedPanelHost;
import waka.app.shell.ShellFrame;
import waka.core.AppMetadata;
import waka.core.i18n.Strings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies S05-T03 {@link AboutView}, {@link AudioPlayerPane}, all three About entry points,
 * GPLv3/Waikato attribution, reparenting across {@link HostedPanelHost}, official video fallback,
 * off-screen {@code javafx.media} playback of a generated silent WAV, and Light/Dark snapshots.
 */
class AboutViewTest extends OffScreenApplicationTest {

    private static final int SAMPLE_RATE_HZ = 8000;
    private static final int CHANNELS = 1;
    private static final int BITS_PER_SAMPLE = 16;
    private static final int SILENT_SAMPLES = 1600; // 0.2s at 8000Hz

    @Test
    @DisplayName("opens About from command, Settings, and StatusBar, checks notices/reparenting/fallback, and writes snapshots")
    void emptyAudioDirEntryPointsAttributionReparentingFallbackAndSnapshots() throws Exception {
        AboutView about = application.aboutView();
        AudioPlayerPane player = about.audioPlayer();
        HostedPanel panel = about.hostedPanel();
        Region content = about.region();

        assertFalse(onFxThread(player::hasAudioFile),
                "isolated test audioDir() must start empty");
        assertEquals(HostedPanelHost.Mode.CLOSED, onFxThread(() -> host().modeOf(panel)));

        // 1. Entry point 1: Command Palette command app.about
        assertTrue(onFxThread(() -> application.commands().execute("app.about")));
        assertEquals(HostedPanelHost.Mode.DOCKED, onFxThread(() -> host().modeOf(panel)));
        assertFalse(onFxThread(AboutViewTest::hasAnyModalWindow));
        onFxThread(() -> host().close(panel));

        // 2. Entry point 2: SettingsView aboutButton()
        onFxThread(() -> shell().openSettings());
        assertEquals(HostedPanelHost.Mode.DOCKED,
                onFxThread(() -> host().modeOf(application.settingsView().hostedPanel())));
        onFxThread(() -> application.settingsView().aboutButton().fire());
        assertEquals(HostedPanelHost.Mode.DOCKED, onFxThread(() -> host().modeOf(panel)));
        onFxThread(() -> host().close(panel));

        // 3. Entry point 3: StatusBar versionLabel() (kept as Label, never Button)
        assertTrue(onFxThread(() -> shell().statusBar().region().lookupAll(".button").isEmpty()),
                "StatusBar must never contain Button controls");
        assertEquals(Strings.get("statusBar.wekaVersion"),
                onFxThread(() -> shell().statusBar().versionLabel().getText()));
        assertTrue(onFxThread(() -> shell().statusBar().versionLabel()
                .getStyleClass().contains("waka-status-link")));

        onFxThread(() -> Event.fireEvent(shell().statusBar().versionLabel(), mouseClick()));
        assertEquals(HostedPanelHost.Mode.DOCKED, onFxThread(() -> host().modeOf(panel)));

        // 4. Verify required attribution, Maven coordinate, and licensing notices
        String renderedText = onFxThread(() -> {
            layOut();
            return String.join("\n", content.lookupAll(".label").stream()
                    .filter(Label.class::isInstance)
                    .map(Label.class::cast)
                    .map(Label::getText)
                    .toList());
        });
        assertTrue(renderedText.contains("University of Waikato"), renderedText);
        assertTrue(renderedText.contains("Machine Learning Group"), renderedText);
        assertTrue(renderedText.contains(AppMetadata.WEKA_MAVEN_COORDINATE), renderedText);
        assertTrue(renderedText.contains("GPL-3.0-or-later"), renderedText);
        assertTrue(renderedText.contains("Ikonli"), renderedText);
        assertTrue(renderedText.contains("AtlantaFX"), renderedText);
        assertTrue(renderedText.contains("Commons Compress"), renderedText);
        assertTrue(renderedText.contains("JavaFX"), renderedText);

        // 5. Reparent DOCKED -> POPOUT (off-screen) -> TAB -> CLOSED
        onFxThread(() -> host().popOutButtonOf(panel).fire());
        assertEquals(HostedPanelHost.Mode.POPOUT, onFxThread(() -> host().modeOf(panel)));
        Stage popoutStage = onFxThread(() -> host().popoutStage(panel));
        assertNotNull(popoutStage);
        assertEquals(WakaApplication.OFFSCREEN_X, onFxThread(popoutStage::getX), FLOAT_NOISE);
        assertEquals(WakaApplication.OFFSCREEN_Y, onFxThread(popoutStage::getY), FLOAT_NOISE);
        assertSame(content, panel.content());
        assertFalse(onFxThread(() -> overlapsAnyVisibleScreen(popoutStage)));

        onFxThread(() -> host().openAsTabButtonOf(panel).fire());
        assertEquals(HostedPanelHost.Mode.TAB, onFxThread(() -> host().modeOf(panel)));
        DocumentTab tab = onFxThread(() -> host().tabOf(panel));
        assertNotNull(tab);
        assertSame(content, panel.content());

        onFxThread(() -> host().closeButtonOf(panel).fire());
        assertEquals(HostedPanelHost.Mode.CLOSED, onFxThread(() -> host().modeOf(panel)));

        // 6. Fallback video button uses stubbed externalUrlOpener without launching a browser
        List<String> openedUrls = new ArrayList<>();
        application.setExternalUrlOpener(openedUrls::add);
        onFxThread(() -> host().openDocked(panel));
        assertTrue(onFxThread(() -> player.fallbackVideoButton().isVisible()));
        onFxThread(() -> player.fallbackVideoButton().fire());
        assertEquals(List.of(AppMetadata.OFFICIAL_VIDEO_URL), openedUrls);

        // 7. Write Light & Dark snapshots
        captureSnapshots("s05-t03-about-window");
        onFxThread(() -> host().close(panel));
    }

    @Test
    @DisplayName("plays, pauses, stops, and disposes a generated silent PCM WAV off-screen")
    void silentWavPlaybackPauseStopAndDisposeStayOffScreen(@TempDir Path tempDir) throws Exception {
        Path wavFile = writeSilentWav(tempDir.resolve("silent-waka.wav"));
        assertEquals(44 + SILENT_SAMPLES * (BITS_PER_SAMPLE / 8), Files.size(wavFile));

        AboutView about = application.aboutView();
        AudioPlayerPane player = about.audioPlayer();

        onFxThread(() -> {
            host().openDocked(about.hostedPanel());
            player.volumeSlider().setValue(0.0);
            player.reloadAudioDirectory(tempDir);
        });

        assertTrue(onFxThread(player::hasAudioFile));
        assertEquals("silent-waka.wav", onFxThread(() -> player.trackLabel().getText()));

        onFxThread(() -> player.playPauseButton().fire());
        waitUntil(() -> onFxThread(() -> {
            MediaPlayer.Status status = player.playerStatus();
            return player.hasError()
                    || status == MediaPlayer.Status.READY
                    || status == MediaPlayer.Status.PLAYING
                    || status == MediaPlayer.Status.PAUSED
                    || status == MediaPlayer.Status.STOPPED;
        }), 10_000);

        if (!onFxThread(player::hasError)) {
            onFxThread(() -> player.playPauseButton().fire());
            onFxThread(() -> player.stopButton().fire());
        } else {
            assertTrue(onFxThread(() -> player.fallbackVideoButton().isVisible()),
                    "Media error must fall back cleanly with official video button visible");
        }

        onFxThread(player::dispose);

        assertFalse(onFxThread(AboutViewTest::hasAnyModalWindow));
        assertFalse(onFxThread(() -> Window.getWindows().stream()
                .filter(Window::isShowing)
                .anyMatch(AboutViewTest::overlapsAnyVisibleScreen)),
                "No window may overlap a visible screen during javafx.media playback");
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

    private static Path writeSilentWav(Path target) throws IOException {
        int dataSize = SILENT_SAMPLES * CHANNELS * (BITS_PER_SAMPLE / 8);
        int byteRate = SAMPLE_RATE_HZ * CHANNELS * (BITS_PER_SAMPLE / 8);
        int blockAlign = CHANNELS * (BITS_PER_SAMPLE / 8);

        ByteBuffer buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        buffer.putInt(36 + dataSize);
        buffer.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        buffer.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        buffer.putInt(16); // PCM subchunk size
        buffer.putShort((short) 1); // PCM format
        buffer.putShort((short) CHANNELS);
        buffer.putInt(SAMPLE_RATE_HZ);
        buffer.putInt(byteRate);
        buffer.putShort((short) blockAlign);
        buffer.putShort((short) BITS_PER_SAMPLE);
        buffer.put("data".getBytes(StandardCharsets.US_ASCII));
        buffer.putInt(dataSize);
        // Remaining 3200 bytes stay 0x00 (absolute silence).

        Files.write(target, buffer.array());
        return target;
    }

    private static boolean hasAnyModalWindow() {
        return Window.getWindows().stream()
                .filter(Window::isShowing)
                .anyMatch(w -> w instanceof Stage s && s.getModality() != Modality.NONE);
    }

    private static boolean overlapsAnyVisibleScreen(Window window) {
        if (Double.isNaN(window.getX()) || Double.isNaN(window.getY())) {
            return false;
        }
        double width = Math.max(1.0, Double.isFinite(window.getWidth()) ? window.getWidth() : 1.0);
        double height = Math.max(1.0, Double.isFinite(window.getHeight()) ? window.getHeight() : 1.0);
        return HiddenWindowTest.overlapsAScreen(
                new Rectangle2D(window.getX(), window.getY(), width, height));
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

    private HostedPanelHost host() {
        return shell().hostedPanels();
    }
}
