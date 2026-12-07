package waka.app.settings;

import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import waka.app.Geometry;
import waka.app.ThemeService;
import waka.app.shell.HostedPanel;
import waka.app.shell.RailSide;
import waka.core.i18n.Strings;
import waka.core.packages.PackageEnvironmentInfo;

/**
 * Application preferences view presented inside {@link waka.app.shell.HostedPanelHost}.
 *
 * <p>Binds live to theme mode, activity rail side, Mica material, and bottom panel height so every
 * change applies immediately and persists through {@link waka.core.settings.SettingsStore}.
 */
public final class SettingsView {

    private static final int MIN_BOTTOM_PANEL_HEIGHT = 120;
    private static final int MAX_BOTTOM_PANEL_HEIGHT = 480;
    private static final int BOTTOM_PANEL_STEP = 16;
    private static final double ACCENT_SWATCH_SIZE = 16;

    private final ScrollPane scrollPane = new ScrollPane();
    private final VBox page = new VBox();
    private final HostedPanel hostedPanel;

    private final Map<ThemeService.Mode, ToggleButton> themeButtons =
            new EnumMap<>(ThemeService.Mode.class);
    private final Map<RailSide, ToggleButton> railSideButtons = new EnumMap<>(RailSide.class);
    private final ToggleButton micaToggle = new ToggleButton();
    private final ToggleButton checkForUpdatesToggle = new ToggleButton();
    private final Spinner<Integer> bottomPanelHeightSpinner;
    private final Label accentValueLabel = new Label();
    private final TextField configDirField = new TextField();
    private final TextField wekaHomeField = new TextField();
    private final Label packagesDirValueLabel = new Label();
    private final Label offlineModeValueLabel = new Label();
    private final VBox wekaPropsBox = new VBox(Geometry.SPACING);
    private final Button aboutButton = new Button(Strings.get("settings.about.button"));

    private BooleanProperty boundCheckForUpdates;
    private ChangeListener<Boolean> checkForUpdatesListener;
    private Runnable onOpenAbout;
    private boolean syncingFromModel;

    public SettingsView(
            ThemeService themeService,
            ObjectProperty<RailSide> railSideProperty,
            BooleanProperty micaEnabledProperty,
            DoubleProperty bottomPanelHeightProperty,
            Path configDir,
            String accentValue) {
        Objects.requireNonNull(themeService, "themeService");
        Objects.requireNonNull(railSideProperty, "railSideProperty");
        Objects.requireNonNull(micaEnabledProperty, "micaEnabledProperty");
        Objects.requireNonNull(bottomPanelHeightProperty, "bottomPanelHeightProperty");
        Objects.requireNonNull(configDir, "configDir");
        Objects.requireNonNull(accentValue, "accentValue");

        Label heading = new Label(Strings.get("settings.heading"));
        heading.getStyleClass().addAll("waka-subtitle", "waka-settings-heading");

        Label subtitle = new Label(Strings.get("settings.subtitle"));
        subtitle.getStyleClass().addAll("waka-body-small", "waka-settings-subtitle");

        VBox headerBlock = new VBox(Geometry.SPACING, heading, subtitle);
        headerBlock.getStyleClass().add("waka-settings-header");

        Region themeCard = buildThemeCard(themeService);
        Region accentCard = buildAccentCard(accentValue);
        Region railSideCard = buildRailSideCard(railSideProperty);
        Region micaCard = buildMicaCard(micaEnabledProperty);

        int initialBottomHeight = clampHeight((int) Math.round(bottomPanelHeightProperty.get()));
        bottomPanelHeightSpinner = new Spinner<>(
                new SpinnerValueFactory.IntegerSpinnerValueFactory(
                        MIN_BOTTOM_PANEL_HEIGHT,
                        MAX_BOTTOM_PANEL_HEIGHT,
                        initialBottomHeight,
                        BOTTOM_PANEL_STEP));
        bottomPanelHeightSpinner.setEditable(false);
        bottomPanelHeightSpinner.getStyleClass().add("waka-settings-spinner");
        bottomPanelHeightSpinner.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (!syncingFromModel && newVal != null) {
                bottomPanelHeightProperty.set(newVal.doubleValue());
            }
        });
        bottomPanelHeightProperty.addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                syncingFromModel = true;
                try {
                    int clamped = clampHeight((int) Math.round(newVal.doubleValue()));
                    if (!Integer.valueOf(clamped).equals(bottomPanelHeightSpinner.getValue())) {
                        bottomPanelHeightSpinner.getValueFactory().setValue(clamped);
                    }
                } finally {
                    syncingFromModel = false;
                }
            }
        });
        Region bottomHeightCard = createSettingCard(
                "settings.bottomPanelHeight.title",
                "settings.bottomPanelHeight.description",
                bottomPanelHeightSpinner);

        configDirField.setText(configDir.toAbsolutePath().toString());
        configDirField.setEditable(false);
        configDirField.getStyleClass().addAll("waka-mono", "waka-settings-path");
        configDirField.setPrefWidth(320);
        Region configDirCard = createSettingCard(
                "settings.configDir.title",
                "settings.configDir.description",
                configDirField);
        Region wekaEnvCard = buildWekaEnvironmentCard();
        setPackageEnvironment(null);
        Region updatesCard = buildCheckForUpdatesCard();
        Region aboutCard = buildAboutCard();

        page.getStyleClass().add("waka-settings-page");
        page.getChildren().setAll(
                headerBlock,
                themeCard,
                accentCard,
                railSideCard,
                micaCard,
                bottomHeightCard,
                configDirCard,
                wekaEnvCard,
                updatesCard,
                aboutCard);

        scrollPane.getStyleClass().add("waka-settings-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setContent(page);

        hostedPanel = new HostedPanel("settings", Strings.get("settings.title"), scrollPane);
    }

    /** The {@link HostedPanel} descriptor registered with {@link waka.app.shell.HostedPanelHost}. */
    public HostedPanel hostedPanel() {
        return hostedPanel;
    }

    /** The root scrollable region of the settings view. */
    public Region region() {
        return scrollPane;
    }

    /** Returns the segmented toggle button for the given {@link ThemeService.Mode}. */
    public ToggleButton themeButton(ThemeService.Mode mode) {
        return themeButtons.get(mode);
    }

    /** Returns the segmented toggle button for the given {@link RailSide}. */
    public ToggleButton railSideButton(RailSide side) {
        return railSideButtons.get(side);
    }

    /** Returns the toggle button controlling Mica backdrop. */
    public ToggleButton micaToggle() {
        return micaToggle;
    }

    /** Returns the toggle button controlling startup release update checks. */
    public ToggleButton checkForUpdatesToggle() {
        return checkForUpdatesToggle;
    }

    /** Binds {@link #checkForUpdatesToggle()} bidirectionally to {@code checkForUpdatesProperty}. */
    public void bindCheckForUpdates(BooleanProperty checkForUpdatesProperty) {
        Objects.requireNonNull(checkForUpdatesProperty, "checkForUpdatesProperty");
        if (boundCheckForUpdates != null && checkForUpdatesListener != null) {
            boundCheckForUpdates.removeListener(checkForUpdatesListener);
        }
        boundCheckForUpdates = checkForUpdatesProperty;
        syncCheckForUpdatesToggle(checkForUpdatesProperty.get());
        checkForUpdatesListener = (obs, wasEnabled, isEnabled) -> syncCheckForUpdatesToggle(isEnabled);
        checkForUpdatesProperty.addListener(checkForUpdatesListener);
    }

    /** Returns the spinner controlling bottom panel expanded height. */
    public Spinner<Integer> bottomPanelHeightSpinner() {
        return bottomPanelHeightSpinner;
    }

    /** Returns the read-only field showing the active configuration directory. */
    public TextField configDirField() {
        return configDirField;
    }

    /** Returns the label showing the configured accent hex value. */
    public Label accentValueLabel() {
        return accentValueLabel;
    }

    /** Updates the Weka package home path, directory summary, offline mode, and effective props. */
    public void setPackageEnvironment(PackageEnvironmentInfo env) {
        wekaPropsBox.getChildren().clear();
        if (env == null) {
            wekaHomeField.setText("");
            packagesDirValueLabel.setText("");
            offlineModeValueLabel.setText(Strings.get("settings.wekaHome.offlineDisabled"));
            Label emptyProps = new Label(Strings.get("settings.wekaHome.propsEmpty"));
            emptyProps.getStyleClass().addAll("waka-caption", "waka-settings-row-desc");
            wekaPropsBox.getChildren().add(emptyProps);
            return;
        }

        wekaHomeField.setText(env.wekaHome().toAbsolutePath().normalize().toString());
        packagesDirValueLabel.setText(env.packagesDir().toAbsolutePath().normalize().toString());
        offlineModeValueLabel.setText(env.offlineMode()
                ? Strings.get("settings.wekaHome.offlineEnabled")
                : Strings.get("settings.wekaHome.offlineDisabled"));

        if (env.effectiveProps().isEmpty()) {
            Label emptyProps = new Label(Strings.get("settings.wekaHome.propsEmpty"));
            emptyProps.getStyleClass().addAll("waka-caption", "waka-settings-row-desc");
            wekaPropsBox.getChildren().add(emptyProps);
        } else {
            for (Map.Entry<String, String> entry : env.effectiveProps().entrySet()) {
                Label propLabel = new Label(entry.getKey() + " = " + entry.getValue());
                propLabel.getStyleClass().addAll("waka-mono", "waka-caption", "waka-settings-prop-line");
                propLabel.setWrapText(true);
                wekaPropsBox.getChildren().add(propLabel);
            }
        }
    }

    /** Read-only monospace field displaying the effective {@code WEKA_HOME} path. */
    public TextField wekaHomeField() {
        return wekaHomeField;
    }

    /** Read-only region listing effective Weka package manager properties. */
    public Region wekaPropsRegion() {
        return wekaPropsBox;
    }

    /** Button opening the non-modal About screen. */
    public Button aboutButton() {
        return aboutButton;
    }

    /** Registers the action invoked when the user clicks {@link #aboutButton()}. */
    public void setOnOpenAbout(Runnable action) {
        this.onOpenAbout = action;
    }

    private Region buildThemeCard(ThemeService themeService) {
        ToggleGroup group = new ToggleGroup();
        HBox segmented = new HBox();
        segmented.getStyleClass().add("waka-settings-segmented");

        addModeButton(group, segmented, ThemeService.Mode.AUTO, Strings.get("settings.theme.auto"));
        addModeButton(group, segmented, ThemeService.Mode.LIGHT, Strings.get("settings.theme.light"));
        addModeButton(group, segmented, ThemeService.Mode.DARK, Strings.get("settings.theme.dark"));

        selectThemeButton(themeService.getMode());

        group.selectedToggleProperty().addListener((obs, oldToggle, newToggle) -> {
            if (newToggle == null) {
                if (oldToggle != null) {
                    oldToggle.setSelected(true);
                }
                return;
            }
            if (!syncingFromModel && newToggle.getUserData() instanceof ThemeService.Mode mode) {
                themeService.setMode(mode);
            }
        });

        themeService.modeProperty().addListener((obs, oldMode, newMode) -> {
            if (newMode != null) {
                syncingFromModel = true;
                try {
                    selectThemeButton(newMode);
                } finally {
                    syncingFromModel = false;
                }
            }
        });

        return createSettingCard(
                "settings.theme.title", "settings.theme.description", segmented);
    }

    private void addModeButton(
            ToggleGroup group, HBox container, ThemeService.Mode mode, String labelText) {
        ToggleButton button = new ToggleButton(labelText);
        button.getStyleClass().add("waka-settings-seg-btn");
        button.setToggleGroup(group);
        button.setUserData(mode);
        themeButtons.put(mode, button);
        container.getChildren().add(button);
    }

    private void selectThemeButton(ThemeService.Mode mode) {
        ToggleButton target = themeButtons.get(mode);
        if (target != null) {
            target.setSelected(true);
        }
    }

    private Region buildAccentCard(String accentValue) {
        Region swatch = new Region();
        swatch.getStyleClass().add("waka-settings-accent-swatch");
        swatch.setMinSize(ACCENT_SWATCH_SIZE, ACCENT_SWATCH_SIZE);
        swatch.setPrefSize(ACCENT_SWATCH_SIZE, ACCENT_SWATCH_SIZE);
        swatch.setMaxSize(ACCENT_SWATCH_SIZE, ACCENT_SWATCH_SIZE);

        // The accent differs per theme (CSS -waka-accent), so the label reads the colour the
        // swatch actually painted instead of the one stored value; it then can never disagree.
        accentValueLabel.setText(accentValue);
        swatch.backgroundProperty().addListener((property, oldFill, newFill) -> {
            if (newFill != null && !newFill.getFills().isEmpty()
                    && newFill.getFills().get(0).getFill() instanceof Color painted) {
                accentValueLabel.setText(toHex(painted));
            }
        });
        accentValueLabel.getStyleClass().addAll("waka-mono", "waka-settings-accent-value");

        HBox control = new HBox(Geometry.SPACING * 2, swatch, accentValueLabel);
        control.setAlignment(Pos.CENTER_RIGHT);

        return createSettingCard(
                "settings.accent.title", "settings.accent.description", control);
    }

    /** Formats a colour as {@code #RRGGBB}, the way the accent is written everywhere else. */
    static String toHex(Color color) {
        return String.format("#%02X%02X%02X",
                Math.round(color.getRed() * 255),
                Math.round(color.getGreen() * 255),
                Math.round(color.getBlue() * 255));
    }

    private Region buildRailSideCard(ObjectProperty<RailSide> railSideProperty) {
        ToggleGroup group = new ToggleGroup();
        HBox segmented = new HBox();
        segmented.getStyleClass().add("waka-settings-segmented");

        addRailButton(group, segmented, RailSide.LEFT, Strings.get("settings.railSide.left"));
        addRailButton(group, segmented, RailSide.RIGHT, Strings.get("settings.railSide.right"));

        selectRailButton(railSideProperty.get());

        group.selectedToggleProperty().addListener((obs, oldToggle, newToggle) -> {
            if (newToggle == null) {
                if (oldToggle != null) {
                    oldToggle.setSelected(true);
                }
                return;
            }
            if (!syncingFromModel && newToggle.getUserData() instanceof RailSide side) {
                railSideProperty.set(side);
            }
        });

        railSideProperty.addListener((obs, oldSide, newSide) -> {
            if (newSide != null) {
                syncingFromModel = true;
                try {
                    selectRailButton(newSide);
                } finally {
                    syncingFromModel = false;
                }
            }
        });

        return createSettingCard(
                "settings.railSide.title", "settings.railSide.description", segmented);
    }

    private void addRailButton(
            ToggleGroup group, HBox container, RailSide side, String labelText) {
        ToggleButton button = new ToggleButton(labelText);
        button.getStyleClass().add("waka-settings-seg-btn");
        button.setToggleGroup(group);
        button.setUserData(side);
        railSideButtons.put(side, button);
        container.getChildren().add(button);
    }

    private void selectRailButton(RailSide side) {
        ToggleButton target = railSideButtons.get(side);
        if (target != null) {
            target.setSelected(true);
        }
    }

    private Region buildMicaCard(BooleanProperty micaEnabledProperty) {
        micaToggle.getStyleClass().add("waka-settings-toggle");
        micaToggle.setSelected(micaEnabledProperty.get());
        updateMicaToggleLabel(micaEnabledProperty.get());

        micaToggle.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
            updateMicaToggleLabel(isSelected);
            if (!syncingFromModel) {
                micaEnabledProperty.set(isSelected);
            }
        });

        micaEnabledProperty.addListener((obs, wasEnabled, isEnabled) -> {
            syncingFromModel = true;
            try {
                micaToggle.setSelected(isEnabled);
                updateMicaToggleLabel(isEnabled);
            } finally {
                syncingFromModel = false;
            }
        });

        return createSettingCard(
                "settings.mica.title", "settings.mica.description", micaToggle);
    }

    private void updateMicaToggleLabel(boolean enabled) {
        micaToggle.setText(enabled ? Strings.get("settings.mica.on") : Strings.get("settings.mica.off"));
    }

    private Region buildCheckForUpdatesCard() {
        checkForUpdatesToggle.getStyleClass().add("waka-settings-toggle");
        checkForUpdatesToggle.setSelected(true);
        updateCheckForUpdatesToggleLabel(true);

        checkForUpdatesToggle.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
            updateCheckForUpdatesToggleLabel(isSelected);
            if (!syncingFromModel && boundCheckForUpdates != null) {
                boundCheckForUpdates.set(isSelected);
            }
        });

        return createSettingCard(
                "settings.updates.title", "settings.updates.description", checkForUpdatesToggle);
    }

    private void syncCheckForUpdatesToggle(boolean enabled) {
        syncingFromModel = true;
        try {
            checkForUpdatesToggle.setSelected(enabled);
            updateCheckForUpdatesToggleLabel(enabled);
        } finally {
            syncingFromModel = false;
        }
    }

    private void updateCheckForUpdatesToggleLabel(boolean enabled) {
        checkForUpdatesToggle.setText(enabled
                ? Strings.get("settings.updates.on")
                : Strings.get("settings.updates.off"));
    }

    private Region buildWekaEnvironmentCard() {
        Label title = new Label(Strings.get("settings.wekaHome.title"));
        title.getStyleClass().addAll("waka-body-small", "waka-settings-row-title");

        Label description = new Label(Strings.get("settings.wekaHome.description"));
        description.getStyleClass().addAll("waka-caption", "waka-settings-row-desc");
        description.setWrapText(true);

        VBox textColumn = new VBox(2, title, description);
        HBox.setHgrow(textColumn, Priority.ALWAYS);

        wekaHomeField.setEditable(false);
        wekaHomeField.getStyleClass().addAll("waka-mono", "waka-settings-path");
        wekaHomeField.setPrefWidth(320);

        HBox topRow = new HBox(Geometry.SPACING * 4, textColumn, wekaHomeField);
        topRow.setAlignment(Pos.CENTER_LEFT);

        GridPane detailsGrid = new GridPane();
        detailsGrid.setHgap(Geometry.SPACING * 3);
        detailsGrid.setVgap(Geometry.SPACING);
        ColumnConstraints keyCol = new ColumnConstraints();
        keyCol.setMinWidth(120);
        ColumnConstraints valCol = new ColumnConstraints();
        valCol.setHgrow(Priority.ALWAYS);
        detailsGrid.getColumnConstraints().setAll(keyCol, valCol);

        Label pkgDirKey = new Label(Strings.get("settings.wekaHome.packagesDir"));
        pkgDirKey.getStyleClass().addAll("waka-caption", "waka-stat-key");
        packagesDirValueLabel.getStyleClass().addAll("waka-mono", "waka-caption", "waka-stat-value");
        packagesDirValueLabel.setWrapText(true);
        detailsGrid.add(pkgDirKey, 0, 0);
        detailsGrid.add(packagesDirValueLabel, 1, 0);

        Label offlineKey = new Label(Strings.get("settings.wekaHome.offlineMode"));
        offlineKey.getStyleClass().addAll("waka-caption", "waka-stat-key");
        offlineModeValueLabel.getStyleClass().addAll("waka-body-small", "waka-stat-value");
        offlineModeValueLabel.setWrapText(true);
        detailsGrid.add(offlineKey, 0, 1);
        detailsGrid.add(offlineModeValueLabel, 1, 1);

        Label propsTitle = new Label(Strings.get("settings.wekaHome.propsTitle"));
        propsTitle.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        wekaPropsBox.getStyleClass().add("waka-settings-props-box");
        wekaPropsBox.setMaxWidth(Double.MAX_VALUE);

        VBox card = new VBox(Geometry.SPACING * 2, topRow, detailsGrid, propsTitle, wekaPropsBox);
        card.getStyleClass().add("waka-settings-card");
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private Region buildAboutCard() {
        aboutButton.getStyleClass().addAll("waka-toolbar-button", "waka-settings-about-btn");
        aboutButton.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        aboutButton.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        aboutButton.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        aboutButton.setOnAction(event -> {
            if (onOpenAbout != null) {
                onOpenAbout.run();
            }
        });
        return createSettingCard(
                "settings.about.title",
                "settings.about.description",
                aboutButton);
    }

    private static Region createSettingCard(
            String titleKey, String descriptionKey, javafx.scene.Node control) {
        Label title = new Label(Strings.get(titleKey));
        title.getStyleClass().addAll("waka-body-small", "waka-settings-row-title");

        Label description = new Label(Strings.get(descriptionKey));
        description.getStyleClass().addAll("waka-caption", "waka-settings-row-desc");
        description.setWrapText(true);

        VBox textColumn = new VBox(2, title, description);
        HBox.setHgrow(textColumn, Priority.ALWAYS);

        HBox card = new HBox(Geometry.SPACING * 4, textColumn, control);
        card.getStyleClass().add("waka-settings-card");
        card.setAlignment(Pos.CENTER_LEFT);
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private static int clampHeight(int height) {
        return Math.max(MIN_BOTTOM_PANEL_HEIGHT, Math.min(MAX_BOTTOM_PANEL_HEIGHT, height));
    }
}
