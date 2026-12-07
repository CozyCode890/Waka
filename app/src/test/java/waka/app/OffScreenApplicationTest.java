package waka.app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import javafx.stage.Stage;

import waka.core.WakaPaths;
import waka.core.update.UpdateChecker;

/**
 * The harness every GUI test in this project inherits: one real JavaFX stage, driven by TestFX,
 * parked off the visible desktop.
 *
 * <p>A real stage rather than a headless one. The headless route on JavaFX is
 * {@code org.testfx:openjfx-monocle}, whose newest release targets JDK 12 and cannot be trusted
 * on JavaFX 27 - and it could never test Mica or the native caption anyway, which are two of the
 * things this stage exists to check. So the window genuinely exists; it is simply nowhere anyone
 * can see it.
 *
 * <p>Two consequences worth knowing before trusting a number out of a test that extends this:
 *
 * <ul>
 *   <li>A window parked off the desktop is throttled by the window manager. S00 measured 16.35ms
 *       visible against 31.64ms hidden for identical work, so frame times taken here are junk.
 *       Anything measuring performance has to ask for the screen instead.</li>
 *   <li>It launches {@link WakaApplication} itself, through {@code FxToolkit}, rather than
 *       building a stage of its own. That is on purpose: a harness that constructs its own window
 *       tests a startup path no user ever runs.</li>
 * </ul>
 *
 * <p>Two things about {@code FxToolkit} were found the hard way and are the reason the setup
 * below is not the three lines its documentation suggests:
 *
 * <ul>
 *   <li>{@code registerPrimaryStage()} boots JavaFX and SHOWS a stage of its own. Calling
 *       {@code setupApplication} straight after it hands {@link WakaApplication} a stage that is
 *       already visible, and {@code initStyle(UNIFIED)} then throws "Cannot set style once stage
 *       has been set visible" - so the test would be unable to test the only stage style Mica
 *       works on. {@code registerStage(Stage::new)} replaces the target with a fresh, unshown
 *       stage, which is what {@code start} is given.</li>
 *   <li>That stage of TestFX's own is a window on the screen, which must never happen without
 *       user permission, and no amount of care about our own window would have caught it. It is parked
 *       and hidden below, and {@link HiddenWindowTest} checks every window JavaFX has open
 *       rather than only ours.</li>
 * </ul>
 */
abstract class OffScreenApplicationTest {

    /** How long a value read on the JavaFX thread may take before the test gives up. */
    private static final long FX_TIMEOUT_SECONDS = 10;

    protected WakaApplication application;

    private Path testConfigDir;
    private Path testWekaHome;
    private Path testAudioDir;
    private String previousConfigDirProperty;
    private String previousWekaHomeProperty;
    private String previousRawWekaHomeProperty;
    private String previousOfflineProperty;
    private String previousWekaOfflineProperty;
    private String previousAudioDirProperty;
    private String previousUpdateCheckProperty;

    @BeforeAll
    static void bootJavaFxWithNothingOnScreen() throws TimeoutException {
        Stage testFxOwnStage = FxToolkit.registerPrimaryStage();
        FxToolkit.setupFixture(() -> {
            // Hiding every window would otherwise end the toolkit between tests.
            Platform.setImplicitExit(false);
            testFxOwnStage.setX(WakaApplication.OFFSCREEN_X);
            testFxOwnStage.setY(WakaApplication.OFFSCREEN_Y);
            testFxOwnStage.hide();
        });
    }

    @BeforeEach
    void launchWaka() throws IOException, TimeoutException {
        previousConfigDirProperty = System.getProperty(WakaPaths.CONFIG_DIR_PROPERTY);
        previousWekaHomeProperty = System.getProperty(WakaPaths.WEKA_HOME_PROPERTY);
        previousRawWekaHomeProperty = System.getProperty("WEKA_HOME");
        previousOfflineProperty = System.getProperty(WakaPaths.OFFLINE_PROPERTY);
        previousWekaOfflineProperty = System.getProperty("weka.packageManager.offline");
        previousAudioDirProperty = System.getProperty(WakaPaths.AUDIO_DIR_PROPERTY);
        previousUpdateCheckProperty = System.getProperty(UpdateChecker.ENABLED_PROPERTY);

        testConfigDir = Files.createTempDirectory("waka-test-config-");
        testWekaHome = Files.createTempDirectory("waka-test-weka-");
        testAudioDir = Files.createTempDirectory("waka-test-audio-");
        System.setProperty(WakaPaths.CONFIG_DIR_PROPERTY, testConfigDir.toString());
        System.setProperty(WakaPaths.WEKA_HOME_PROPERTY, testWekaHome.toString());
        System.setProperty("WEKA_HOME", testWekaHome.toString());
        System.setProperty(WakaPaths.OFFLINE_PROPERTY, "true");
        System.setProperty("weka.packageManager.offline", "true");
        System.setProperty(WakaPaths.AUDIO_DIR_PROPERTY, testAudioDir.toString());
        System.setProperty(UpdateChecker.ENABLED_PROPERTY, "false");

        // A fresh stage per test, never shown, so start() may still choose its style. Also means
        // one test cannot leave a window behind for FindWindowW to pick up in the next.
        FxToolkit.registerStage(Stage::new);
        application = (WakaApplication) FxToolkit.setupApplication(WakaApplication.class);
        WaitForAsyncUtils.waitForFxEvents();
    }

    @AfterEach
    void closeWaka() throws IOException, TimeoutException {
        try {
            FxToolkit.cleanupApplication(application);
        } finally {
            // stop() does not hide the stage, and launchWaka() makes a new one per test, so
            // without this every test left one more showing (off-screen) window behind.
            FxToolkit.cleanupStages();
            restoreSystemProperty(WakaPaths.CONFIG_DIR_PROPERTY, previousConfigDirProperty);
            restoreSystemProperty(WakaPaths.WEKA_HOME_PROPERTY, previousWekaHomeProperty);
            restoreSystemProperty("WEKA_HOME", previousRawWekaHomeProperty);
            restoreSystemProperty(WakaPaths.OFFLINE_PROPERTY, previousOfflineProperty);
            restoreSystemProperty("weka.packageManager.offline", previousWekaOfflineProperty);
            restoreSystemProperty(WakaPaths.AUDIO_DIR_PROPERTY, previousAudioDirProperty);
            restoreSystemProperty(UpdateChecker.ENABLED_PROPERTY, previousUpdateCheckProperty);
            deleteDirectory(testConfigDir);
            deleteDirectory(testWekaHome);
            deleteDirectory(testAudioDir);
        }
    }

    /** Isolated temporary configuration directory active for the current test. */
    protected Path configDir() {
        return testConfigDir;
    }

    /** Isolated temporary {@code WEKA_HOME} directory active for the current test. */
    protected Path wekaHome() {
        return testWekaHome;
    }

    /** Isolated empty temporary audio directory active for the current test. */
    protected Path audioDir() {
        return testAudioDir;
    }

    private static void restoreSystemProperty(String key, String previousValue) {
        if (previousValue == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, previousValue);
        }
    }

    private static void deleteDirectory(Path dir) throws IOException {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        IOException lastFailure = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                List<Path> paths;
                try (Stream<Path> walk = Files.walk(dir)) {
                    paths = walk.sorted(Comparator.reverseOrder()).toList();
                }
                for (Path path : paths) {
                    Files.deleteIfExists(path);
                }
                return;
            } catch (IOException ex) {
                lastFailure = ex;
                System.gc();
                try {
                    Thread.sleep(40);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw ex;
                }
            }
        }
        if (lastFailure != null && Files.exists(dir)) {
            throw lastFailure;
        }
    }

    protected Stage stage() {
        return application.stage();
    }

    /**
     * Read or change something on the JavaFX application thread and wait for the answer.
     *
     * <p>Every scene graph and stage property belongs to that thread. Reading one from the test
     * thread mostly appears to work, which is worse than failing: it produces a value that was
     * true at some unspecified moment. Go through here instead.
     */
    protected <T> T onFxThread(Callable<T> work) throws Exception {
        T result = WaitForAsyncUtils.asyncFx(work).get(FX_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        WaitForAsyncUtils.waitForFxEvents();
        return result;
    }

    /** The same, for work with nothing to return. */
    protected void onFxThread(Runnable work) throws Exception {
        onFxThread(() -> {
            work.run();
            return null;
        });
    }

    /**
     * How far a measured size may sit from the expected one: a hundredth of a logical pixel.
     *
     * <p>This is not slack for a wrong number. It is forty times smaller than the 0.4px this
     * display's pixel grid already moves things by, and four hundred times smaller than the 4px
     * step the shell geometry uses, so a status bar that came out 24px still fails. It is
     * here because JavaFX snaps in float arithmetic: a height that is exactly 22.4 when worked out
     * by hand comes back from the scene graph as 22.4000244140625.
     */
    protected static final double FLOAT_NOISE = 0.01;

    /**
     * A shell geometry width, as this display can actually paint it.
     *
     * <p>JavaFX rounds a region UP to a whole device pixel so its edges stay crisp. This machine
     * runs Windows at 120 DPI, which is 125%, so one device pixel is 0.8 logical px and only
     * multiples of 0.8 survive untouched: 48 and 260 come through exactly, while 22, 26, 34, 35
     * and the 2px accent bar each gain up to 0.4px. At 100% every graded number is already on the
     * grid and this returns it unchanged.
     *
     * <p>This does not re-grade anything. The graded number is what goes in, and the alternative -
     * turning snapping off to land on 22.0 exactly - puts the edge in the middle of a device
     * pixel, where Windows blends it into two grey lines instead of drawing one.
     */
    protected double widthAsDrawn(double graded) throws Exception {
        return snappedUp(graded, onFxThread(() -> stage().getOutputScaleX()));
    }

    /** The same for a height. See {@link #widthAsDrawn}. */
    protected double heightAsDrawn(double graded) throws Exception {
        return snappedUp(graded, onFxThread(() -> stage().getOutputScaleY()));
    }

    private static double snappedUp(double graded, double devicePixelsPerLogicalPixel) {
        return Math.ceil(graded * devicePixelsPerLogicalPixel) / devicePixelsPerLogicalPixel;
    }

    /**
     * A region's size and position in the scene, after a forced layout pass.
     *
     * <p>The layout is forced rather than waited for. A scene that has been shown has usually laid
     * itself out, but "usually" in a test is a flake: reading bounds one pulse too early returns
     * zeros, which look exactly like a region that was never sized.
     */
    protected Bounds boundsOf(Node node) throws Exception {
        return onFxThread(() -> {
            layOut();
            return node.localToScene(node.getLayoutBounds());
        });
    }

    /** Force a style and layout pass. Must be called on the JavaFX thread. */
    protected void layOut() {
        Region root = application.root();
        root.applyCss();
        root.layout();
    }

    /** The scene's width and height in logical pixels. */
    protected double sceneWidth() throws Exception {
        return onFxThread(() -> stage().getScene().getWidth());
    }

    protected double sceneHeight() throws Exception {
        return onFxThread(() -> stage().getScene().getHeight());
    }
}
