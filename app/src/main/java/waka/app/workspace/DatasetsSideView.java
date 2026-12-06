package waka.app.workspace;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;

import waka.app.Geometry;
import waka.core.data.DatasetSummary;
import waka.core.i18n.Strings;

/**
 * Side panel content for {@link waka.app.shell.RailMode#DATASETS}, providing an open-dataset action
 * and a live list of currently open {@link DatasetSession} entries.
 */
public final class DatasetsSideView {

    private static final double DOT_SIZE = 7.0;

    private final VBox root = new VBox();
    private final Button openButton = new Button(Strings.get("datasets.openDataset"));
    private final VBox listBox = new VBox();
    private final ScrollPane scrollPane = new ScrollPane(listBox);
    private final VBox emptyState = new VBox();
    private final StackPane contentSlot = new StackPane();

    private final Consumer<DatasetSession> onSelectSession;

    public DatasetsSideView(
            Runnable onOpenDatasetClicked, Consumer<DatasetSession> onSelectSession) {
        Objects.requireNonNull(onOpenDatasetClicked, "onOpenDatasetClicked");
        this.onSelectSession = Objects.requireNonNull(onSelectSession, "onSelectSession");

        FontIcon openIcon = new FontIcon(Feather.FOLDER_PLUS);
        openIcon.getStyleClass().add("waka-datasets-open-icon");
        openButton.setGraphic(openIcon);
        openButton.setGraphicTextGap(8);
        openButton.getStyleClass().addAll("waka-toolbar-button", "waka-datasets-open-btn");
        openButton.setMaxWidth(Double.MAX_VALUE);
        openButton.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        openButton.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        openButton.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        openButton.setOnAction(event -> onOpenDatasetClicked.run());

        HBox actionRow = new HBox(openButton);
        HBox.setHgrow(openButton, Priority.ALWAYS);
        actionRow.getStyleClass().add("waka-datasets-head");

        FontIcon emptyIcon = new FontIcon(Feather.DATABASE);
        emptyIcon.getStyleClass().add("waka-side-empty-icon");

        Label emptyTitle = new Label(Strings.get("sidePanel.datasets.emptyTitle"));
        emptyTitle.getStyleClass().addAll("waka-body-small", "waka-side-empty-title");
        emptyTitle.setWrapText(true);
        emptyTitle.setTextAlignment(TextAlignment.CENTER);
        emptyTitle.setAlignment(Pos.CENTER);

        Label emptyBody = new Label(Strings.get("sidePanel.datasets.emptyBody"));
        emptyBody.getStyleClass().addAll("waka-caption", "waka-side-empty-body");
        emptyBody.setWrapText(true);
        emptyBody.setTextAlignment(TextAlignment.CENTER);
        emptyBody.setAlignment(Pos.CENTER);

        emptyState.getStyleClass().add("waka-side-empty");
        emptyState.setAlignment(Pos.TOP_CENTER);
        emptyState.setSpacing(Geometry.SPACING * 2);
        emptyState.getChildren().setAll(emptyIcon, emptyTitle, emptyBody);

        listBox.getStyleClass().add("waka-datasets-list");
        listBox.setMaxWidth(Double.MAX_VALUE);

        scrollPane.getStyleClass().add("waka-datasets-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);

        contentSlot.getStyleClass().add("waka-datasets-content");
        contentSlot.getChildren().setAll(emptyState, scrollPane);
        VBox.setVgrow(contentSlot, Priority.ALWAYS);

        root.getStyleClass().add("waka-datasets-side");
        root.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        root.getChildren().setAll(actionRow, contentSlot);

        setSessions(List.of(), null);
    }

    /** Root container placed inside {@link waka.app.shell.SidePanel}. */
    public Region region() {
        return root;
    }

    /** Button triggering the host file chooser to open a dataset. */
    public Button openButton() {
        return openButton;
    }

    /** Refreshes the displayed session rows and highlights {@code active}. */
    public void setSessions(List<DatasetSession> sessions, DatasetSession active) {
        Objects.requireNonNull(sessions, "sessions");
        listBox.getChildren().clear();

        boolean empty = sessions.isEmpty();
        emptyState.setVisible(empty);
        emptyState.setManaged(empty);
        scrollPane.setVisible(!empty);
        scrollPane.setManaged(!empty);

        for (DatasetSession session : sessions) {
            listBox.getChildren().add(createRow(session, session == active));
        }
    }

    private HBox createRow(DatasetSession session, boolean active) {
        DatasetSummary summary = session.summary();

        Label nameLabel = new Label(summary.displayName());
        nameLabel.getStyleClass().addAll("waka-body-small", "waka-dataset-item-name");

        Label metaLabel = new Label(Strings.format(
                "datasets.rowSummary",
                Integer.toString(summary.numInstances()),
                Integer.toString(summary.numAttributes())));
        metaLabel.getStyleClass().addAll("waka-caption", "waka-dataset-item-meta");

        VBox textColumn = new VBox(2, nameLabel, metaLabel);
        HBox.setHgrow(textColumn, Priority.ALWAYS);

        Region unsavedDot = new Region();
        unsavedDot.getStyleClass().add("waka-dataset-item-dot");
        unsavedDot.setMinSize(DOT_SIZE, DOT_SIZE);
        unsavedDot.setPrefSize(DOT_SIZE, DOT_SIZE);
        unsavedDot.setMaxSize(DOT_SIZE, DOT_SIZE);
        boolean unsaved = session.tab().unsavedProperty().get();
        unsavedDot.setVisible(unsaved);
        unsavedDot.setManaged(unsaved);

        HBox row = new HBox(Geometry.SPACING * 2, textColumn, unsavedDot);
        row.getStyleClass().add("waka-dataset-item");
        if (active) {
            row.getStyleClass().add("waka-dataset-item-active");
        }
        row.setAlignment(Pos.CENTER_LEFT);
        row.setMaxWidth(Double.MAX_VALUE);
        row.setOnMouseClicked(event -> onSelectSession.accept(session));
        return row;
    }
}
