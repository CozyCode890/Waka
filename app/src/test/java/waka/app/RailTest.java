package waka.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.scene.image.Image;

import waka.app.shell.Rail;
import waka.app.shell.RailMode;
import waka.app.shell.RailSide;
import waka.app.shell.ShellFrame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S01-T14: the rail, measured off the real scene graph.
 *
 * <p>Same rule as {@link ShellFrameTest}: the numbers are written as literals from DESIGN.md, not
 * read back out of {@link Geometry}, and they go through {@code widthAsDrawn} because this display
 * rounds a region up to a whole device pixel. The two numbers in {@code Rail} that DESIGN does not
 * grade - the 48px item height and the indicator's 16px length - are deliberately NOT asserted
 * here. A test on an ungraded number only makes it harder to change once the user has looked at
 * the picture.
 */
class RailTest extends OffScreenApplicationTest {

    @Test
    @DisplayName("G-002: four modes, with Settings pinned below them")
    void theRailCarriesTheFiveModes() throws Exception {
        assertEquals(List.of(RailMode.DATASETS, RailMode.SEARCH, RailMode.RUNS,
                        RailMode.PACKAGES, RailMode.SETTINGS),
                List.of(RailMode.values()),
                "G-002 added Search as a fourth mode when W1 was graded; the Weka tasks stay off "
                + "the rail and inside a document tab's segmented bar (D-012)");

        Bounds packages = boundsOf(rail().item(RailMode.PACKAGES));
        Bounds settings = boundsOf(rail().item(RailMode.SETTINGS));
        Bounds railBounds = boundsOf(rail().region());

        assertTrue(settings.getMinY() > packages.getMaxY(),
                "Settings is pinned to the bottom, so it sits below the last of the four modes - "
                + "measured Settings at y=" + settings.getMinY() + " against Packages ending at "
                + packages.getMaxY());
        assertEquals(railBounds.getMaxY(), settings.getMaxY(), FLOAT_NOISE,
                "and it is pinned to the bottom EDGE, not merely placed after a gap, so it has to "
                + "end where the rail ends however tall the window is");
    }

    @Test
    @DisplayName("the icon is the 20px §Geometry locks")
    void theIconIsTheGradedSize() throws Exception {
        for (RailMode mode : RailMode.values()) {
            FontIcon icon = onFxThread(
                    () -> (FontIcon) rail().item(mode).lookup(".waka-rail-icon"));
            assertNotNull(icon, mode + " has no icon node");
            assertEquals(20, icon.getIconSize(),
                    "DESIGN §Geometry locks the rail icon at 20px, centred in the 48px rail");
        }
    }

    @Test
    @DisplayName("G-003: the active mode's bar is 2px on the rail's INNER edge")
    void theIndicatorIsTwoPixelsOnTheInnerEdge() throws Exception {
        Bounds indicator = boundsOf(rail().indicator(RailMode.DATASETS));
        Bounds item = boundsOf(rail().item(RailMode.DATASETS));

        assertEquals(widthAsDrawn(2), indicator.getWidth(), FLOAT_NOISE,
                "G-003 grades the active-mode bar at 2px");
        assertEquals(item.getMinX(), indicator.getMinX(), FLOAT_NOISE,
                "with the rail on the RIGHT, the inner edge - the one facing the side panel - is "
                + "the item's left edge");

        onFxThread(() -> shell().railSideProperty().set(RailSide.LEFT));

        assertEquals(boundsOf(rail().item(RailMode.DATASETS)).getMaxX(),
                boundsOf(rail().indicator(RailMode.DATASETS)).getMaxX(), FLOAT_NOISE,
                "moved to the left edge of the window, the inner edge is now the item's RIGHT. A "
                + "bar that stayed on the left would point the selection away from the panel it "
                + "selects, which is the thing G-003 actually graded.");
    }

    @Test
    @DisplayName("exactly one indicator is visible, and it follows the active mode")
    void onlyTheActiveModeIsMarked() throws Exception {
        assertEquals(RailMode.DATASETS, rail().activeMode(), "Datasets is where the app opens");
        assertOnlyVisibleIndicatorIs(RailMode.DATASETS);

        onFxThread(() -> rail().activeModeProperty().set(RailMode.PACKAGES));
        assertOnlyVisibleIndicatorIs(RailMode.PACKAGES);

        onFxThread(() -> rail().activeModeProperty().set(RailMode.SETTINGS));
        assertOnlyVisibleIndicatorIs(RailMode.SETTINGS);
    }

    @Test
    @DisplayName("writes the rail's review pictures: in place, and magnified 4x")
    void writesTheReviewPictures() throws Exception {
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
            write(wholeWindow, "s01-t14-rail-" + theme);

            // The four top modes only. The whole rail magnified would be a 3000px-tall strip, and
            // what has to be looked at is the icons and the 2px bar beside the active one.
            Image magnified = onFxThread(() -> {
                layOut();
                Bounds railInScene = rail().region().localToScene(
                        rail().region().getLayoutBounds());
                Bounds packagesInScene = rail().item(RailMode.PACKAGES)
                        .localToScene(rail().item(RailMode.PACKAGES).getLayoutBounds());
                Bounds topFourModes = new BoundingBox(
                        railInScene.getMinX(), railInScene.getMinY(),
                        railInScene.getWidth(), packagesInScene.getMaxY() - railInScene.getMinY());
                return ShellSnapshot.magnified(application.root(), topFourModes, 4);
            });
            write(magnified, "s01-t14-rail-" + theme + "-4x");
        }
    }

    private void assertOnlyVisibleIndicatorIs(RailMode expected) throws Exception {
        for (RailMode mode : RailMode.values()) {
            boolean visible = onFxThread(() -> rail().indicator(mode).isVisible());
            if (mode == expected) {
                assertTrue(visible, expected + " is active, so its bar should be drawn");
            } else {
                assertFalse(visible, mode + " is not active, so its bar should not be drawn while "
                        + expected + " is. Two bars at once reads as two selected modes.");
            }
        }
    }

    private void write(Image image, String name) throws Exception {
        Path written = ShellSnapshot.write(image, name);
        assertTrue(Files.size(written) > 0, name + " came out empty");
    }

    private Rail rail() {
        return application.shell().rail();
    }

    private ShellFrame shell() {
        return application.shell();
    }
}
