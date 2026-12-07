package waka.app.shell;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;

import waka.app.Geometry;
import waka.app.packages.PackageLogView;
import waka.app.terminal.TerminalView;
import waka.core.i18n.Strings;

/**
 * The collapsible 224px bottom panel inside the document area.
 *
 * <p>Houses a 34px tab strip for the four {@link BottomPanelProvider} tabs ({@code Weka Output},
 * {@code Terminal}, {@code Package Log}, {@code Problems}) and their content panes, including the
 * live {@link TerminalView} console.
 */
public final class BottomPanel {

    private static final double COLLAPSE_BUTTON_SIZE = 24;
    private static final double DIVIDER_THICKNESS = 1;

    private final VBox node = new VBox();
    private final HBox tabStrip = new HBox();
    private final Button collapseButton = new Button();
    private final StackPane bodyContainer = new StackPane();

    private final Map<BottomPanelProvider, VBox> tabs = new EnumMap<>(BottomPanelProvider.class);
    private final Map<BottomPanelProvider, Region> tabAccents =
            new EnumMap<>(BottomPanelProvider.class);
    private final Map<BottomPanelProvider, Region> providerViews =
            new EnumMap<>(BottomPanelProvider.class);

    private final VBox runBlocksBox = new VBox();
    private final Region wekaOutputEmptyState;
    private final List<RunBlockView> runBlocks = new ArrayList<>();
    private final TerminalView terminalView = new TerminalView();
    private final PackageLogView packageLogView = new PackageLogView();

    private final BooleanProperty open = new SimpleBooleanProperty(this, "open", true);
    private final DoubleProperty panelHeight =
            new SimpleDoubleProperty(this, "panelHeight", Geometry.BOTTOM_PANEL_HEIGHT);
    private final ObjectProperty<BottomPanelProvider> activeProvider =
            new SimpleObjectProperty<>(this, "activeProvider", BottomPanelProvider.WEKA_OUTPUT);

    public BottomPanel() {
        node.getStyleClass().add("waka-bottom-panel");
        node.setAccessibleText(Strings.get("shell.bottomPanel"));
        node.setMaxWidth(Double.MAX_VALUE);

        buildTabStrip();

        Region tabStripDivider = new Region();
        tabStripDivider.getStyleClass().add("waka-divider");
        tabStripDivider.setMinHeight(DIVIDER_THICKNESS);
        tabStripDivider.setPrefHeight(DIVIDER_THICKNESS);
        tabStripDivider.setMaxHeight(DIVIDER_THICKNESS);
        tabStripDivider.setMaxWidth(Double.MAX_VALUE);

        runBlocksBox.getStyleClass().add("waka-bottom-output-list");
        runBlocksBox.setMaxWidth(Double.MAX_VALUE);

        wekaOutputEmptyState = createEmptyState(
                Feather.FILE_TEXT,
                "bottomPanel.wekaOutput.emptyTitle",
                "bottomPanel.wekaOutput.emptyBody");
        StackPane wekaOutputContent = new StackPane(wekaOutputEmptyState, runBlocksBox);

        ScrollPane wekaOutputScroll = new ScrollPane(wekaOutputContent);
        wekaOutputScroll.getStyleClass().add("waka-bottom-scroll");
        wekaOutputScroll.setFitToWidth(true);
        wekaOutputScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        wekaOutputScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);

        providerViews.put(BottomPanelProvider.WEKA_OUTPUT, wekaOutputScroll);
        providerViews.put(BottomPanelProvider.TERMINAL, terminalView.region());
        providerViews.put(BottomPanelProvider.PACKAGE_LOG, packageLogView.region());
        providerViews.put(BottomPanelProvider.PROBLEMS, createEmptyState(
                Feather.ALERT_CIRCLE,
                "bottomPanel.problems.emptyTitle",
                "bottomPanel.problems.emptyBody"));

        bodyContainer.getStyleClass().add("waka-bottom-body");
        bodyContainer.getChildren().setAll(
                providerViews.get(BottomPanelProvider.WEKA_OUTPUT),
                providerViews.get(BottomPanelProvider.TERMINAL),
                providerViews.get(BottomPanelProvider.PACKAGE_LOG),
                providerViews.get(BottomPanelProvider.PROBLEMS));
        VBox.setVgrow(bodyContainer, Priority.ALWAYS);

        node.getChildren().setAll(tabStrip, tabStripDivider, bodyContainer);

        open.addListener((property, wasOpen, isNowOpen) -> refreshDimensionsAndVisibility());
        panelHeight.addListener((property, oldHeight, newHeight) -> refreshDimensionsAndVisibility());
        activeProvider.addListener((property, oldProvider, newProvider) -> refreshActiveProvider());

        refreshDimensionsAndVisibility();
        refreshActiveProvider();
    }

    /** The node placed in {@link ShellFrame} inside the document area. */
    public Region region() {
        return node;
    }

    /** Whether the bottom panel is currently expanded. */
    public BooleanProperty openProperty() {
        return open;
    }

    public boolean isOpen() {
        return open.get();
    }

    /** Collapse when open, expand when closed. */
    public void toggle() {
        open.set(!open.get());
    }

    /** Expanded height of the panel in logical pixels, including its 34px tab strip. */
    public DoubleProperty panelHeightProperty() {
        return panelHeight;
    }

    /** Which of the four bottom panel providers is currently shown. */
    public ObjectProperty<BottomPanelProvider> activeProviderProperty() {
        return activeProvider;
    }

    public BottomPanelProvider activeProvider() {
        return activeProvider.get();
    }

    /** Immutable snapshot of the run blocks currently shown in {@code Weka Output}. */
    public List<RunBlockView> runBlocks() {
        return List.copyOf(runBlocks);
    }

    /** Appends a run-output block to the {@code Weka Output} pane. */
    public void addRunBlock(RunBlockView block) {
        Objects.requireNonNull(block, "block");
        runBlocks.add(block);
        runBlocksBox.getChildren().add(block.region());
        refreshOutputEmptyState();
    }

    /** Removes all run-output blocks from the {@code Weka Output} pane. */
    public void clearRunBlocks() {
        runBlocks.clear();
        runBlocksBox.getChildren().clear();
        refreshOutputEmptyState();
    }

    /** The 34px tab strip along the top of the bottom panel. */
    public Region tabStrip() {
        return tabStrip;
    }

    /** The clickable tab node for a given provider. */
    public Region tab(BottomPanelProvider provider) {
        return tabs.get(provider);
    }

    /** The collapse button on the right of the tab strip. */
    public Button collapseButton() {
        return collapseButton;
    }

    /** The container holding the active provider's view. */
    public Region bodyContainer() {
        return bodyContainer;
    }

    /** The view region for a given provider, exposed for state inspection in tests. */
    public Region providerView(BottomPanelProvider provider) {
        return providerViews.get(provider);
    }

    /** The interactive terminal console hosted inside the {@code Terminal} tab. */
    public TerminalView terminalView() {
        return terminalView;
    }

    /** The live package manager log view hosted inside the {@code Package Log} tab. */
    public PackageLogView packageLogView() {
        return packageLogView;
    }

    private void buildTabStrip() {
        tabStrip.getStyleClass().add("waka-bottom-tabs");
        tabStrip.setAlignment(Pos.CENTER_LEFT);
        tabStrip.setMinHeight(Geometry.BOTTOM_PANEL_TAB_STRIP_HEIGHT);
        tabStrip.setPrefHeight(Geometry.BOTTOM_PANEL_TAB_STRIP_HEIGHT);
        tabStrip.setMaxHeight(Geometry.BOTTOM_PANEL_TAB_STRIP_HEIGHT);

        for (BottomPanelProvider provider : BottomPanelProvider.values()) {
            VBox tab = createTab(provider);
            tabs.put(provider, tab);
            tabStrip.getChildren().add(tab);
        }

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        FontIcon collapseIcon = new FontIcon(Feather.X);
        collapseButton.setGraphic(collapseIcon);
        collapseButton.getStyleClass().add("waka-icon-btn");
        collapseButton.setMinSize(COLLAPSE_BUTTON_SIZE, COLLAPSE_BUTTON_SIZE);
        collapseButton.setPrefSize(COLLAPSE_BUTTON_SIZE, COLLAPSE_BUTTON_SIZE);
        collapseButton.setMaxSize(COLLAPSE_BUTTON_SIZE, COLLAPSE_BUTTON_SIZE);
        collapseButton.setAccessibleText(Strings.get("bottomPanel.collapse"));
        collapseButton.setTooltip(new Tooltip(Strings.get("bottomPanel.collapse")));
        collapseButton.setOnAction(event -> open.set(false));

        tabStrip.getChildren().addAll(spacer, collapseButton);
    }

    private VBox createTab(BottomPanelProvider provider) {
        Label label = new Label(provider.title());
        label.getStyleClass().addAll("waka-body-small", "waka-bottom-tab-label");

        HBox content = new HBox(label);
        content.setAlignment(Pos.CENTER);
        VBox.setVgrow(content, Priority.ALWAYS);

        // Keeps its 2px row when hidden so switching tabs never shifts the label vertically.
        Region accentBar = new Region();
        accentBar.getStyleClass().add("waka-bottom-tab-accent");
        accentBar.setMinHeight(Geometry.ACCENT_BAR_THICKNESS);
        accentBar.setPrefHeight(Geometry.ACCENT_BAR_THICKNESS);
        accentBar.setMaxHeight(Geometry.ACCENT_BAR_THICKNESS);
        accentBar.setMaxWidth(Double.MAX_VALUE);

        VBox tab = new VBox(content, accentBar);
        tab.getStyleClass().add("waka-bottom-tab");
        tab.setMinHeight(Geometry.BOTTOM_PANEL_TAB_STRIP_HEIGHT);
        tab.setPrefHeight(Geometry.BOTTOM_PANEL_TAB_STRIP_HEIGHT);
        tab.setMaxHeight(Geometry.BOTTOM_PANEL_TAB_STRIP_HEIGHT);
        tab.setOnMouseClicked(event -> activeProvider.set(provider));

        tabAccents.put(provider, accentBar);
        return tab;
    }

    private void refreshDimensionsAndVisibility() {
        boolean isNowOpen = open.get();
        double targetHeight = isNowOpen ? Math.max(0, panelHeight.get()) : 0;

        node.setMinHeight(targetHeight);
        node.setPrefHeight(targetHeight);
        node.setMaxHeight(targetHeight);
        node.setVisible(isNowOpen);
        node.setManaged(isNowOpen);
        if (!isNowOpen) {
            node.resize(node.getWidth(), 0);
        }
    }

    private void refreshActiveProvider() {
        BottomPanelProvider current = activeProvider.get() != null
                ? activeProvider.get()
                : BottomPanelProvider.WEKA_OUTPUT;

        for (BottomPanelProvider provider : BottomPanelProvider.values()) {
            boolean active = provider == current;
            VBox tab = tabs.get(provider);
            tab.getStyleClass().remove("waka-bottom-tab-active");
            if (active) {
                tab.getStyleClass().add("waka-bottom-tab-active");
            }
            tabAccents.get(provider).setVisible(active);

            Region view = providerViews.get(provider);
            view.setVisible(active);
            view.setManaged(active);
        }
        refreshOutputEmptyState();
    }

    private void refreshOutputEmptyState() {
        boolean empty = runBlocks.isEmpty();
        wekaOutputEmptyState.setVisible(empty);
        wekaOutputEmptyState.setManaged(empty);
        runBlocksBox.setVisible(!empty);
        runBlocksBox.setManaged(!empty);
    }

    private static VBox createEmptyState(Ikon iconCode, String titleKey, String bodyKey) {
        FontIcon icon = new FontIcon(iconCode);
        icon.getStyleClass().add("waka-bottom-empty-icon");

        Label title = new Label(Strings.get(titleKey));
        title.getStyleClass().addAll("waka-body-small", "waka-bottom-empty-title");
        title.setTextAlignment(TextAlignment.CENTER);

        Label body = new Label(Strings.get(bodyKey));
        body.getStyleClass().addAll("waka-caption", "waka-bottom-empty-body");
        body.setWrapText(true);
        body.setTextAlignment(TextAlignment.CENTER);

        VBox emptyState = new VBox(Geometry.SPACING * 2, icon, title, body);
        emptyState.getStyleClass().add("waka-bottom-empty");
        emptyState.setAlignment(Pos.CENTER);
        return emptyState;
    }
}
