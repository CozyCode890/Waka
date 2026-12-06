package waka.app.shell;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import waka.app.WakaApplication;
import waka.core.i18n.Strings;

/**
 * Manages {@link HostedPanel} instances across three runtime hosts ({@link Mode#DOCKED},
 * {@link Mode#POPOUT}, and {@link Mode#TAB}) by reparenting the exact same {@link Region}
 * content node without recreating it.
 */
public final class HostedPanelHost {

    /** Active host state of a {@link HostedPanel}. */
    public enum Mode {
        CLOSED,
        DOCKED,
        POPOUT,
        TAB
    }

    private static final double HEADER_HEIGHT = 34;
    private static final double HEADER_BUTTON_SIZE = 24;
    private static final double DIVIDER_THICKNESS = 1;
    private static final double POPOUT_WIDTH = 560;
    private static final double POPOUT_HEIGHT = 580;

    private final DocumentTabs documentTabs;
    private final Runnable onStateChanged;
    private final StackPane dockedContainer = new StackPane();
    private final Map<String, PanelState> states = new LinkedHashMap<>();

    private final BooleanProperty darkTheme = new SimpleBooleanProperty(this, "darkTheme", false);
    private String stylesheetUrl;
    private Stage ownerStage;
    private HostedPanel activeDockedPanel;

    HostedPanelHost(DocumentTabs documentTabs, Runnable onStateChanged) {
        this.documentTabs = Objects.requireNonNull(documentTabs, "documentTabs");
        this.onStateChanged = Objects.requireNonNull(onStateChanged, "onStateChanged");

        dockedContainer.getStyleClass().add("waka-hosted-docked-wrap");
        dockedContainer.setVisible(false);
        dockedContainer.setManaged(false);

        documentTabs.setOnHostedTabClosed(this::handleTabClosedByUser);
    }

    /** Connects pop-out stages to the main application's stylesheet, theme, and owner stage. */
    public void bindAppearance(
            String stylesheetUrl, ObservableValue<Boolean> darkThemeSource, Stage ownerStage) {
        this.stylesheetUrl = stylesheetUrl;
        this.ownerStage = ownerStage;
        this.darkTheme.unbind();
        if (darkThemeSource != null) {
            this.darkTheme.bind(darkThemeSource);
        }
    }

    /** The container hosted inside {@link ShellFrame#documentContent()} when a panel is docked. */
    public Region dockedRegion() {
        return dockedContainer;
    }

    /** The currently docked panel, or {@code null} if none is docked. */
    public HostedPanel activeDockedPanel() {
        return activeDockedPanel;
    }

    /** Opens {@code panel} inside the workspace docked host, reparenting its content if needed. */
    public void openDocked(HostedPanel panel) {
        Objects.requireNonNull(panel, "panel");
        PanelState state = stateFor(panel);
        if (state.mode == Mode.DOCKED && activeDockedPanel == panel) {
            return;
        }
        if (activeDockedPanel != null && activeDockedPanel != panel) {
            close(activeDockedPanel);
        }
        detachFromCurrentHost(state);

        PanelFrame frame = new PanelFrame(panel, Mode.DOCKED);
        dockedContainer.getChildren().setAll(frame.region());
        dockedContainer.setVisible(true);
        dockedContainer.setManaged(true);

        activeDockedPanel = panel;
        state.mode = Mode.DOCKED;
        state.activeFrame = frame;
        onStateChanged.run();
    }

    /** Opens {@code panel} in its own {@link Stage}, parked off-screen during non-visible runs. */
    public void popOut(HostedPanel panel) {
        Objects.requireNonNull(panel, "panel");
        PanelState state = stateFor(panel);
        if (state.mode == Mode.POPOUT && state.popoutStage != null) {
            state.popoutStage.toFront();
            return;
        }
        detachFromCurrentHost(state);

        PanelFrame frame = new PanelFrame(panel, Mode.POPOUT);
        StackPane popoutRoot = new StackPane(frame.region());
        popoutRoot.getStyleClass().addAll("waka-root", "waka-popout-root", "mica-off");
        applyThemeClass(popoutRoot, darkTheme.get());

        ChangeListener<Boolean> themeListener =
                (obs, wasDark, isDark) -> applyThemeClass(popoutRoot, isDark);
        darkTheme.addListener(themeListener);

        Scene scene = new Scene(popoutRoot, POPOUT_WIDTH, POPOUT_HEIGHT);
        if (stylesheetUrl != null) {
            scene.getStylesheets().add(stylesheetUrl);
        }

        Stage popoutStage = new Stage();
        popoutStage.setTitle(panel.title());
        if (ownerStage != null) {
            popoutStage.initOwner(ownerStage);
        }
        placePopoutStage(popoutStage);
        popoutStage.setScene(scene);
        popoutStage.setOnCloseRequest(event -> close(panel));

        state.mode = Mode.POPOUT;
        state.activeFrame = frame;
        state.popoutStage = popoutStage;
        state.popoutThemeListener = themeListener;
        onStateChanged.run();

        popoutStage.show();
    }

    /** Opens {@code panel} as a document tab in {@link DocumentTabs}, reparenting its content. */
    public void openAsTab(HostedPanel panel) {
        Objects.requireNonNull(panel, "panel");
        PanelState state = stateFor(panel);
        if (state.mode == Mode.TAB && state.tab != null) {
            documentTabs.activeTabProperty().set(state.tab);
            return;
        }
        detachFromCurrentHost(state);

        PanelFrame frame = new PanelFrame(panel, Mode.TAB);
        DocumentTab tab = documentTabs.open(panel.title(), frame.region());

        state.mode = Mode.TAB;
        state.activeFrame = frame;
        state.tab = tab;
        onStateChanged.run();
    }

    /** Closes {@code panel} from whichever host currently displays it. */
    public void close(HostedPanel panel) {
        Objects.requireNonNull(panel, "panel");
        PanelState state = states.get(panel.id());
        if (state == null || state.mode == Mode.CLOSED) {
            return;
        }
        detachFromCurrentHost(state);
        state.mode = Mode.CLOSED;
        state.activeFrame = null;
        onStateChanged.run();
    }

    /** Returns the current host mode of {@code panel}. */
    public Mode modeOf(HostedPanel panel) {
        Objects.requireNonNull(panel, "panel");
        PanelState state = states.get(panel.id());
        return state == null ? Mode.CLOSED : state.mode;
    }

    /** Closes every open pop-out stage (for example during application shutdown). */
    public void closeAllPopouts() {
        List<HostedPanel> popouts = new ArrayList<>();
        for (PanelState state : states.values()) {
            if (state.mode == Mode.POPOUT) {
                popouts.add(state.panel);
            }
        }
        for (HostedPanel panel : popouts) {
            close(panel);
        }
    }

    /** The active hosted frame's header region, or {@code null} when closed. */
    public Region headerOf(HostedPanel panel) {
        Objects.requireNonNull(panel, "panel");
        PanelState state = states.get(panel.id());
        return state != null && state.activeFrame != null ? state.activeFrame.header() : null;
    }

    /** The active hosted frame's close button, or {@code null} when closed. */
    public Button closeButtonOf(HostedPanel panel) {
        Objects.requireNonNull(panel, "panel");
        PanelState state = states.get(panel.id());
        return state != null && state.activeFrame != null ? state.activeFrame.closeButton() : null;
    }

    /** The active hosted frame's pop-out button, or {@code null} when closed. */
    public Button popOutButtonOf(HostedPanel panel) {
        Objects.requireNonNull(panel, "panel");
        PanelState state = states.get(panel.id());
        return state != null && state.activeFrame != null ? state.activeFrame.popOutButton() : null;
    }

    /** The active hosted frame's open-as-tab button, or {@code null} when closed. */
    public Button openAsTabButtonOf(HostedPanel panel) {
        Objects.requireNonNull(panel, "panel");
        PanelState state = states.get(panel.id());
        return state != null && state.activeFrame != null ? state.activeFrame.openAsTabButton() : null;
    }

    /** The pop-out stage currently hosting {@code panel}, or {@code null} if not popped out. */
    public Stage popoutStage(HostedPanel panel) {
        Objects.requireNonNull(panel, "panel");
        PanelState state = states.get(panel.id());
        return state != null ? state.popoutStage : null;
    }

    /** The document tab currently hosting {@code panel}, or {@code null} if not in tab mode. */
    public DocumentTab tabOf(HostedPanel panel) {
        Objects.requireNonNull(panel, "panel");
        PanelState state = states.get(panel.id());
        return state != null ? state.tab : null;
    }

    private PanelState stateFor(HostedPanel panel) {
        return states.computeIfAbsent(panel.id(), ignored -> new PanelState(panel));
    }

    private void handleTabClosedByUser(DocumentTab closedTab) {
        for (PanelState state : states.values()) {
            if (state.mode == Mode.TAB && state.tab == closedTab) {
                detachContentNode(state.panel.content());
                state.tab = null;
                state.activeFrame = null;
                state.mode = Mode.CLOSED;
                onStateChanged.run();
                return;
            }
        }
    }

    private void detachFromCurrentHost(PanelState state) {
        detachContentNode(state.panel.content());

        if (state.mode == Mode.DOCKED && activeDockedPanel == state.panel) {
            dockedContainer.getChildren().clear();
            dockedContainer.setVisible(false);
            dockedContainer.setManaged(false);
            activeDockedPanel = null;
        }
        if (state.mode == Mode.POPOUT && state.popoutStage != null) {
            Stage stage = state.popoutStage;
            state.popoutStage = null;
            if (state.popoutThemeListener != null) {
                darkTheme.removeListener(state.popoutThemeListener);
                state.popoutThemeListener = null;
            }
            stage.setOnCloseRequest(null);
            stage.close();
        }
        if (state.mode == Mode.TAB && state.tab != null) {
            DocumentTab tab = state.tab;
            state.tab = null;
            documentTabs.closeWithoutUndo(tab);
        }
        state.activeFrame = null;
    }

    private static void detachContentNode(Region content) {
        if (content.getParent() instanceof Pane oldParent) {
            oldParent.getChildren().remove(content);
        }
    }

    private void placePopoutStage(Stage stage) {
        if (!WakaApplication.isVisibleRunAllowed()) {
            stage.setX(WakaApplication.OFFSCREEN_X);
            stage.setY(WakaApplication.OFFSCREEN_Y);
            return;
        }
        if (ownerStage != null) {
            stage.setX(ownerStage.getX() + 48);
            stage.setY(ownerStage.getY() + 48);
        }
    }

    private static void applyThemeClass(Region root, boolean dark) {
        root.getStyleClass().removeAll("theme-dark", "theme-light");
        root.getStyleClass().add(dark ? "theme-dark" : "theme-light");
    }

    private final class PanelFrame {

        private final VBox container = new VBox();
        private final HBox header = new HBox();
        private final Button openAsTabButton;
        private final Button popOutButton;
        private final Button closeButton;

        private PanelFrame(HostedPanel panel, Mode hostMode) {
            container.getStyleClass().add("waka-hosted-panel");
            if (hostMode == Mode.DOCKED) {
                container.getStyleClass().add("waka-hosted-panel-docked");
            }
            container.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);

            Label titleLabel = new Label(panel.title());
            titleLabel.getStyleClass().addAll("waka-body-small", "waka-hosted-header-title");

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            openAsTabButton = createHeaderButton(
                    Feather.COLUMNS,
                    "waka-hosted-tab-btn",
                    Strings.get("hostedPanel.openAsTab"),
                    () -> openAsTab(panel));
            openAsTabButton.setDisable(hostMode == Mode.TAB);

            popOutButton = createHeaderButton(
                    Feather.EXTERNAL_LINK,
                    "waka-hosted-popout-btn",
                    Strings.get("hostedPanel.popOut"),
                    () -> popOut(panel));
            popOutButton.setDisable(hostMode == Mode.POPOUT);

            closeButton = createHeaderButton(
                    Feather.X,
                    "waka-hosted-close-btn",
                    Strings.get("hostedPanel.close"),
                    () -> close(panel));

            header.getStyleClass().add("waka-hosted-header");
            header.setAlignment(Pos.CENTER_LEFT);
            header.setMinHeight(HEADER_HEIGHT);
            header.setPrefHeight(HEADER_HEIGHT);
            header.setMaxHeight(HEADER_HEIGHT);
            header.getChildren().setAll(
                    titleLabel, spacer, openAsTabButton, popOutButton, closeButton);

            Region divider = new Region();
            divider.getStyleClass().add("waka-divider");
            divider.setMinHeight(DIVIDER_THICKNESS);
            divider.setPrefHeight(DIVIDER_THICKNESS);
            divider.setMaxHeight(DIVIDER_THICKNESS);
            divider.setMaxWidth(Double.MAX_VALUE);

            StackPane contentSlot = new StackPane(panel.content());
            contentSlot.getStyleClass().add("waka-hosted-body");
            contentSlot.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
            VBox.setVgrow(contentSlot, Priority.ALWAYS);

            container.getChildren().setAll(header, divider, contentSlot);
        }

        private Region region() {
            return container;
        }

        private Region header() {
            return header;
        }

        private Button openAsTabButton() {
            return openAsTabButton;
        }

        private Button popOutButton() {
            return popOutButton;
        }

        private Button closeButton() {
            return closeButton;
        }

        private static Button createHeaderButton(
                Ikon iconCode, String styleClass, String label, Runnable action) {
            FontIcon icon = new FontIcon(iconCode);
            Button button = new Button();
            button.setGraphic(icon);
            button.getStyleClass().addAll("waka-icon-btn", styleClass);
            button.setMinSize(HEADER_BUTTON_SIZE, HEADER_BUTTON_SIZE);
            button.setPrefSize(HEADER_BUTTON_SIZE, HEADER_BUTTON_SIZE);
            button.setMaxSize(HEADER_BUTTON_SIZE, HEADER_BUTTON_SIZE);
            button.setAccessibleText(label);
            button.setTooltip(new Tooltip(label));
            button.setOnAction(event -> action.run());
            return button;
        }
    }

    private static final class PanelState {
        private final HostedPanel panel;
        private Mode mode = Mode.CLOSED;
        private PanelFrame activeFrame;
        private Stage popoutStage;
        private ChangeListener<Boolean> popoutThemeListener;
        private DocumentTab tab;

        private PanelState(HostedPanel panel) {
            this.panel = panel;
        }
    }
}
