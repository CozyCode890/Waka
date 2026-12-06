package waka.app;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

import javafx.animation.AnimationTimer;

/**
 * Measures real JavaFX pulse intervals on the FX application thread during an automated scroll
 * sweep. Skips the first {@link #WARM_UP_FRAMES} pulses for JIT/texture warm-up, then runs for
 * the requested duration (scrolling down during the first half and back up during the second).
 */
final class FrameMeter {

    /** 60fps frame budget in milliseconds. */
    static final double SIXTY_FPS_BUDGET_MILLIS = 16.7;

    /** Threshold above which a frame is counted as dropped (&gt; 25ms). */
    static final double DROPPED_FRAME_MILLIS = 25.0;

    /** 30fps degraded budget in milliseconds. */
    static final double THIRTY_FPS_BUDGET_MILLIS = 33.3;

    /** Initial pulses discarded before timing starts. */
    static final int WARM_UP_FRAMES = 30;

    /** Per-pulse scroll callback invoked on the JavaFX application thread. */
    @FunctionalInterface
    interface FrameAction {
        /**
         * @param direction {@code +1} during the downward half, {@code -1} during the upward half
         * @param progress  normalized triangle position from {@code 0.0} to {@code 1.0} and back
         */
        void onFrame(int direction, double progress);
    }

    /** Summary statistics computed across all measured pulses of one sweep. */
    record Measurement(
            String label,
            int frameCount,
            double minMillis,
            double averageMillis,
            double p95Millis,
            double maxMillis,
            int framesOver25Ms,
            double averageFps,
            double totalMillis) {

        boolean holdsStrictSixtyFps() {
            return p95Millis <= SIXTY_FPS_BUDGET_MILLIS;
        }

        boolean holdsSixtyFpsAsSeen() {
            return p95Millis <= DROPPED_FRAME_MILLIS;
        }

        boolean holdsThirtyFps() {
            return p95Millis <= THIRTY_FPS_BUDGET_MILLIS;
        }

        @Override
        public String toString() {
            return String.format(
                    Locale.ROOT,
                    "%s | frames=%d avg=%.2fms p95=%.2fms max=%.2fms >25ms=%d fps=%.1f",
                    label, frameCount, averageMillis, p95Millis, maxMillis,
                    framesOver25Ms, averageFps);
        }
    }

    private FrameMeter() {
    }

    /**
     * Starts an {@link AnimationTimer} sweep on the current (JavaFX application) thread and
     * delivers the resulting {@link Measurement} to {@code whenFinished}.
     */
    static void sweep(
            String label,
            Duration duration,
            FrameAction action,
            Consumer<Measurement> whenFinished,
            Consumer<Throwable> onError) {
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(duration, "duration");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(whenFinished, "whenFinished");
        Objects.requireNonNull(onError, "onError");

        long durationNanos = duration.toNanos();
        if (durationNanos <= 0L) {
            throw new IllegalArgumentException("duration must be positive: " + duration);
        }
        long halfDurationNanos = Math.max(1L, durationNanos / 2L);
        List<Double> frameMillis = new ArrayList<>(640);

        AnimationTimer timer = new AnimationTimer() {
            private int pulseNumber;
            private long previousNanos;
            private long measureStartNanos;
            private boolean activeStarted;

            @Override
            public void handle(long nowNanos) {
                try {
                    if (pulseNumber < WARM_UP_FRAMES) {
                        previousNanos = nowNanos;
                        pulseNumber++;
                        return;
                    }
                    if (!activeStarted) {
                        activeStarted = true;
                        measureStartNanos = nowNanos;
                        previousNanos = nowNanos;
                        pulseNumber++;
                        action.onFrame(1, 0.0);
                        return;
                    }

                    double frameMs = (nowNanos - previousNanos) / 1_000_000.0;
                    previousNanos = nowNanos;
                    frameMillis.add(frameMs);

                    long elapsedNanos = nowNanos - measureStartNanos;
                    if (elapsedNanos >= durationNanos) {
                        stop();
                        whenFinished.accept(summarise(label, frameMillis));
                        return;
                    }

                    int direction = elapsedNanos < halfDurationNanos ? 1 : -1;
                    double progress = elapsedNanos < halfDurationNanos
                            ? (double) elapsedNanos / halfDurationNanos
                            : Math.max(0.0,
                                    (double) (durationNanos - elapsedNanos) / halfDurationNanos);
                    action.onFrame(direction, progress);
                } catch (Throwable error) {
                    stop();
                    onError.accept(error);
                }
            }
        };
        timer.start();
    }

    private static Measurement summarise(String label, List<Double> frameMillis) {
        if (frameMillis.isEmpty()) {
            throw new IllegalStateException("No frames were measured for " + label);
        }
        double[] sorted = new double[frameMillis.size()];
        double total = 0.0;
        int over25Ms = 0;
        for (int i = 0; i < frameMillis.size(); i++) {
            double ms = frameMillis.get(i);
            sorted[i] = ms;
            total += ms;
            if (ms > DROPPED_FRAME_MILLIS) {
                over25Ms++;
            }
        }
        Arrays.sort(sorted);

        int p95Index = Math.max(0, Math.min(
                sorted.length - 1, (int) Math.ceil(sorted.length * 0.95) - 1));
        double avg = total / sorted.length;
        double avgFps = avg > 0.0 ? 1000.0 / avg : 0.0;

        return new Measurement(
                label,
                sorted.length,
                sorted[0],
                avg,
                sorted[p95Index],
                sorted[sorted.length - 1],
                over25Ms,
                avgFps,
                total);
    }
}
