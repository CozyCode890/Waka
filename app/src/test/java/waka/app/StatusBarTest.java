package waka.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.geometry.Bounds;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;

import waka.app.shell.DocumentTab;
import waka.app.shell.DocumentTabs;
import waka.app.shell.ShellFrame;
import waka.app.shell.StatusBar;
import waka.core.i18n.Strings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 22px status bar along the bottom edge of the window, measured off the real scene graph.
 */
class StatusBarTest extends OffScreenApplicationTest {

    private static final long BYTES_PER_MEGABYTE = 1024L * 1024L;

    @BeforeEach
    void openSampleTabs() throws Exception {
        onFxThread(() -> {
            DocumentTabs tabs = shell().documentTabs();
            DocumentTab first = tabs.open("iris.arff");
            tabs.open("diabetes.arff");
            tabs.activeTabProperty().set(first);
        });
    }

    @Test
    @DisplayName("the status bar is 22px high, uses --accent-sub fill, and holds no action buttons")
    void statusBarIs22HighAndBackgroundResolvesToAccentSub() throws Exception {
        assertEquals(heightAsDrawn(22), boundsOf(statusBar().region()).getHeight(), FLOAT_NOISE,
                "--h-statusbar is 22px");

        onFxThread(() -> {
            application.themeService().setMode(ThemeService.Mode.LIGHT);
            application.micaEnabledProperty().set(false);
        });
        assertEquals(Color.web("#005FB8", 0.1), statusBarBackground(),
                "light status bar fill must resolve -waka-accent-sub");

        onFxThread(() -> application.themeService().setMode(ThemeService.Mode.DARK));
        assertEquals(Color.web("#4CC2FF", 0.16), statusBarBackground(),
                "dark status bar fill must resolve -waka-accent-sub");

        assertTrue(onFxThread(() -> statusBar().region().lookupAll(".button").isEmpty()),
                "status bar must never host Apply/Stop buttons");
        assertEquals(Strings.get("statusBar.wekaVersion"),
                onFxThread(() -> statusBar().versionLabel().getText()));
    }

    @Test
    @DisplayName("the status bar displays the active document tab's dataset name")
    void datasetLabelTracksActiveDocumentTab() throws Exception {
        DocumentTabs tabs = shell().documentTabs();
        DocumentTab first = tabs.tabs().get(0);
        DocumentTab second = tabs.tabs().get(1);

        assertEquals(first.title(), onFxThread(() -> statusBar().datasetTextProperty().get()));
        assertEquals(first.title(), onFxThread(() -> statusBar().datasetLabel().getText()));

        onFxThread(() -> tabs.activeTabProperty().set(second));
        assertEquals(second.title(), onFxThread(() -> statusBar().datasetTextProperty().get()));
        assertEquals(second.title(), onFxThread(() -> statusBar().datasetLabel().getText()));

        onFxThread(() -> {
            tabs.close(second);
            tabs.close(first);
        });
        assertEquals(Strings.get("statusBar.noDataset"),
                onFxThread(() -> statusBar().datasetTextProperty().get()));
    }

    @Test
    @DisplayName("heap meter reports live JVM heap > 0 MB, matches injected readings, and stops polling")
    void heapMeterReadsLiveJvmHeapAndAcceptsInjectedReadings() throws Exception {
        StatusBar.HeapReading live = onFxThread(() -> statusBar().lastHeapReading());
        assertNotNull(live);
        assertTrue(live.usedBytes() > 0, "live JVM heap usedBytes must be > 0");
        assertTrue(live.maxBytes() >= live.usedBytes(), "live JVM heap maxBytes must cover usedBytes");
        assertTrue(Math.round(live.usedBytes() / (double) BYTES_PER_MEGABYTE) > 0,
                "live JVM heap in MB must be > 0");
        assertTrue(onFxThread(() -> statusBar().isHeapPollingActive()),
                "heap polling Timeline starts running with StatusBar");

        onFxThread(() -> statusBar().setHeapSupplier(
                () -> new StatusBar.HeapReading(128L * BYTES_PER_MEGABYTE, 512L * BYTES_PER_MEGABYTE)));

        assertEquals(Strings.format("statusBar.heap", 128L, 512L),
                onFxThread(() -> statusBar().heapLabel().getText()));

        double trackInnerWidth = boundsOf(statusBar().heapTrack()).getWidth() - 2;
        double fillWidth = boundsOf(statusBar().heapFill()).getWidth();
        assertEquals(trackInnerWidth * 0.25, fillWidth, 1.0,
                "128 / 512 MB should fill a quarter of the heap meter track");

        onFxThread(() -> statusBar().stopHeapPolling());
        assertFalse(onFxThread(() -> statusBar().isHeapPollingActive()),
                "stopHeapPolling() must stop the Timeline cleanly");
    }

    @Test
    @DisplayName("writes the status bar review pictures, magnified 4x")
    void writesTheReviewPictures() throws Exception {
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
            });
            String theme = mode.name().toLowerCase(Locale.ROOT);

            Bounds barBounds = boundsOf(statusBar().region());
            Image magnified = onFxThread(() -> ShellSnapshot.magnified(
                    application.root(), barBounds, 4.0));
            Path file = ShellSnapshot.write(magnified, "s01-t19-statusbar-4x-" + theme);
            assertTrue(Files.exists(file), "s01-t19-statusbar-4x-" + theme + " was not written");
            assertTrue(Files.size(file) > 0, "s01-t19-statusbar-4x-" + theme + " was written empty");
        }
    }

    private Paint statusBarBackground() throws Exception {
        return onFxThread(() -> {
            layOut();
            assertNotNull(statusBar().region().getBackground(),
                    "status bar has no background fill");
            return statusBar().region().getBackground().getFills().getFirst().getFill();
        });
    }

    private ShellFrame shell() {
        return application.shell();
    }

    private StatusBar statusBar() {
        return shell().statusBar();
    }
}
