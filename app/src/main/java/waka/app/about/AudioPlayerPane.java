package waka.app.about;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.util.Duration;

import waka.app.Geometry;
import waka.core.AppMetadata;
import waka.core.i18n.Strings;

/**
 * Embedded {@code javafx.media} player for user-supplied audio in {@code assets/audio/}, falling
 * back to opening the official video URL when the directory is empty or playback fails.
 */
public final class AudioPlayerPane {

    private static final List<String> SUPPORTED_EXTENSIONS =
            List.of(".mp3", ".wav", ".m4a", ".aac", ".aiff");
    private static final String README_NAME = "readme.md";
    private static final double DEFAULT_VOLUME = 0.7;
    private static final double VOLUME_SLIDER_WIDTH = 96;

    private final Consumer<String> externalUrlOpener;
    private final VBox root = new VBox(Geometry.SPACING * 2);
    private final Label trackLabel = new Label();
    private final Label emptyHintLabel = new Label();
    private final Label errorLabel = new Label();

    private final VBox controlsBox = new VBox(Geometry.SPACING * 2);
    private final FontIcon playPauseIcon = new FontIcon(Feather.PLAY);
    private final Button playPauseButton = new Button(Strings.get("about.audio.play"));
    private final Button stopButton = new Button(Strings.get("about.audio.stop"));
    private final Slider seekSlider = new Slider(0, 1, 0);
    private final Label timeLabel = new Label();
    private final Slider volumeSlider = new Slider(0, 1, DEFAULT_VOLUME);
    private final Button fallbackVideoButton = new Button(Strings.get("about.audio.openVideo"));

    private MediaPlayer mediaPlayer;
    private Path currentAudioFile;
    private boolean hasAudioFile;
    private boolean hasError;
    private boolean userSeeking;

    public AudioPlayerPane(Path audioDir, Consumer<String> externalUrlOpener) {
        this.externalUrlOpener = externalUrlOpener != null ? externalUrlOpener : ignored -> { };

        buildUi();
        reloadAudioDirectory(audioDir);
    }

    /** Root JavaFX container for this audio player pane. */
    public Region region() {
        return root;
    }

    public Button playPauseButton() {
        return playPauseButton;
    }

    public Button stopButton() {
        return stopButton;
    }

    public Button fallbackVideoButton() {
        return fallbackVideoButton;
    }

    public Label trackLabel() {
        return trackLabel;
    }

    public Label errorLabel() {
        return errorLabel;
    }

    public Slider seekSlider() {
        return seekSlider;
    }

    public Slider volumeSlider() {
        return volumeSlider;
    }

    public Label timeLabel() {
        return timeLabel;
    }

    public boolean hasAudioFile() {
        return hasAudioFile;
    }

    public boolean hasError() {
        return hasError;
    }

    /** Current {@link MediaPlayer.Status}, or {@code null} if no player is active. */
    public MediaPlayer.Status playerStatus() {
        return mediaPlayer != null ? mediaPlayer.getStatus() : null;
    }

    /** Scans {@code dir} for a supported audio file and updates the player or fallback UI. */
    public void reloadAudioDirectory(Path dir) {
        disposePlayer();
        clearError();
        currentAudioFile = findFirstAudioFile(dir);
        hasAudioFile = currentAudioFile != null;

        if (!hasAudioFile) {
            trackLabel.setText(Strings.get("about.audio.emptyTrack"));
            String displayDir = dir != null
                    ? dir.toAbsolutePath().normalize().toString()
                    : "assets/audio";
            emptyHintLabel.setText(Strings.format("about.audio.emptyHint", displayDir));
            updateSectionVisibility(false, false);
            return;
        }

        trackLabel.setText(currentAudioFile.getFileName().toString());
        timeLabel.setText(Strings.format(
                "about.audio.time", formatDuration(Duration.ZERO), formatDuration(Duration.ZERO)));
        seekSlider.setMin(0);
        seekSlider.setMax(1);
        seekSlider.setValue(0);
        updatePlayingState(false);
        updateSectionVisibility(true, false);

        try {
            String uri = currentAudioFile.toAbsolutePath().normalize().toUri().toString();
            Media media = new Media(uri);
            media.setOnError(() -> runOnFx(() -> handleMediaFailure(media.getError())));

            MediaPlayer player = new MediaPlayer(media);
            this.mediaPlayer = player;
            player.volumeProperty().bind(volumeSlider.valueProperty());
            player.setOnError(() -> runOnFx(() -> handleMediaFailure(player.getError())));
            player.setOnReady(() -> runOnFx(() -> updateDurationAndTime(player)));
            player.setOnPlaying(() -> runOnFx(() -> updatePlayingState(true)));
            player.setOnPaused(() -> runOnFx(() -> updatePlayingState(false)));
            player.setOnStopped(() -> runOnFx(() -> {
                updatePlayingState(false);
                seekSlider.setValue(0);
                updateDurationAndTime(player);
            }));
            player.setOnEndOfMedia(() -> runOnFx(() -> {
                player.stop();
                player.seek(Duration.ZERO);
                updatePlayingState(false);
                seekSlider.setValue(0);
                updateDurationAndTime(player);
            }));
            player.currentTimeProperty().addListener((obs, oldTime, newTime) ->
                    runOnFx(() -> updateCurrentTime(player, newTime)));
            player.totalDurationProperty().addListener((obs, oldDuration, newDuration) ->
                    runOnFx(() -> updateDurationAndTime(player)));
            player.statusProperty().addListener((obs, oldStatus, newStatus) ->
                    runOnFx(() -> updatePlayingState(newStatus == MediaPlayer.Status.PLAYING)));

            if (media.getError() != null) {
                handleMediaFailure(media.getError());
            } else if (player.getError() != null) {
                handleMediaFailure(player.getError());
            }
        } catch (RuntimeException ex) {
            handleMediaFailure(ex);
        }
    }

    /** Stops and disposes the active {@link MediaPlayer}, if any. */
    public void dispose() {
        disposePlayer();
    }

    private void buildUi() {
        root.getStyleClass().add("waka-audio-player");
        root.setMaxWidth(Double.MAX_VALUE);

        FontIcon musicIcon = new FontIcon(Feather.MUSIC);
        musicIcon.getStyleClass().add("waka-audio-icon");

        trackLabel.getStyleClass().addAll("waka-body-small", "waka-audio-track");
        trackLabel.setWrapText(true);
        HBox.setHgrow(trackLabel, Priority.ALWAYS);

        HBox trackRow = new HBox(Geometry.SPACING * 2, musicIcon, trackLabel);
        trackRow.setAlignment(Pos.CENTER_LEFT);

        emptyHintLabel.getStyleClass().addAll("waka-caption", "waka-audio-empty-hint");
        emptyHintLabel.setWrapText(true);

        errorLabel.getStyleClass().addAll("waka-caption", "waka-option-error");
        errorLabel.setWrapText(true);

        playPauseButton.setGraphic(playPauseIcon);
        playPauseButton.setGraphicTextGap(6);
        playPauseButton.getStyleClass().addAll(
                "waka-toolbar-button", "waka-toolbar-button-primary", "waka-audio-play-btn");
        fixToControlHeight(playPauseButton);
        playPauseButton.setOnAction(event -> togglePlayPause());

        FontIcon stopIcon = new FontIcon(Feather.SQUARE);
        stopButton.setGraphic(stopIcon);
        stopButton.setGraphicTextGap(6);
        stopButton.getStyleClass().addAll("waka-toolbar-button", "waka-audio-stop-btn");
        fixToControlHeight(stopButton);
        stopButton.setOnAction(event -> stopPlayback());

        seekSlider.getStyleClass().add("waka-audio-seek");
        seekSlider.setAccessibleText(Strings.get("about.audio.seek.accessible"));
        HBox.setHgrow(seekSlider, Priority.ALWAYS);
        seekSlider.setOnMousePressed(event -> userSeeking = true);
        seekSlider.setOnMouseReleased(event -> {
            commitSeek();
            userSeeking = false;
        });
        seekSlider.valueChangingProperty().addListener((obs, wasChanging, isChanging) -> {
            if (wasChanging && !isChanging) {
                commitSeek();
                userSeeking = false;
            }
        });

        timeLabel.getStyleClass().addAll("waka-mono", "waka-caption", "waka-audio-time");
        timeLabel.setMinWidth(Region.USE_PREF_SIZE);

        FontIcon volumeIcon = new FontIcon(Feather.VOLUME_2);
        volumeIcon.getStyleClass().add("waka-audio-icon");

        volumeSlider.getStyleClass().add("waka-audio-volume");
        volumeSlider.setAccessibleText(Strings.get("about.audio.volume.accessible"));
        volumeSlider.setMinWidth(VOLUME_SLIDER_WIDTH);
        volumeSlider.setPrefWidth(VOLUME_SLIDER_WIDTH);
        volumeSlider.setMaxWidth(VOLUME_SLIDER_WIDTH);

        HBox transportRow = new HBox(
                Geometry.SPACING * 2,
                playPauseButton,
                stopButton,
                seekSlider,
                timeLabel,
                volumeIcon,
                volumeSlider);
        transportRow.setAlignment(Pos.CENTER_LEFT);
        controlsBox.getChildren().setAll(transportRow);

        FontIcon videoIcon = new FontIcon(Feather.EXTERNAL_LINK);
        fallbackVideoButton.setGraphic(videoIcon);
        fallbackVideoButton.setGraphicTextGap(6);
        fallbackVideoButton.getStyleClass().addAll("waka-toolbar-button", "waka-audio-video-btn");
        fixToControlHeight(fallbackVideoButton);
        fallbackVideoButton.setOnAction(
                event -> externalUrlOpener.accept(AppMetadata.OFFICIAL_VIDEO_URL));

        root.getChildren().setAll(
                trackRow,
                emptyHintLabel,
                controlsBox,
                errorLabel,
                fallbackVideoButton);
    }

    private void togglePlayPause() {
        if (mediaPlayer == null || hasError) {
            return;
        }
        try {
            if (mediaPlayer.getStatus() == MediaPlayer.Status.PLAYING) {
                mediaPlayer.pause();
            } else {
                mediaPlayer.play();
            }
        } catch (RuntimeException ex) {
            handleMediaFailure(ex);
        }
    }

    private void stopPlayback() {
        if (mediaPlayer == null) {
            return;
        }
        try {
            mediaPlayer.stop();
        } catch (RuntimeException ex) {
            handleMediaFailure(ex);
        }
    }

    private void commitSeek() {
        if (mediaPlayer == null || hasError) {
            return;
        }
        try {
            mediaPlayer.seek(Duration.millis(seekSlider.getValue()));
        } catch (RuntimeException ex) {
            handleMediaFailure(ex);
        }
    }

    private void updateDurationAndTime(MediaPlayer player) {
        if (player != this.mediaPlayer) {
            return;
        }
        Duration total = sanitizeDuration(player.getTotalDuration());
        Duration current = sanitizeDuration(player.getCurrentTime());
        double maxMillis = Math.max(1.0, total.toMillis());
        seekSlider.setMax(maxMillis);
        if (!userSeeking) {
            seekSlider.setValue(Math.min(maxMillis, current.toMillis()));
        }
        timeLabel.setText(Strings.format(
                "about.audio.time", formatDuration(current), formatDuration(total)));
    }

    private void updateCurrentTime(MediaPlayer player, Duration newTime) {
        if (player != this.mediaPlayer) {
            return;
        }
        Duration total = sanitizeDuration(player.getTotalDuration());
        Duration current = sanitizeDuration(newTime);
        if (!userSeeking) {
            double maxMillis = Math.max(1.0, total.toMillis());
            if (seekSlider.getMax() != maxMillis) {
                seekSlider.setMax(maxMillis);
            }
            seekSlider.setValue(Math.min(maxMillis, current.toMillis()));
        }
        timeLabel.setText(Strings.format(
                "about.audio.time", formatDuration(current), formatDuration(total)));
    }

    private void updatePlayingState(boolean playing) {
        playPauseIcon.setIconCode(playing ? Feather.PAUSE : Feather.PLAY);
        playPauseButton.setText(playing
                ? Strings.get("about.audio.pause")
                : Strings.get("about.audio.play"));
    }

    private void handleMediaFailure(Throwable error) {
        hasError = true;
        String fileName = currentAudioFile != null
                ? currentAudioFile.getFileName().toString()
                : Strings.get("about.audio.emptyTrack");
        String detail = error != null && error.getMessage() != null && !error.getMessage().isBlank()
                ? error.getMessage().trim()
                : (error != null ? error.getClass().getSimpleName() : "");
        errorLabel.setText(Strings.format("about.audio.error", fileName, detail));
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
        playPauseButton.setDisable(true);
        stopButton.setDisable(true);
        seekSlider.setDisable(true);
        updateSectionVisibility(hasAudioFile, true);
    }

    private void clearError() {
        hasError = false;
        errorLabel.setText("");
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
        playPauseButton.setDisable(false);
        stopButton.setDisable(false);
        seekSlider.setDisable(false);
    }

    private void updateSectionVisibility(boolean showControls, boolean showFallback) {
        emptyHintLabel.setVisible(!showControls);
        emptyHintLabel.setManaged(!showControls);

        controlsBox.setVisible(showControls);
        controlsBox.setManaged(showControls);

        boolean fallbackVisible = !showControls || showFallback;
        fallbackVideoButton.setVisible(fallbackVisible);
        fallbackVideoButton.setManaged(fallbackVisible);
    }

    private void disposePlayer() {
        MediaPlayer player = this.mediaPlayer;
        this.mediaPlayer = null;
        if (player == null) {
            return;
        }
        try {
            player.volumeProperty().unbind();
            player.setOnError(null);
            player.setOnReady(null);
            player.setOnPlaying(null);
            player.setOnPaused(null);
            player.setOnStopped(null);
            player.setOnEndOfMedia(null);
            player.stop();
        } catch (RuntimeException ignored) {
            // Best-effort media player cleanup.
        }
        try {
            player.dispose();
        } catch (RuntimeException ignored) {
            // Best-effort media player cleanup.
        }
    }

    private static Path findFirstAudioFile(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) {
            return null;
        }
        try (Stream<Path> entries = Files.list(dir)) {
            return entries
                    .filter(Files::isRegularFile)
                    .filter(AudioPlayerPane::isSupportedAudioFile)
                    .sorted(Comparator.comparing(
                            p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .findFirst()
                    .orElse(null);
        } catch (IOException ex) {
            return null;
        }
    }

    private static boolean isSupportedAudioFile(Path path) {
        Path fileNamePath = path.getFileName();
        if (fileNamePath == null) {
            return false;
        }
        String lower = fileNamePath.toString().toLowerCase(Locale.ROOT);
        if (README_NAME.equals(lower)) {
            return false;
        }
        for (String ext : SUPPORTED_EXTENSIONS) {
            if (lower.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    private static Duration sanitizeDuration(Duration duration) {
        if (duration == null || duration.isUnknown() || duration.isIndefinite()
                || duration.lessThan(Duration.ZERO)) {
            return Duration.ZERO;
        }
        return duration;
    }

    private static String formatDuration(Duration duration) {
        long totalSeconds = Math.max(0L, (long) Math.floor(duration.toSeconds()));
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    private static void runOnFx(Runnable work) {
        Objects.requireNonNull(work, "work");
        if (Platform.isFxApplicationThread()) {
            work.run();
        } else {
            Platform.runLater(work);
        }
    }

    private static void fixToControlHeight(Region control) {
        control.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
    }
}
