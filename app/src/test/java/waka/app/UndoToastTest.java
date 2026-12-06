package waka.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testfx.util.WaitForAsyncUtils;

import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.util.Duration;

import waka.app.shell.DocumentTab;
import waka.app.shell.DocumentTabs;
import waka.app.shell.ShellFrame;
import waka.app.shell.UndoToast;
import waka.core.i18n.Strings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Non-modal bottom-right {@link UndoToast} behaviour, placement, auto-dismiss, and tab-close
 * integration.
 */
class UndoToastTest extends OffScreenApplicationTest {

    @BeforeEach
    void openSampleTabs() throws Exception {
        onFxThread(() -> {
            DocumentTabs tabs = shell().documentTabs();
            DocumentTab first = tabs.open("iris.arff");
            DocumentTab second = tabs.open("diabetes.arff");
            second.unsavedProperty().set(true);
            tabs.activeTabProperty().set(first);
        });
    }

    @Test
    @DisplayName("the toast sits in the bottom-right corner above the status bar")
    void toastSitsBottomRightAboveStatusBar() throws Exception {
        String expectedMessage = Strings.format("toast.tabClosed", "iris.arff");
        onFxThread(() -> undoToast().show(expectedMessage, () -> {}, Duration.seconds(10)));

        assertTrue(onFxThread(() -> undoToast().isShowing()));
        assertTrue(onFxThread(() -> undoToast().region().isVisible()));
        assertTrue(onFxThread(() -> undoToast().region().isManaged()));
        assertEquals(expectedMessage, onFxThread(() -> undoToast().messageLabel().getText()));
        assertEquals(Strings.get("toast.undo"), onFxThread(() -> undoToast().undoButton().getText()));

        Bounds toastBounds = boundsOf(undoToast().region());
        Bounds statusBarBounds = boundsOf(shell().statusBar().region());
        double width = sceneWidth();

        assertTrue(toastBounds.getMaxY() <= statusBarBounds.getMinY() + FLOAT_NOISE,
                "toast must sit above the status bar");
        assertTrue(toastBounds.getMaxX() <= width + FLOAT_NOISE,
                "toast must remain inside the right window edge");
        assertTrue(toastBounds.getMinX() > width / 2.0,
                "toast must sit on the right side of the window");
    }

    @Test
    @DisplayName("clicking Undo invokes the callback and hides the toast")
    void clickingUndoRunsCallbackAndDismisses() throws Exception {
        AtomicInteger undoCalls = new AtomicInteger();
        onFxThread(() -> undoToast().show(
                Strings.format("toast.tabClosed", "iris.arff"),
                undoCalls::incrementAndGet,
                Duration.seconds(10)));

        onFxThread(() -> undoToast().undoButton().fire());

        assertEquals(1, undoCalls.get(), "clicking Undo must invoke the undo callback once");
        assertFalse(onFxThread(() -> undoToast().isShowing()));
        assertFalse(onFxThread(() -> undoToast().region().isVisible()));
        assertFalse(onFxThread(() -> undoToast().region().isManaged()));
    }

    @Test
    @DisplayName("the toast auto-dismisses after the configured timeout without invoking Undo")
    void toastAutoDismissesAfterTimeout() throws Exception {
        AtomicBoolean undone = new AtomicBoolean(false);
        onFxThread(() -> undoToast().show(
                Strings.format("toast.tabClosed", "iris.arff"),
                () -> undone.set(true),
                Duration.millis(150)));

        assertTrue(onFxThread(() -> undoToast().isShowing()));

        WaitForAsyncUtils.waitFor(3, TimeUnit.SECONDS, () -> !onFxThread(() -> undoToast().isShowing()));

        assertFalse(onFxThread(() -> undoToast().isShowing()));
        assertFalse(onFxThread(() -> undoToast().region().isVisible()));
        assertFalse(undone.get(), "auto-dismiss must not run the undo callback");
    }

    @Test
    @DisplayName("closing a tab via X shows UndoToast and clicking Undo reopens the tab")
    void closingTabWithXShowsToastAndUndoReopensTab() throws Exception {
        DocumentTabs tabs = shell().documentTabs();
        DocumentTab diabetes = onFxThread(() -> tabs.tabs().get(1));
        assertEquals("diabetes.arff", diabetes.title());
        assertTrue(onFxThread(() -> diabetes.unsavedProperty().get()));

        onFxThread(() -> Event.fireEvent(diabetes.closeHitTarget(), mouseClick()));

        assertEquals(1, onFxThread(() -> tabs.tabs().size()));
        assertEquals("iris.arff", onFxThread(() -> tabs.tabs().getFirst().title()));
        assertTrue(onFxThread(() -> undoToast().isShowing()));
        assertEquals(
                Strings.format("toast.tabClosed", "diabetes.arff"),
                onFxThread(() -> undoToast().messageLabel().getText()));

        onFxThread(() -> undoToast().undoButton().fire());

        assertFalse(onFxThread(() -> undoToast().isShowing()));
        assertEquals(2, onFxThread(() -> tabs.tabs().size()));
        DocumentTab reopened = onFxThread(() -> tabs.tabs().get(1));
        assertEquals("diabetes.arff", reopened.title());
        assertTrue(onFxThread(() -> reopened.unsavedProperty().get()),
                "undo should restore the closed tab's unsaved state");
        assertEquals("diabetes.arff", onFxThread(() -> tabs.activeTab().title()));
    }

    @Test
    @DisplayName("writes the undo toast review pictures, whole window and magnified 4x")
    void writesTheReviewPictures() throws Exception {
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
                undoToast().show(
                        Strings.format("toast.tabClosed", "diabetes.arff"),
                        () -> {},
                        Duration.seconds(30));
            });
            String theme = mode.name().toLowerCase(Locale.ROOT);

            Image wholeWindow = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            writePicture(wholeWindow, "s01-t20-toast-window-" + theme);

            Bounds toastBounds = boundsOf(undoToast().region());
            Image magnified = onFxThread(() -> ShellSnapshot.magnified(
                    application.root(), toastBounds, 4.0));
            writePicture(magnified, "s01-t20-toast-4x-" + theme);

            onFxThread(() -> undoToast().dismiss());
        }
    }

    private static void writePicture(Image image, String name) throws Exception {
        Path file = ShellSnapshot.write(image, name);
        assertTrue(Files.exists(file), name + " was not written");
        assertTrue(Files.size(file) > 0, name + " was written empty");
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

    private UndoToast undoToast() {
        return shell().undoToast();
    }
}
