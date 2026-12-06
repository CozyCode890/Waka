package waka.app.shell;

import java.util.Objects;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import waka.core.i18n.Strings;

/**
 * A collapsible block of verbatim Weka run output inside {@link BottomPanel}.
 *
 * <p>Displays a single-line header formatted as {@code dataset · scheme · optionString · startTime}
 * and a monospace body that can be collapsed or expanded by clicking the header.
 */
public final class RunBlockView {

    private final VBox node = new VBox();
    private final HBox header = new HBox();
    private final FontIcon chevronIcon = new FontIcon(Feather.CHEVRON_DOWN);
    private final Label titleLabel = new Label();
    private final Label bodyLabel = new Label();

    private final BooleanProperty expanded = new SimpleBooleanProperty(this, "expanded", true);

    private final String dataset;
    private final String scheme;
    private final String optionString;
    private final String startTime;
    private final String bodyText;

    /**
     * Creates a run-output block with a formatted metadata header and monospace body.
     */
    public RunBlockView(
            String dataset,
            String scheme,
            String optionString,
            String startTime,
            String bodyText) {
        this.dataset = Objects.requireNonNull(dataset, "dataset");
        this.scheme = Objects.requireNonNull(scheme, "scheme");
        this.optionString = Objects.requireNonNull(optionString, "optionString");
        this.startTime = Objects.requireNonNull(startTime, "startTime");
        this.bodyText = Objects.requireNonNull(bodyText, "bodyText");

        chevronIcon.getStyleClass().add("waka-run-block-chevron");

        titleLabel.setText(Strings.format(
                "bottomPanel.runBlock.header", dataset, scheme, optionString, startTime));
        titleLabel.getStyleClass().addAll("waka-body-small", "waka-run-block-title");
        HBox.setHgrow(titleLabel, Priority.ALWAYS);

        header.getStyleClass().add("waka-run-block-head");
        header.setAlignment(Pos.CENTER_LEFT);
        header.setAccessibleText(Strings.get("bottomPanel.runBlock.toggle"));
        header.getChildren().setAll(chevronIcon, titleLabel);
        header.setOnMouseClicked(event -> toggle());

        bodyLabel.setText(bodyText);
        bodyLabel.getStyleClass().addAll("waka-mono", "waka-run-block-body");
        bodyLabel.setWrapText(true);
        bodyLabel.setMaxWidth(Double.MAX_VALUE);

        node.getStyleClass().add("waka-run-block");
        node.setMaxWidth(Double.MAX_VALUE);
        node.getChildren().setAll(header, bodyLabel);

        expanded.addListener((property, wasExpanded, isExpanded) -> refreshExpanded(isExpanded));
        refreshExpanded(expanded.get());
    }

    /** The root node of this run block. */
    public Region region() {
        return node;
    }

    /** The clickable header bar that toggles the monospace output body. */
    public Region header() {
        return header;
    }

    /** The formatted header label ({@code dataset · scheme · optionString · startTime}). */
    public Label titleLabel() {
        return titleLabel;
    }

    /** The monospace output body label. */
    public Label bodyLabel() {
        return bodyLabel;
    }

    /** Whether the monospace output body is currently expanded. */
    public BooleanProperty expandedProperty() {
        return expanded;
    }

    public boolean isExpanded() {
        return expanded.get();
    }

    /** Collapses when expanded, expands when collapsed. */
    public void toggle() {
        expanded.set(!expanded.get());
    }

    public String dataset() {
        return dataset;
    }

    public String scheme() {
        return scheme;
    }

    public String optionString() {
        return optionString;
    }

    public String startTime() {
        return startTime;
    }

    public String bodyText() {
        return bodyText;
    }

    private void refreshExpanded(boolean isExpanded) {
        bodyLabel.setVisible(isExpanded);
        bodyLabel.setManaged(isExpanded);
        chevronIcon.setIconCode(isExpanded ? Feather.CHEVRON_DOWN : Feather.CHEVRON_RIGHT);
    }
}
