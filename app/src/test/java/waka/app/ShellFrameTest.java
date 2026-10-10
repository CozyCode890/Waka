package waka.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.geometry.Bounds;
import javafx.scene.image.Image;
import javafx.scene.layout.Region;

import waka.app.shell.RailSide;
import waka.app.shell.ShellFrame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S01-T13: the shell's shape, measured off the real scene graph.
 *
 * <p>Every number asserted below is written as a literal rather than read from {@link Geometry},
 * on purpose. Comparing the rendered node against {@code Geometry.RAIL_WIDTH} would pass whatever
 * that constant said, so it would prove the wiring and not the number. The literals here are
 * DESIGN.md §Geometry, LOCKED 2026-10-07, and if one of them has to change, this file and
 * §Geometry disagree until the user grades a new value.
 *
 * <p>The literals go through {@link #widthAsDrawn} and {@link #heightAsDrawn} rather than being
 * compared raw, because a graded number and the number a display can paint are not always the same
 * number - see those two methods. Nothing in §Geometry is re-graded by that; the graded value is
 * what goes in, and what comes out is what this machine's pixel grid does with it.
 *
 * <p>What none of this can check is whether the result looks right. That is what the PNG written
 * by {@link #writesTheReviewPictures()} is for, and beyond it the screen, which needs permission
 * (D-030).
 */
class ShellFrameTest extends OffScreenApplicationTest {

    /** The hairline ShellFrame puts between two regions. Not a graded number. */
    private static final double DIVIDER = 1;

    @Test
    @DisplayName("the rail is 48 wide and the side panel 260, both full height")
    void theRightEdgeRegionsAreTheGradedWidths() throws Exception {
        Bounds rail = boundsOf(shell().rail().region());
        Bounds sidePanel = boundsOf(shell().sidePanel());

        assertEquals(widthAsDrawn(48), rail.getWidth(), FLOAT_NOISE,
                "DESIGN §Geometry locks --w-rail at 48px, with a 20px icon centred in it");
        assertEquals(widthAsDrawn(260), sidePanel.getWidth(), FLOAT_NOISE,
                "DESIGN §Geometry locks --w-side at 260px, graded as G-004");

        // Everything the 22px status bar and its hairline leave behind.
        double contentHeight = onFxThread(() -> stage().getScene().getHeight())
                - heightAsDrawn(22) - heightAsDrawn(DIVIDER);
        assertEquals(contentHeight, rail.getHeight(), FLOAT_NOISE,
                "the rail runs the full height of the content row, caption to status bar");
        assertEquals(contentHeight, sidePanel.getHeight(), FLOAT_NOISE,
                "the side panel runs the full height of the content row");
    }

    @Test
    @DisplayName("the status bar is 22 high and spans the window")
    void theStatusBarIsTheGradedHeight() throws Exception {
        Bounds statusBar = boundsOf(shell().statusBar());

        assertEquals(heightAsDrawn(22), statusBar.getHeight(), FLOAT_NOISE,
                "DESIGN §Geometry locks --h-statusbar at 22px");
        assertEquals(onFxThread(() -> stage().getScene().getWidth()), statusBar.getWidth(),
                FLOAT_NOISE,
                "the status bar spans the whole window: §Components puts what the app is doing on "
                + "the left and the dataset plus a heap meter on the right");
    }

    @Test
    @DisplayName("the document area takes whatever the fixed regions leave")
    void theDocumentAreaTakesTheRemainder() throws Exception {
        double sceneWidth = onFxThread(() -> stage().getScene().getWidth());
        double sceneHeight = onFxThread(() -> stage().getScene().getHeight());

        Bounds documentArea = boundsOf(shell().documentArea());

        assertEquals(sceneWidth - widthAsDrawn(48) - widthAsDrawn(260) - 2 * widthAsDrawn(DIVIDER),
                documentArea.getWidth(), FLOAT_NOISE,
                "the document area is the centre: everything the 48px rail, the 260px side panel "
                + "and the two hairlines between them do not take");
        assertEquals(sceneHeight - heightAsDrawn(22) - heightAsDrawn(DIVIDER),
                documentArea.getHeight(), FLOAT_NOISE,
                "and everything the 22px status bar and its hairline do not take");
    }

    @Test
    @DisplayName("D-013: the rail is on the RIGHT by default, and the swap moves it")
    void theRailStartsOnTheRightAndCanSwap() throws Exception {
        double sceneWidth = onFxThread(() -> stage().getScene().getWidth());

        assertEquals(RailSide.RIGHT, shell().railSide(),
                "D-013 makes the right edge the default, because that is how the user already "
                + "drives VS Code");
        assertEquals(sceneWidth, boundsOf(shell().rail().region()).getMaxX(), FLOAT_NOISE,
                "on the right, the rail's outer edge is the window's right edge");
        assertEquals(0, boundsOf(shell().documentArea()).getMinX(), FLOAT_NOISE,
                "and the document area starts at the window's left edge");

        onFxThread(() -> shell().railSideProperty().set(RailSide.LEFT));

        assertEquals(0, boundsOf(shell().rail().region()).getMinX(), FLOAT_NOISE,
                "swapped to the left, the rail's outer edge is the window's left edge");
        assertEquals(sceneWidth, boundsOf(shell().documentArea()).getMaxX(), FLOAT_NOISE,
                "and the document area now runs to the right edge. A swap that moved the rail but "
                + "left the document area where it was would overlap them.");
    }

    @Test
    @DisplayName("the shell reserves nothing for the caption, because Windows draws it")
    void theCaptionIsNotOurs() throws Exception {
        double sceneHeight = onFxThread(() -> stage().getScene().getHeight());
        double stageHeight = onFxThread(() -> stage().getHeight());

        assertEquals(0, boundsOf(shell().region()).getMinY(), FLOAT_NOISE,
                "the shell starts at the top of the scene. A 32px region here would be a second "
                + "title bar drawn under the real one - D-014 keeps the native caption, so "
                + "Geometry.CAPTION_HEIGHT is there to be subtracted, never to be set on a node.");
        assertTrue(stageHeight > sceneHeight,
                "the native caption and border live outside the scene, so the stage must be "
                + "taller than its scene. Measured here: stage " + stageHeight + " against scene "
                + sceneHeight + ", a difference of " + (stageHeight - sceneHeight) + "px.");
    }

    @Test
    @DisplayName("writes a PNG of each theme, so the shape can be graded without the screen")
    void writesTheReviewPictures() throws Exception {
        for (ThemeService.Mode mode : List.of(ThemeService.Mode.LIGHT, ThemeService.Mode.DARK)) {
            onFxThread(() -> {
                application.themeService().setMode(mode);
                // Mica off. The backdrop is drawn by the window manager below the scene, so a
                // snapshot taken with Mica on is transparent where the backdrop would be; and
                // "looks finished with Mica off" is half of this stage's second exit test anyway.
                application.micaEnabledProperty().set(false);
            });

            Image rendered = onFxThread(() -> {
                layOut();
                return stage().getScene().snapshot(null);
            });

            Path written = ShellSnapshot.write(rendered,
                    "s01-t13-shell-" + mode.name().toLowerCase(Locale.ROOT));
            assertTrue(Files.size(written) > 0,
                    "the review picture for " + mode + " came out empty, which means the scene "
                    + "rendered nothing rather than rendering an empty shell");
        }
    }

    /** The frame under test. */
    private ShellFrame shell() {
        return application.shell();
    }

}
