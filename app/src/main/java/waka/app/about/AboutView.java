package waka.app.about;

import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Consumer;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import waka.app.Geometry;
import waka.app.shell.HostedPanel;
import waka.core.AppMetadata;
import waka.core.i18n.Strings;

/**
 * Non-modal About screen hosted inside {@link waka.app.shell.HostedPanelHost}, presenting Waka
 * version metadata, University of Waikato Weka attribution, GPL-3.0-or-later and third-party
 * notices, update status slot, and the {@link AudioPlayerPane}.
 */
public final class AboutView {

    private final Consumer<String> externalUrlOpener;
    private final ScrollPane scrollPane = new ScrollPane();
    private final VBox page = new VBox();
    private final HostedPanel hostedPanel;

    private final AudioPlayerPane audioPlayer;
    private final Button checkUpdatesButton = new Button(Strings.get("about.updates.check"));
    private final Label updateStatusLabel = new Label(Strings.get("about.updates.idle"));
    private final Hyperlink updateReleaseLink = new Hyperlink();

    private Runnable onCheckForUpdates;
    private String activeReleaseUrl;

    public AboutView(Path audioDir, Consumer<String> externalUrlOpener) {
        this.externalUrlOpener = externalUrlOpener != null ? externalUrlOpener : ignored -> { };
        this.audioPlayer = new AudioPlayerPane(audioDir, this.externalUrlOpener);

        page.getStyleClass().add("waka-about-page");
        page.setMaxWidth(Double.MAX_VALUE);
        page.getChildren().setAll(
                buildHeaderCard(),
                buildWekaAttributionCard(),
                buildLicenseCard(),
                buildAudioCard());

        scrollPane.getStyleClass().add("waka-about-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setContent(page);

        hostedPanel = new HostedPanel("about", Strings.get("about.title"), scrollPane);
    }

    /** The {@link HostedPanel} descriptor registered with {@link waka.app.shell.HostedPanelHost}. */
    public HostedPanel hostedPanel() {
        return hostedPanel;
    }

    /** The single root JavaFX node reparented across Docked, Pop-out, and Tab hosts. */
    public Region region() {
        return scrollPane;
    }

    /** Embedded audio player pane for {@code assets/audio/}. */
    public AudioPlayerPane audioPlayer() {
        return audioPlayer;
    }

    public Button checkUpdatesButton() {
        return checkUpdatesButton;
    }

    public Label updateStatusLabel() {
        return updateStatusLabel;
    }

    /** Registers the action invoked when the user clicks {@link #checkUpdatesButton()}. */
    public void setOnCheckForUpdates(Runnable action) {
        this.onCheckForUpdates = action;
        checkUpdatesButton.setDisable(action == null);
    }

    /** Updates the release check status message and optional clickable release URL. */
    public void showUpdateStatus(String statusText, String optionalReleaseUrl) {
        updateStatusLabel.setText(statusText == null ? "" : statusText);
        if (optionalReleaseUrl != null && !optionalReleaseUrl.isBlank()) {
            activeReleaseUrl = optionalReleaseUrl.trim();
            updateReleaseLink.setText(activeReleaseUrl);
            updateReleaseLink.setTooltip(new Tooltip(activeReleaseUrl));
            updateReleaseLink.setVisible(true);
            updateReleaseLink.setManaged(true);
        } else {
            activeReleaseUrl = null;
            updateReleaseLink.setText("");
            updateReleaseLink.setTooltip(null);
            updateReleaseLink.setVisible(false);
            updateReleaseLink.setManaged(false);
        }
    }

    /** Releases active media player resources during shutdown. */
    public void dispose() {
        audioPlayer.dispose();
    }

    private VBox buildHeaderCard() {
        Label appNameLabel = new Label(AppMetadata.APP_NAME);
        appNameLabel.getStyleClass().addAll("waka-subtitle", "waka-about-title");

        Label versionBadge = new Label(
                Strings.format("about.header.version", AppMetadata.APP_VERSION));
        versionBadge.getStyleClass().addAll("waka-mono", "waka-caption", "waka-about-version-badge");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Hyperlink githubLink = createExternalLink(
                Strings.get("about.header.github"), AppMetadata.GITHUB_REPO_URL);

        HBox titleRow = new HBox(Geometry.SPACING * 2, appNameLabel, versionBadge, spacer, githubLink);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        Label subtitleLabel = new Label(Strings.get("about.header.subtitle"));
        subtitleLabel.getStyleClass().addAll("waka-body-small", "waka-about-body");
        subtitleLabel.setWrapText(true);

        Label distributorLabel = new Label(Strings.get("about.header.distributor"));
        distributorLabel.getStyleClass().addAll("waka-caption", "waka-about-muted");
        distributorLabel.setWrapText(true);

        checkUpdatesButton.getStyleClass().addAll("waka-toolbar-button", "waka-about-update-btn");
        fixToControlHeight(checkUpdatesButton);
        checkUpdatesButton.setDisable(onCheckForUpdates == null);
        checkUpdatesButton.setOnAction(event -> {
            if (onCheckForUpdates != null) {
                onCheckForUpdates.run();
            }
        });

        updateStatusLabel.getStyleClass().addAll("waka-caption", "waka-about-update-status");
        updateStatusLabel.setWrapText(true);
        HBox.setHgrow(updateStatusLabel, Priority.ALWAYS);

        updateReleaseLink.getStyleClass().add("waka-about-link");
        updateReleaseLink.setVisible(false);
        updateReleaseLink.setManaged(false);
        updateReleaseLink.setOnAction(event -> {
            if (activeReleaseUrl != null && !activeReleaseUrl.isBlank()) {
                externalUrlOpener.accept(activeReleaseUrl);
            }
        });

        HBox updateRow = new HBox(Geometry.SPACING * 2, checkUpdatesButton, updateStatusLabel);
        updateRow.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(
                Geometry.SPACING * 2,
                titleRow,
                subtitleLabel,
                distributorLabel,
                updateRow,
                updateReleaseLink);
        card.getStyleClass().add("waka-about-card");
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private VBox buildWekaAttributionCard() {
        Label head = new Label(Strings.get("about.weka.title"));
        head.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        Label creditLabel = new Label(Strings.get("about.weka.credit"));
        creditLabel.getStyleClass().addAll("waka-body-small", "waka-about-body");
        creditLabel.setWrapText(true);

        Label dependencyLabel = new Label(Strings.format(
                "about.weka.dependency",
                AppMetadata.WEKA_MAVEN_COORDINATE,
                AppMetadata.WEKA_FULL_COORDINATE));
        dependencyLabel.getStyleClass().addAll("waka-mono", "waka-caption", "waka-about-coordinate");
        dependencyLabel.setWrapText(true);

        Label noteLabel = new Label(Strings.get("about.weka.note"));
        noteLabel.getStyleClass().addAll("waka-caption", "waka-about-muted");
        noteLabel.setWrapText(true);

        Hyperlink wekaLink = createExternalLink(
                Strings.get("about.weka.homepage"), AppMetadata.WEKA_URL);

        VBox card = new VBox(
                Geometry.SPACING * 2,
                head,
                creditLabel,
                dependencyLabel,
                noteLabel,
                wekaLink);
        card.getStyleClass().add("waka-about-card");
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private VBox buildLicenseCard() {
        Label head = new Label(Strings.get("about.license.title"));
        head.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        Label gplTitle = new Label(Strings.get("about.license.gplTitle"));
        gplTitle.getStyleClass().addAll("waka-body-small", "waka-about-emphasis");
        gplTitle.setWrapText(true);

        Label gplBody = new Label(Strings.get("about.license.gplBody"));
        gplBody.getStyleClass().addAll("waka-caption", "waka-about-body");
        gplBody.setWrapText(true);

        Label thirdPartyTitle = new Label(Strings.get("about.license.thirdPartyTitle"));
        thirdPartyTitle.getStyleClass().addAll("waka-caption", "waka-about-emphasis");

        VBox noticesList = new VBox(
                Geometry.SPACING,
                createNoticeLine(Strings.get("about.license.notice.ikonli")),
                createNoticeLine(Strings.get("about.license.notice.atlantafx")),
                createNoticeLine(Strings.get("about.license.notice.commonsCompress")),
                createNoticeLine(Strings.get("about.license.notice.javafx")));

        VBox card = new VBox(
                Geometry.SPACING * 2,
                head,
                gplTitle,
                gplBody,
                thirdPartyTitle,
                noticesList);
        card.getStyleClass().add("waka-about-card");
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private VBox buildAudioCard() {
        Label head = new Label(Strings.get("about.audio.title"));
        head.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        VBox card = new VBox(Geometry.SPACING * 2, head, audioPlayer.region());
        card.getStyleClass().add("waka-about-card");
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private Hyperlink createExternalLink(String text, String url) {
        Objects.requireNonNull(url, "url");
        FontIcon icon = new FontIcon(Feather.EXTERNAL_LINK);
        icon.getStyleClass().add("waka-about-link-icon");

        Hyperlink link = new Hyperlink(text);
        link.setGraphic(icon);
        link.setGraphicTextGap(5);
        link.getStyleClass().add("waka-about-link");
        link.setTooltip(new Tooltip(url));
        link.setOnAction(event -> externalUrlOpener.accept(url));
        return link;
    }

    private static Label createNoticeLine(String text) {
        Label label = new Label(text);
        label.getStyleClass().addAll("waka-caption", "waka-about-muted");
        label.setWrapText(true);
        return label;
    }

    private static void fixToControlHeight(Region control) {
        control.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
    }
}
