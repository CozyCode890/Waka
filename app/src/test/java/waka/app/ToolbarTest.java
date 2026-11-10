package waka.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.geometry.Bounds;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;

import waka.app.shell.Toolbar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S01-T17: the toolbar, measured off the real scene graph.
 *
 * <p>40px tall with 28px controls (DESIGN.md §Geometry, LOCKED), carrying the Apply/Stop pair that
 * swaps state without moving (G-013) and an option string that is always visible, mono and
 * editable (G-008). Both are inert in S01, and that is asserted rather than assumed.
 */
class ToolbarTest extends OffScreenApplicationTest {

    /**
     * The two faces DESIGN.md §Type names for mono, in its own order: "Cascadia Mono → Consolas".
     *
     * <p>Either is a pass. Pinning one would make this test a statement about which fonts this
     * machine happens to have; what it actually has to prove is that the field came out in a real
     * mono face rather than silently falling back - which is how this very test found that
     * JavaFX 27 cannot load Cascadia Mono at all. See {@link #theOptionStringIsAlwaysVisibleMonoAndEditable}.
     */
    private static final List<String> MONO_FAMILIES = List.of("Cascadia Mono", "Consolas");

    /** What {@code Font.getFamily()} answers when the family CSS asked for does not exist. */
    private static final String SILENT_FALLBACK_FAMILY = "System";

    @Test
    @DisplayName("the toolbar is the 40px §Geometry locks")
    void theToolbarIsTheGradedHeight() throws Exception {
        assertEquals(heightAsDrawn(40), boundsOf(toolbar().region()).getHeight(), FLOAT_NOISE,
                "DESIGN §Geometry locks --h-toolbar at 40px");
    }

    @Test
    @DisplayName("every control inside the toolbar is the 28px §Geometry locks")
    void everyControlIsTheGradedHeight() throws Exception {
        double expected = heightAsDrawn(28);

        assertEquals(expected, boundsOf(toolbar().applyButton()).getHeight(), FLOAT_NOISE,
                "Apply is a 28px control in a 40px row");
        assertEquals(expected, boundsOf(toolbar().stopButton()).getHeight(), FLOAT_NOISE,
                "Stop is a 28px control in a 40px row");
        assertEquals(expected, boundsOf(toolbar().optionField()).getHeight(), FLOAT_NOISE,
                "the option string is a 28px control in a 40px row");
    }

    @Test
    @DisplayName("G-013: Apply and Stop swap the accent, and neither one moves")
    void thePairSwapsStateWithoutMoving() throws Exception {
        Button apply = toolbar().applyButton();
        Button stop = toolbar().stopButton();

        assertFalse(toolbar().isRunning(), "nothing is running when the shell opens");
        assertTrue(hasClass(apply, "waka-toolbar-button-primary"),
                "idle: Apply carries the accent");
        assertTrue(hasClass(stop, "waka-toolbar-button-idle"),
                "idle: Stop is the grey half");

        Bounds applyWhenIdle = boundsOf(apply);
        Bounds stopWhenIdle = boundsOf(stop);

        onFxThread(() -> toolbar().runningProperty().set(true));

        assertTrue(hasClass(stop, "waka-toolbar-button-primary"),
                "running: Stop carries the accent");
        assertTrue(hasClass(apply, "waka-toolbar-button-idle"),
                "running: Apply is the grey half");

        // The half of G-013 that a style-class check cannot see. The verdict is "one fixed
        // position, so the control never moves or appears" - a pair that swapped colour and
        // shifted by a pixel would pass every assertion above and still be the wrong design.
        assertSameBox(applyWhenIdle, boundsOf(apply), "Apply");
        assertSameBox(stopWhenIdle, boundsOf(stop), "Stop");

        assertTrue(onFxThread(apply::isVisible), "Apply is on screen in both states");
        assertTrue(onFxThread(stop::isVisible), "Stop is on screen in both states");
    }

    @Test
    @DisplayName("G-008: the option string is always visible, mono and editable")
    void theOptionStringIsAlwaysVisibleMonoAndEditable() throws Exception {
        TextField field = toolbar().optionField();

        // A block lambda that RETURNS, not `field::getText`. `onFxThread` is overloaded on
        // Callable and Runnable; javac prefers the value-returning one only for an EXACT method
        // reference, and getText is overloaded on TextInputControl - so the reference matches both
        // and is ambiguous. A block that returns a value is not void-compatible at all.
        String optionText = onFxThread(() -> {
            return field.getText();
        });
        assertEquals("-M 99.0", optionText,
                "DESIGN §Components writes G-008 with this exact example string");
        assertTrue(hasClass(field, "waka-mono"), "§Type puts option strings in the mono face");

        String family = onFxThread(() -> {
            layOut();
            return field.getFont().getFamily();
        });
        // Three assertions and not one, because the interesting failure is the quiet one. A family
        // JavaFX cannot load does not throw and does not warn: Font.getFamily() simply answers
        // "System" and the text renders in the platform's default face. That is how this region
        // was first written in Cascadia Mono and came out in the body font, and it is also what
        // DESIGN §Type's "Segoe UI Variable Text" is still doing everywhere else in the shell.
        List<String> loadable = onFxThread(() -> {
            return javafx.scene.text.Font.getFamilies();
        });
        assertNotEquals(SILENT_FALLBACK_FAMILY, family,
                "the mono face fell back silently - waka.css named a family JavaFX cannot load");
        assertTrue(loadable.contains(family),
                "the field resolved to " + family + ", which JavaFX does not list as a family");
        assertTrue(MONO_FAMILIES.contains(family),
                "the field resolved to " + family + ", not one of §Type's mono faces "
                        + MONO_FAMILIES);

        assertTrue(onFxThread(field::isEditable),
                "G-008 says editable - not a read-only echo of a form");
        assertFalse(onFxThread(field::isDisabled), "and not disabled either");

        onFxThread(() -> toolbar().runningProperty().set(true));
        assertTrue(onFxThread(field::isVisible), "\"always visible\" includes while a run is on");
        assertTrue(onFxThread(field::isEditable), "and it stays editable while a run is on");
    }

    @Test
    @DisplayName("both controls are inert until S02")
    void bothControlsAreInert() throws Exception {
        assertNull(onFxThread(() -> {
            return toolbar().applyButton().getOnAction();
        }), "Apply has nothing to apply in S01, so it is given no handler at all");
        assertNull(onFxThread(() -> {
            return toolbar().stopButton().getOnAction();
        }), "Stop has nothing to stop in S01, so it is given no handler at all");
    }

    @Test
    @DisplayName("writes the toolbar review pictures, in both states, magnified 4x")
    void writesTheReviewPictures() throws Exception {
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                application.micaEnabledProperty().set(false);
                toolbar().runningProperty().set(false);
            });
            String theme = mode.name().toLowerCase(Locale.ROOT);

            Image wholeWindow = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });
            writePicture(wholeWindow, "s01-t17-toolbar-window-" + theme);

            // G-013 cannot be graded from one picture: the verdict IS the swap. Both states, same
            // theme, same rectangle, so the two can be put side by side.
            for (String state : List.of("idle", "running")) {
                onFxThread(() -> toolbar().runningProperty().set(state.equals("running")));
                Bounds rowBounds = boundsOf(toolbar().region());
                Image magnified = onFxThread(() -> ShellSnapshot.magnified(
                        stage().getScene().getRoot(), rowBounds, 4.0));
                writePicture(magnified, "s01-t17-toolbar-4x-" + theme + "-" + state);
            }
        }
    }

    private static void writePicture(Image image, String name) throws Exception {
        Path file = ShellSnapshot.write(image, name);
        assertTrue(Files.exists(file), name + " was not written");
        assertTrue(Files.size(file) > 0, name + " was written empty");
    }

    /** Within {@link #FLOAT_NOISE} on all four edges. */
    private static void assertSameBox(Bounds before, Bounds after, String what) {
        assertEquals(before.getMinX(), after.getMinX(), FLOAT_NOISE, what + " moved horizontally");
        assertEquals(before.getMinY(), after.getMinY(), FLOAT_NOISE, what + " moved vertically");
        assertEquals(before.getWidth(), after.getWidth(), FLOAT_NOISE, what + " changed width");
        assertEquals(before.getHeight(), after.getHeight(), FLOAT_NOISE, what + " changed height");
    }

    private boolean hasClass(javafx.scene.Node node, String styleClass) throws Exception {
        return onFxThread(() -> node.getStyleClass().contains(styleClass));
    }

    private Toolbar toolbar() {
        return application.shell().toolbar();
    }
}
