package waka.app.shell;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import waka.app.Geometry;
import waka.core.commands.CommandDescriptor;
import waka.core.commands.CommandRegistry;
import waka.core.i18n.Strings;
import waka.core.keymap.Keymap;

/**
 * Floating command palette overlay (600px wide, 76px from the top edge over a 30% scrim).
 *
 * <p>Filters commands from {@link CommandRegistry} with a self-contained fuzzy matcher, displays
 * the effective shortcut badge from {@link Keymap}, and supports Up/Down navigation, Enter to
 * execute, and Escape or scrim click to dismiss.
 */
public final class CommandPalette {

    private static final double LIST_MAX_HEIGHT = 320;
    private static final double DIVIDER_THICKNESS = 1;

    private final StackPane scrim = new StackPane();
    private final VBox panel = new VBox();
    private final TextField searchField = new TextField();
    private final VBox rowsBox = new VBox();
    private final ScrollPane scrollPane = new ScrollPane(rowsBox);
    private final Label emptyLabel = new Label(Strings.get("commandPalette.empty"));

    private final BooleanProperty open = new SimpleBooleanProperty(this, "open", false);
    private final List<HBox> rowNodes = new ArrayList<>();
    private final Map<String, HBox> rowsByCommandId = new HashMap<>();

    private CommandRegistry registry = new CommandRegistry();
    private Keymap keymap = Keymap.loadDefaults();
    private List<CommandDescriptor> filtered = List.of();
    private int selectedIndex = -1;
    private Node previousFocus;

    public CommandPalette() {
        scrim.getStyleClass().add("waka-palette-scrim");
        scrim.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        scrim.setOnMouseClicked(event -> {
            if (event.getTarget() == scrim) {
                close();
            }
        });

        searchField.getStyleClass().add("waka-palette-input");
        searchField.setPromptText(Strings.get("commandPalette.prompt"));
        searchField.setAccessibleText(Strings.get("commandPalette.prompt"));
        searchField.textProperty().addListener((obs, oldText, newText) -> refreshResults());
        HBox.setHgrow(searchField, Priority.ALWAYS);

        HBox inputWrap = new HBox(searchField);
        inputWrap.getStyleClass().add("waka-palette-input-wrap");
        inputWrap.setAlignment(Pos.CENTER_LEFT);

        Region divider = new Region();
        divider.getStyleClass().add("waka-divider");
        divider.setMinHeight(DIVIDER_THICKNESS);
        divider.setPrefHeight(DIVIDER_THICKNESS);
        divider.setMaxHeight(DIVIDER_THICKNESS);
        divider.setMaxWidth(Double.MAX_VALUE);

        rowsBox.getStyleClass().add("waka-palette-list");
        rowsBox.setMaxWidth(Double.MAX_VALUE);

        emptyLabel.getStyleClass().addAll("waka-body-small", "waka-palette-empty");
        emptyLabel.setMaxWidth(Double.MAX_VALUE);

        scrollPane.getStyleClass().add("waka-palette-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setMaxHeight(LIST_MAX_HEIGHT);

        panel.getStyleClass().add("waka-palette");
        panel.setMinWidth(Geometry.COMMAND_PALETTE_WIDTH);
        panel.setPrefWidth(Geometry.COMMAND_PALETTE_WIDTH);
        panel.setMaxWidth(Geometry.COMMAND_PALETTE_WIDTH);
        panel.setMaxHeight(Region.USE_PREF_SIZE);
        panel.setAccessibleText(Strings.get("shell.commandPalette"));
        panel.setOnMouseClicked(MouseEvent::consume);
        panel.getChildren().setAll(inputWrap, divider, scrollPane);
        panel.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (handleKeyPressed(event)) {
                event.consume();
            }
        });

        StackPane.setAlignment(panel, Pos.TOP_CENTER);
        StackPane.setMargin(panel, new Insets(Geometry.COMMAND_PALETTE_TOP_INSET, 0, 0, 0));

        scrim.getChildren().setAll(panel);
        scrim.setVisible(false);
        scrim.setManaged(false);
    }

    /** The full-window overlay container including the 30% scrim. */
    public Region region() {
        return scrim;
    }

    /** The 600px palette card placed 76px below the top edge. */
    public Region panel() {
        return panel;
    }

    /** Connects the palette to the active command registry and effective keymap. */
    public void bind(CommandRegistry registry, Keymap keymap) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.keymap = Objects.requireNonNull(keymap, "keymap");
        if (isOpen()) {
            refreshResults();
        }
    }

    /** Shows the palette, resets the filter text, and focuses the search input. */
    public void open() {
        if (!isOpen()) {
            Scene scene = scrim.getScene();
            Node focusOwner = scene != null ? scene.getFocusOwner() : null;
            previousFocus = (focusOwner != null && !isDescendant(panel, focusOwner)) ? focusOwner : null;
        }

        open.set(true);
        scrim.setVisible(true);
        scrim.setManaged(true);

        searchField.clear();
        refreshResults();
        searchField.requestFocus();
    }

    /** Hides the palette and restores focus to the node that held it before opening. */
    public void close() {
        if (!isOpen()) {
            return;
        }
        open.set(false);
        scrim.setVisible(false);
        scrim.setManaged(false);

        if (previousFocus != null && previousFocus.getScene() == scrim.getScene()) {
            previousFocus.requestFocus();
        }
        previousFocus = null;
    }

    public boolean isOpen() {
        return open.get();
    }

    public BooleanProperty openProperty() {
        return open;
    }

    public TextField searchField() {
        return searchField;
    }

    /** Immutable snapshot of the currently filtered command descriptors in display order. */
    public List<CommandDescriptor> filteredCommands() {
        return filtered;
    }

    /** Currently highlighted row index, or {@code -1} when no commands match. */
    public int selectedIndex() {
        return selectedIndex;
    }

    /** Currently highlighted command descriptor, or {@code null} when no commands match. */
    public CommandDescriptor selectedCommand() {
        if (selectedIndex < 0 || selectedIndex >= filtered.size()) {
            return null;
        }
        return filtered.get(selectedIndex);
    }

    /** Rendered row node for {@code commandId}, or {@code null} if not currently displayed. */
    public Region row(String commandId) {
        Objects.requireNonNull(commandId, "commandId");
        return rowsByCommandId.get(commandId);
    }

    /**
     * Handles navigation, execution, and dismissal keys while the palette is open.
     *
     * @return {@code true} if the key event was handled by the palette
     */
    public boolean handleKeyPressed(KeyEvent event) {
        if (!isOpen() || event == null) {
            return false;
        }
        KeyCode code = event.getCode();
        if (code == KeyCode.ESCAPE) {
            close();
            return true;
        }
        if (code == KeyCode.DOWN) {
            moveSelection(1);
            return true;
        }
        if (code == KeyCode.UP) {
            moveSelection(-1);
            return true;
        }
        if (code == KeyCode.ENTER) {
            executeSelected();
            return true;
        }
        return false;
    }

    /**
     * Filters and ranks {@code commands} against {@code query} using multi-token fuzzy subsequence
     * matching.
     */
    public static List<CommandDescriptor> filterCommands(
            List<CommandDescriptor> commands, String query) {
        Objects.requireNonNull(commands, "commands");
        if (query == null || query.isBlank()) {
            return List.copyOf(commands);
        }

        String normalizedQuery = query.trim().toLowerCase(Locale.ROOT);
        String[] tokens = normalizedQuery.split("\\s+");

        record ScoredCommand(CommandDescriptor descriptor, int score, int order) {
        }

        List<ScoredCommand> matches = new ArrayList<>();
        for (int i = 0; i < commands.size(); i++) {
            CommandDescriptor descriptor = commands.get(i);
            int score = scoreDescriptor(descriptor, normalizedQuery, tokens);
            if (score != Integer.MIN_VALUE) {
                matches.add(new ScoredCommand(descriptor, score, i));
            }
        }

        matches.sort(Comparator.comparingInt(ScoredCommand::score).reversed()
                .thenComparingInt(ScoredCommand::order));

        List<CommandDescriptor> result = new ArrayList<>(matches.size());
        for (ScoredCommand match : matches) {
            result.add(match.descriptor());
        }
        return List.copyOf(result);
    }

    private void refreshResults() {
        filtered = filterCommands(registry.all(), searchField.getText());
        rowsBox.getChildren().clear();
        rowNodes.clear();
        rowsByCommandId.clear();

        if (filtered.isEmpty()) {
            selectedIndex = -1;
            rowsBox.getChildren().add(emptyLabel);
            return;
        }

        for (int i = 0; i < filtered.size(); i++) {
            CommandDescriptor descriptor = filtered.get(i);
            HBox row = createRow(descriptor, i);
            rowNodes.add(row);
            rowsByCommandId.put(descriptor.id(), row);
            rowsBox.getChildren().add(row);
        }

        selectedIndex = 0;
        refreshSelectionStyles();
    }

    private HBox createRow(CommandDescriptor descriptor, int index) {
        Label titleLabel = new Label(descriptor.qualifiedLabel());
        titleLabel.getStyleClass().addAll("waka-body-small", "waka-palette-row-label");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox row = new HBox(titleLabel, spacer);
        row.getStyleClass().add("waka-palette-row");
        row.setAlignment(Pos.CENTER_LEFT);
        row.setMaxWidth(Double.MAX_VALUE);

        keymap.bindingFor(descriptor.id()).ifPresent(chord -> {
            Label badge = new Label(chord.displayLabel());
            badge.getStyleClass().add("waka-kbd");
            row.getChildren().add(badge);
        });

        row.setOnMouseClicked(event -> {
            selectedIndex = index;
            refreshSelectionStyles();
            executeSelected();
        });
        return row;
    }

    private void moveSelection(int delta) {
        if (filtered.isEmpty()) {
            selectedIndex = -1;
            return;
        }
        int count = filtered.size();
        if (selectedIndex < 0) {
            selectedIndex = 0;
        } else {
            selectedIndex = (selectedIndex + delta + count) % count;
        }
        refreshSelectionStyles();
        ensureSelectedVisible();
    }

    private void refreshSelectionStyles() {
        for (int i = 0; i < rowNodes.size(); i++) {
            HBox row = rowNodes.get(i);
            row.getStyleClass().remove("waka-palette-row-selected");
            if (i == selectedIndex) {
                row.getStyleClass().add("waka-palette-row-selected");
            }
        }
    }

    private void ensureSelectedVisible() {
        if (selectedIndex < 0 || selectedIndex >= rowNodes.size() || rowNodes.size() <= 1) {
            return;
        }
        double fraction = (double) selectedIndex / (rowNodes.size() - 1);
        scrollPane.setVvalue(fraction);
    }

    private void executeSelected() {
        CommandDescriptor command = selectedCommand();
        if (command == null) {
            return;
        }
        close();
        registry.execute(command.id());
    }

    private static int scoreDescriptor(
            CommandDescriptor descriptor, String fullQuery, String[] tokens) {
        String qualified = descriptor.qualifiedLabel().toLowerCase(Locale.ROOT);
        int labelScore = scoreCandidate(qualified, fullQuery, tokens);
        if (labelScore != Integer.MIN_VALUE) {
            return 1000 + labelScore;
        }
        String id = descriptor.id().toLowerCase(Locale.ROOT);
        return scoreCandidate(id, fullQuery, tokens);
    }

    private static int scoreCandidate(String text, String fullQuery, String[] tokens) {
        int totalScore = 0;
        if (text.contains(fullQuery)) {
            totalScore += 100;
        }
        for (String token : tokens) {
            int tokenScore = scoreToken(text, token);
            if (tokenScore == Integer.MIN_VALUE) {
                return Integer.MIN_VALUE;
            }
            totalScore += tokenScore;
        }
        return totalScore;
    }

    private static int scoreToken(String text, String token) {
        if (token.isEmpty()) {
            return 0;
        }
        int textIndex = 0;
        int tokenIndex = 0;
        int previousMatch = -2;
        int firstMatch = -1;
        int score = 0;

        while (textIndex < text.length() && tokenIndex < token.length()) {
            if (text.charAt(textIndex) == token.charAt(tokenIndex)) {
                if (firstMatch < 0) {
                    firstMatch = textIndex;
                }
                score += 10;
                if (textIndex == previousMatch + 1) {
                    score += 12;
                }
                if (isWordBoundary(text, textIndex)) {
                    score += 15;
                }
                previousMatch = textIndex;
                tokenIndex++;
            }
            textIndex++;
        }

        if (tokenIndex < token.length()) {
            return Integer.MIN_VALUE;
        }
        if (text.contains(token)) {
            score += 40;
        }
        return score - firstMatch;
    }

    private static boolean isWordBoundary(String text, int index) {
        if (index == 0) {
            return true;
        }
        char prev = text.charAt(index - 1);
        return prev == ' ' || prev == ':' || prev == '.' || prev == '-' || prev == '_';
    }

    private static boolean isDescendant(Node ancestor, Node candidate) {
        for (Node current = candidate; current != null; current = current.getParent()) {
            if (current == ancestor) {
                return true;
            }
        }
        return false;
    }
}
