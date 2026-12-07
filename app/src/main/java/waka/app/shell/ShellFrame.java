package waka.app.shell;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.stage.Stage;

import waka.app.Geometry;
import waka.app.options.OptionsEditor;
import waka.app.workspace.DatasetSession;
import waka.core.data.DatasetSummary;
import waka.core.i18n.Strings;

/**
 * The shape of the window, and nothing else.
 *
 * <p>Five regions, in the arrangement specified in {@code memory/SPEC.md}:
 *
 * <pre>
 *   +--------------------------------------------------+  &lt;- native Win11 caption, 32px, NOT ours
 *   |                                    |          |##|
 *   |          document area             |   side   |##|  ## rail, 48px
 *   |            (centre)                |   panel  |##|
 *   |                                    |   260px  |##|
 *   +--------------------------------------------------+
 *   |                  status bar, 22px                |
 *   +--------------------------------------------------+
 * </pre>
 *
 * <p>The caption is drawn by Windows, not by this class. The native title bar stays because
 * Mica and a custom-drawn header are mutually exclusive until JavaFX 28, so there is no 32px
 * region below for it: {@link Geometry#CAPTION_HEIGHT} exists to be subtracted when something has
 * to reason about the whole window, never to be set on a node here. A caption region in this class
 * would be a second title bar under the real one.
 *
 * <p>This class builds every region as an empty {@link Region} carrying its style class, and hands
 * them out through the accessors below. The arrangement, the widths
 * and the heights are settled here once so that each region does not re-decide them. Nothing
 * here paints a surface except the hairlines between regions, because every other fill belongs to
 * the region that owns it.
 *
 * <p>No text, by design: every visible string must come from the language pack.
 */
public final class ShellFrame {

    /**
     * The hairline between two regions: 1px is the thinnest line that renders, painted in
     * {@code --divider}.
     */
    private static final double DIVIDER_THICKNESS = 1;
    private static final double TOAST_EDGE_MARGIN = 12;

    private final ObjectProperty<RailSide> railSide =
            new SimpleObjectProperty<>(this, "railSide", RailSide.DEFAULT);

    private final Rail rail = new Rail(railSide);
    private final SidePanel sidePanel = new SidePanel();
    private final StatusBar statusBar = new StatusBar();
    private final UndoToast undoToast = new UndoToast();
    private final CommandPalette commandPalette = new CommandPalette();

    private final Region railDivider = verticalRegion("waka-divider", DIVIDER_THICKNESS);
    private final Region sidePanelDivider = verticalRegion("waka-divider", DIVIDER_THICKNESS);
    private final Region statusBarDivider = horizontalRegion("waka-divider", DIVIDER_THICKNESS);
    private final Region documentTabsDivider = horizontalRegion("waka-divider", DIVIDER_THICKNESS);
    private final Region toolbarDivider = horizontalRegion("waka-divider", DIVIDER_THICKNESS);
    private final Region bottomPanelDivider = horizontalRegion("waka-divider", DIVIDER_THICKNESS);

    private final DocumentTabs documentTabs = new DocumentTabs();
    private final SegmentedBar segmentedBar = new SegmentedBar();
    private final Toolbar toolbar = new Toolbar();
    private final javafx.scene.layout.VBox toolbarBlock = new javafx.scene.layout.VBox();
    private final Button welcomeOpenButton = new Button(Strings.get("welcome.openDataset"));
    private final StackPane welcomeCard = createWelcomeCard(welcomeOpenButton);
    private final StackPane taskViewSlot = createTaskViewSlot();
    private final StackPane hostedTabSlot = createHostedTabSlot();
    private final HostedPanelHost hostedPanels =
            new HostedPanelHost(documentTabs, this::refreshDocumentContent);
    private final OptionsEditor optionsEditor = new OptionsEditor(toolbar.scheme());
    private final StackPane documentContent =
            createDocumentContent(welcomeCard, taskViewSlot, hostedTabSlot, hostedPanels.dockedRegion());
    private final BottomPanel bottomPanel = new BottomPanel();
    private final VBox documentArea = new VBox();

    private final HBox contentRow = new HBox();
    private final VBox shellLayout = new VBox();
    private final StackPane overlayRoot = new StackPane();

    private HostedPanel settingsPanel;
    private HostedPanel aboutPanel;
    private Region currentTaskView;
    private boolean syncingOptions;

    public ShellFrame() {
        documentArea.getStyleClass().add("waka-document-area");
        documentArea.setAccessibleText(Strings.get("shell.documentArea"));
        VBox.setVgrow(documentContent, Priority.ALWAYS);
        // The hairline under the strip keeps the tab row and the content below it from running
        // together, because an inactive tab paints nothing at all.
        // The toolbar's own hairline uses the same 1px --divider to separate the action row from
        // the task body below it.
        // The toolbar and its error/warning bars sit in one block so a task without schemes
        // (Visualize) can hide them together without touching their own visibility rules.
        toolbarBlock.getChildren().setAll(
                toolbar.region(), toolbar.errorRegion(), toolbar.warningRegion());
        documentArea.getChildren().setAll(
                documentTabs.region(), documentTabsDivider, segmentedBar.region(),
                toolbarBlock, toolbarDivider,
                documentContent, bottomPanelDivider, bottomPanel.region());

        // Focus parks in the document area, NOT in the toolbar's option string: the field is the
        // scene's first focusable node, so without this it took focus at startup and selected its
        // own text, and nobody opens this app meaning to edit an option string first.
        documentContent.setFocusTraversable(true);
        documentContent.sceneProperty().addListener((property, hadNoScene, scene) -> {
            if (scene != null) {
                Platform.runLater(documentContent::requestFocus);
            }
        });

        contentRow.getStyleClass().add("waka-content-row");
        VBox.setVgrow(contentRow, Priority.ALWAYS);
        contentRow.setMaxHeight(Double.MAX_VALUE);

        shellLayout.getStyleClass().add("waka-shell");
        shellLayout.getChildren().setAll(contentRow, statusBarDivider, statusBar.region());

        StackPane.setAlignment(undoToast.region(), Pos.BOTTOM_RIGHT);
        StackPane.setMargin(undoToast.region(), new Insets(
                0,
                TOAST_EDGE_MARGIN,
                Geometry.STATUS_BAR_HEIGHT + DIVIDER_THICKNESS + TOAST_EDGE_MARGIN,
                0));

        overlayRoot.getStyleClass().add("waka-overlay-root");
        overlayRoot.setPickOnBounds(false);
        overlayRoot.getChildren().setAll(
                shellLayout, undoToast.region(), toolbar.schemePicker().region(),
                commandPalette.region());

        arrangeContentRow();
        railSide.addListener((property, wasOn, isOn) -> arrangeContentRow());

        sidePanel.modeProperty().set(rail.activeMode());
        rail.activeModeProperty().addListener((property, wasActive, isActive) -> {
            if (isActive != null) {
                sidePanel.modeProperty().set(isActive);
                sidePanel.openProperty().set(true);
                if (isActive == RailMode.SETTINGS) {
                    openSettings();
                }
            }
        });
        for (RailMode mode : RailMode.values()) {
            rail.item(mode).addEventFilter(MouseEvent.MOUSE_CLICKED, click -> {
                if (mode == rail.activeMode()) {
                    sidePanel.toggle();
                    if (mode == RailMode.SETTINGS && settingsPanel != null
                            && hostedPanels.modeOf(settingsPanel) == HostedPanelHost.Mode.CLOSED) {
                        openSettings();
                    }
                }
            });
        }
        sidePanel.openProperty().addListener((property, wasOpen, isOpen) -> updateSidePanelDivider(isOpen));
        updateSidePanelDivider(sidePanel.isOpen());

        bottomPanel.openProperty().addListener((property, wasOpen, isOpen) -> updateBottomPanelDivider(isOpen));
        updateBottomPanelDivider(bottomPanel.isOpen());

        documentTabs.activeTabProperty().addListener((property, oldTab, newTab) -> {
            updateStatusBarDataset(newTab);
            refreshDocumentContent();
        });
        documentTabs.setOnTabClosed(closed -> undoToast.show(
                Strings.format("toast.tabClosed", closed.title()),
                () -> documentTabs.restore(closed)));
        updateStatusBarDataset(documentTabs.activeTab());
        refreshDocumentContent();
        wireOptionsEditorSync();
    }

    /** The node to hand to a {@code Scene}. */
    public Region region() {
        return overlayRoot;
    }

    /**
     * Which edge the rail and the side panel are on. Bindable rather than a setter, because
     * the settings store and the Settings screen both drive it and a listener here is
     * what re-lays the row out.
     */
    public ObjectProperty<RailSide> railSideProperty() {
        return railSide;
    }

    public RailSide railSide() {
        return railSide.get();
    }

    /** The 48px strip of app modes. */
    public Rail rail() {
        return rail;
    }

    /** The 260px panel beside the rail. */
    public SidePanel sidePanel() {
        return sidePanel;
    }

    /** The centre: the tab strip and whatever the active tab is showing. */
    public Region documentArea() {
        return documentArea;
    }

    /** The open datasets. */
    public DocumentTabs documentTabs() {
        return documentTabs;
    }

    /** The six Explorer tasks segmented bar. */
    public SegmentedBar segmentedBar() {
        return segmentedBar;
    }

    /** The 40px per-task action row: Apply/Stop and the option string. */
    public Toolbar toolbar() {
        return toolbar;
    }

    /** What sits below the tab strip, hosting task views, welcome card, and docked panels. */
    public StackPane documentContent() {
        return documentContent;
    }

    /** Primary button on the empty-state welcome card for opening a dataset file. */
    public Button welcomeOpenButton() {
        return welcomeOpenButton;
    }

    /** Replaces the active Explorer task view displayed in the document area, or clears it when null. */
    /** Shows or hides the scheme toolbar row; hidden for tasks that run no scheme. */
    public void setToolbarShown(boolean shown) {
        toolbarBlock.setVisible(shown);
        toolbarBlock.setManaged(shown);
    }

    /** Whether the scheme toolbar row is currently shown. */
    public boolean isToolbarShown() {
        return toolbarBlock.isVisible();
    }

    public void setTaskView(Region view) {
        this.currentTaskView = view;
        if (view != null) {
            taskViewSlot.getChildren().setAll(view);
        } else {
            taskViewSlot.getChildren().clear();
        }
        refreshDocumentContent();
    }

    /** Refreshes the status bar dataset label from the active tab or session summary. */
    public void refreshStatusBarDataset() {
        updateStatusBarDataset(documentTabs.activeTab());
    }

    /** The 224px bottom panel inside the document area, below {@link #documentContent()}. */
    public BottomPanel bottomPanel() {
        return bottomPanel;
    }

    /** The 22px strip along the bottom. */
    public StatusBar statusBar() {
        return statusBar;
    }

    /** The non-modal bottom-right undo toast overlay. */
    public UndoToast undoToast() {
        return undoToast;
    }

    /** The floating command palette overlay. */
    public CommandPalette commandPalette() {
        return commandPalette;
    }

    /** Host managing docked, pop-out, and tabbed workspace panels. */
    public HostedPanelHost hostedPanels() {
        return hostedPanels;
    }

    /** Non-modal scheme options editor synchronized with {@link #toolbar()}. */
    public OptionsEditor optionsEditor() {
        return optionsEditor;
    }

    /** Opens the {@link OptionsEditor} in the docked workspace host. */
    public void openOptionsEditor() {
        HostedPanel panel = optionsEditor.hostedPanel();
        if (hostedPanels.modeOf(panel) != HostedPanelHost.Mode.DOCKED) {
            hostedPanels.openDocked(panel);
        }
    }

    /** Registers the Settings hosted panel opened from the rail button and {@code app.settings}. */
    public void registerSettingsPanel(HostedPanel panel) {
        this.settingsPanel = panel;
    }

    /** Opens or focuses the Settings hosted panel in its current or default docked host. */
    public void openSettings() {
        openHostedPanel(settingsPanel);
    }

    /** Registers the About hosted panel opened from Command Palette, Settings, and StatusBar. */
    public void registerAboutPanel(HostedPanel panel) {
        this.aboutPanel = panel;
    }

    /** Opens or focuses the About hosted panel in its current or default docked host. */
    public void openAbout() {
        openHostedPanel(aboutPanel);
    }

    /** Opens or focuses {@code panel} in its current host, or docked in the workspace if closed. */
    public void openHostedPanel(HostedPanel panel) {
        if (panel == null) {
            return;
        }
        switch (hostedPanels.modeOf(panel)) {
            case CLOSED -> hostedPanels.openDocked(panel);
            case DOCKED -> {
                // Already visible in the docked workspace host.
            }
            case TAB -> {
                DocumentTab tab = hostedPanels.tabOf(panel);
                if (tab != null) {
                    documentTabs.activeTabProperty().set(tab);
                }
            }
            case POPOUT -> {
                Stage popout = hostedPanels.popoutStage(panel);
                if (popout != null) {
                    popout.toFront();
                }
            }
        }
    }

    /**
     * Put the content row's children in the order {@link #railSide} asks for.
     *
     * <p>Rebuilding the list rather than nudging margins: the rail is at one end or the other, the
     * side panel is always between the rail and the document area, and a divider sits on each
     * boundary. Expressing that as an order is what makes the swap a two-line change instead of
     * four coordinates to keep in step.
     */
    private void arrangeContentRow() {
        HBox.setHgrow(documentArea, Priority.ALWAYS);
        documentArea.setMaxWidth(Double.MAX_VALUE);

        if (railSide.get() == RailSide.LEFT) {
            contentRow.getChildren().setAll(
                    rail.region(), railDivider, sidePanel.region(), sidePanelDivider, documentArea);
        } else {
            contentRow.getChildren().setAll(
                    documentArea, sidePanelDivider, sidePanel.region(), railDivider, rail.region());
        }
    }

    private void wireOptionsEditorSync() {
        toolbar.schemePicker().setOnSchemeSelected(chosen -> {
            toolbar.schemeProperty().set(chosen);
            openOptionsEditor();
        });

        toolbar.schemeProperty().addListener((obs, oldScheme, newScheme) -> {
            if (newScheme != null) {
                optionsEditor.setScheme(newScheme);
            }
        });

        optionsEditor.optionStringProperty().addListener((obs, oldCli, newCli) -> {
            if (syncingOptions) {
                return;
            }
            syncingOptions = true;
            try {
                String next = newCli == null ? "" : newCli;
                if (!next.equals(toolbar.optionField().getText())) {
                    toolbar.optionField().setText(next);
                }
            } finally {
                syncingOptions = false;
            }
        });

        optionsEditor.cliErrorProperty().addListener((obs, oldErr, newErr) ->
                toolbar.setCliError(newErr));
        optionsEditor.cliWarningProperty().addListener((obs, oldWarn, newWarn) ->
                toolbar.setCliWarning(newWarn));

        Runnable commitOptionField = () -> {
            if (syncingOptions) {
                return;
            }
            syncingOptions = true;
            try {
                optionsEditor.applyOptionString(toolbar.optionField().getText());
                if (optionsEditor.cliErrorProperty().get().isEmpty()) {
                    String canonical = optionsEditor.optionStringProperty().get();
                    if (!canonical.equals(toolbar.optionField().getText())) {
                        toolbar.optionField().setText(canonical);
                    }
                }
            } finally {
                syncingOptions = false;
            }
        };

        toolbar.optionField().setOnAction(event -> commitOptionField.run());
        toolbar.optionField().focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (!isFocused) {
                commitOptionField.run();
            }
        });
    }

    private void updateSidePanelDivider(boolean isOpen) {
        sidePanelDivider.setVisible(isOpen);
        sidePanelDivider.setManaged(isOpen);
    }

    private void updateBottomPanelDivider(boolean isOpen) {
        bottomPanelDivider.setVisible(isOpen);
        bottomPanelDivider.setManaged(isOpen);
    }

    private void updateStatusBarDataset(DocumentTab activeTab) {
        if (activeTab == null) {
            statusBar.datasetTextProperty().set(Strings.get("statusBar.noDataset"));
            return;
        }
        if (activeTab.userData() instanceof DatasetSession session) {
            DatasetSummary summary = session.summary();
            statusBar.datasetTextProperty().set(Strings.format(
                    "statusBar.datasetSummary",
                    summary.displayName(),
                    Integer.toString(summary.numInstances()),
                    Integer.toString(summary.numAttributes())));
            return;
        }
        statusBar.datasetTextProperty().set(activeTab.title());
    }

    private void refreshDocumentContent() {
        DocumentTab active = documentTabs.activeTab();
        Region tabContent = active != null ? active.content() : null;
        boolean hasHostedTab = tabContent != null;
        if (hasHostedTab) {
            hostedTabSlot.getChildren().setAll(tabContent);
        } else {
            hostedTabSlot.getChildren().clear();
        }
        hostedTabSlot.setVisible(hasHostedTab);
        hostedTabSlot.setManaged(hasHostedTab);

        boolean hasDockedPanel = hostedPanels.activeDockedPanel() != null;
        boolean showTaskView = !hasHostedTab && !hasDockedPanel && currentTaskView != null;
        taskViewSlot.setVisible(showTaskView);
        taskViewSlot.setManaged(showTaskView);

        boolean showWelcome = !hasHostedTab && !hasDockedPanel && currentTaskView == null;
        welcomeCard.setVisible(showWelcome);
        welcomeCard.setManaged(showWelcome);
    }

    private static StackPane createWelcomeCard(Button openButton) {
        Region accentBar = new Region();
        accentBar.getStyleClass().add("waka-document-placeholder-accent");
        accentBar.setMinHeight(Geometry.ACCENT_BAR_THICKNESS);
        accentBar.setMaxSize(Geometry.COMMAND_PALETTE_WIDTH, Geometry.ACCENT_BAR_THICKNESS);

        FontIcon icon = new FontIcon(Feather.DATABASE);
        icon.getStyleClass().add("waka-welcome-icon");

        Label title = new Label(Strings.get("welcome.title"));
        title.getStyleClass().addAll("waka-subtitle", "waka-welcome-title");
        title.setWrapText(true);
        title.setTextAlignment(TextAlignment.CENTER);

        Label subtitle = new Label(Strings.get("welcome.subtitle"));
        subtitle.getStyleClass().addAll("waka-body-small", "waka-welcome-subtitle");
        subtitle.setWrapText(true);
        subtitle.setTextAlignment(TextAlignment.CENTER);

        FontIcon btnIcon = new FontIcon(Feather.FOLDER_PLUS);
        openButton.setGraphic(btnIcon);
        openButton.setGraphicTextGap(8);
        openButton.getStyleClass().addAll(
                "waka-toolbar-button", "waka-toolbar-button-primary", "waka-welcome-open-btn");
        openButton.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        openButton.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        openButton.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);

        VBox body = new VBox(Geometry.SPACING * 3, icon, title, subtitle, openButton);
        body.getStyleClass().add("waka-welcome-body");
        body.setAlignment(Pos.CENTER);

        StackPane card = new StackPane(body, accentBar);
        card.getStyleClass().addAll("waka-document-placeholder", "waka-welcome-card");
        card.setMaxWidth(Geometry.COMMAND_PALETTE_WIDTH);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        StackPane.setAlignment(accentBar, Pos.TOP_CENTER);
        return card;
    }

    private static StackPane createTaskViewSlot() {
        StackPane slot = new StackPane();
        slot.getStyleClass().add("waka-task-view-slot");
        slot.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        slot.setVisible(false);
        slot.setManaged(false);
        return slot;
    }

    private static StackPane createHostedTabSlot() {
        StackPane slot = new StackPane();
        slot.getStyleClass().add("waka-hosted-tab-slot");
        slot.setVisible(false);
        slot.setManaged(false);
        return slot;
    }

    private static StackPane createDocumentContent(
            StackPane welcomeCard,
            StackPane taskViewSlot,
            StackPane hostedTabSlot,
            Region dockedHostRegion) {
        StackPane content = new StackPane(welcomeCard, taskViewSlot, hostedTabSlot, dockedHostRegion);
        content.getStyleClass().add("waka-document-content");
        return content;
    }

    /** A region of a fixed width that fills the height it is given. */
    private static Region verticalRegion(String styleClass, double width) {
        Region region = new Region();
        region.getStyleClass().add(styleClass);
        region.setMinWidth(width);
        region.setPrefWidth(width);
        region.setMaxWidth(width);
        region.setMaxHeight(Double.MAX_VALUE);
        return region;
    }

    /** A region of a fixed height that fills the width it is given. */
    private static Region horizontalRegion(String styleClass, double height) {
        Region region = new Region();
        region.getStyleClass().add(styleClass);
        region.setMinHeight(height);
        region.setPrefHeight(height);
        region.setMaxHeight(height);
        region.setMaxWidth(Double.MAX_VALUE);
        return region;
    }
}
