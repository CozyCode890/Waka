package waka.app;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.transform.Transform;

/**
 * Writes what the application actually rendered to a PNG, so a region can be looked at and graded
 * without putting a window on anyone's screen.
 *
 * <p>This exists because of the gap S01-T12 left open: eight tests prove the shell's geometry and
 * colour are what DESIGN.md locks, and not one of them can say whether the result looks right. The
 * honest answer to that used to be "wait for S01-T29 and the screen". It does not have to be:
 * {@code Scene.snapshot} renders the scene graph on demand, and a scene parked at -4000,-4000
 * renders exactly the same pixels as one in front of the user. So the review picture is the real
 * one - the regions, the sizes and the fills the running application produced - and D-030's rule
 * about the screen is never touched.
 *
 * <p>Two things a snapshot cannot show, and claiming otherwise would be a lie:
 *
 * <ul>
 *   <li><b>Mica.</b> The backdrop is drawn by the window manager BELOW the scene, so with Mica on
 *       the snapshot comes out transparent where the backdrop would be. The pictures are therefore
 *       written with Mica off, which is also the half of this stage's second exit test that says
 *       the application must look finished without it. Grading Mica itself needs the screen.</li>
 *   <li><b>The native caption.</b> Windows draws it outside the scene, so it is not in the frame.
 *       What the picture shows is everything below it.</li>
 * </ul>
 *
 * <p>No AWT reaches the application: {@code java.desktop} is used here, in test scope, and D-016's
 * jlink image still links only the JDK and {@code javafx.*}.
 */
final class ShellSnapshot {

    /** Build output, so {@code mvn clean} takes the pictures with it. */
    private static final Path DIRECTORY = Path.of("target", "shell-review");

    /**
     * Write one rendered image as a PNG and answer where it went.
     *
     * <p>The pixel copy is done by hand rather than through {@code SwingFXUtils}, which would mean
     * adding {@code javafx-swing} as a dependency to convert a buffer this project can walk in
     * four lines.
     */
    static Path write(Image image, String name) throws IOException {
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();

        PixelReader pixels = image.getPixelReader();
        BufferedImage buffer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                buffer.setRGB(x, y, pixels.getArgb(x, y));
            }
        }

        Files.createDirectories(DIRECTORY);
        Path file = DIRECTORY.resolve(name + ".png");
        ImageIO.write(buffer, "png", file.toFile());
        return file;
    }

    /**
     * Render one rectangle of a node, magnified, so that something 2px wide can be looked at.
     *
     * <p>Taken from the scene root with a viewport rather than from the region itself, because a
     * region that paints nothing - which is most of this shell, since each surface is the window's
     * own material - snapshots as transparent when it is lifted out on its own. Coming at it
     * through the root keeps whatever is behind it.
     *
     * <p>The viewport is given in the TRANSFORMED coordinate space, so it is multiplied by the
     * scale as well. A viewport in unscaled coordinates silently captures the wrong rectangle
     * rather than failing, which is the sort of thing that is noticed three regions later.
     *
     * @param areaInRoot the rectangle to capture, in the root's own coordinates
     */
    static Image magnified(Node root, Bounds areaInRoot, double scale) {
        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setTransform(Transform.scale(scale, scale));
        parameters.setViewport(new Rectangle2D(
                areaInRoot.getMinX() * scale,
                areaInRoot.getMinY() * scale,
                areaInRoot.getWidth() * scale,
                areaInRoot.getHeight() * scale));
        return root.snapshot(parameters, null);
    }

    private ShellSnapshot() {
    }
}
