package waka.app.packages;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.util.StringConverter;

import waka.app.Geometry;
import waka.core.i18n.Strings;
import waka.core.packages.PackageInfo;
import waka.core.packages.PackageService;
import waka.core.packages.PackageState;

/**
 * Side panel content for {@link waka.app.shell.RailMode#PACKAGES}, listing Weka packages with text
 * search, 3-state filtering ({@code Installed}, {@code Not loaded}, {@code Available}), explicit
 * repository cache refresh, local archive installation, and non-modal detail inspection.
 */
public final class PackagesSideView {

    /** State filter choices presented in the side panel filter combo box. */
    public enum StateFilter {
        ALL,
        INSTALLED,
        NOT_LOADED,
        AVAILABLE;

        /** Returns the localized label for this filter choice. */
        public String label() {
            return switch (this) {
                case ALL -> Strings.get("packages.filter.all");
                case INSTALLED -> Strings.get("packages.filter.installed");
                case NOT_LOADED -> Strings.get("packages.filter.notLoaded");
                case AVAILABLE -> Strings.get("packages.filter.available");
            };
        }

        boolean matches(PackageState state) {
            return switch (this) {
                case ALL -> true;
                case INSTALLED -> state == PackageState.INSTALLED_LOADED;
                case NOT_LOADED -> state == PackageState.INSTALLED_NOT_LOADED;
                case AVAILABLE -> state == PackageState.AVAILABLE;
            };
        }
    }

    private final PackageService packageService;
    private final Consumer<PackageInfo> onPackageSelected;
    private final Supplier<Optional<Path>> archiveChooser;
    private final Consumer<PackageInfo> onArchiveInstalled;
    private final Consumer<String> onStatusMessage;

    private final VBox root = new VBox();
    private final TextField searchField = new TextField();
    private final ComboBox<StateFilter> stateFilterCombo = new ComboBox<>();
    private final Button refreshButton = new Button(Strings.get("packages.action.refresh"));
    private final Button installZipButton = new Button(Strings.get("packages.action.installZip"));
    private final Label inlineErrorLabel = new Label();
    private final VBox listBox = new VBox();
    private final ScrollPane scrollPane = new ScrollPane(listBox);
    private final Label emptyTitle = new Label();
    private final Label emptyBody = new Label();
    private final VBox emptyState = new VBox();
    private final StackPane contentSlot = new StackPane();

    private final List<PackageInfo> allPackages = new ArrayList<>();
    private final List<PackageInfo> visiblePackages = new ArrayList<>();
    private final Map<String, HBox> rowsByName = new LinkedHashMap<>();
    private final Map<String, Label> badgesByName = new LinkedHashMap<>();

    private String selectedPackageName;
    private boolean busy;

    public PackagesSideView(
            PackageService packageService,
            Consumer<PackageInfo> onPackageSelected,
            Supplier<Optional<Path>> archiveChooser,
            Consumer<PackageInfo> onArchiveInstalled,
            Consumer<String> onStatusMessage) {
        this.packageService = Objects.requireNonNull(packageService, "packageService");
        this.onPackageSelected = onPackageSelected;
        this.archiveChooser = archiveChooser;
        this.onArchiveInstalled = onArchiveInstalled;
        this.onStatusMessage = onStatusMessage;

        buildHeader();
        buildBody();

        root.getStyleClass().add("waka-packages-side");
        root.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);

        applyFilters();
    }

    /** Root container placed inside {@link waka.app.shell.SidePanel}. */
    public Region region() {
        return root;
    }

    /** Reloads package metadata from {@link PackageService} and updates the filtered list. */
    public void refreshPackages() {
        List<PackageInfo> loaded = packageService.listPackages();
        allPackages.clear();
        allPackages.addAll(loaded);
        applyFilters();
    }

    /** Installs a local {@code .zip} package archive without blocking the FX thread. */
    public CompletableFuture<PackageInfo> installArchive(Path zipFile) {
        Objects.requireNonNull(zipFile, "zipFile");
        String fileName = zipFile.getFileName() != null
                ? zipFile.getFileName().toString()
                : zipFile.toString();
        runOnFx(() -> {
            setInlineError("");
            setBusy(true);
            publishStatus(Strings.format("packages.status.installing", fileName));
        });

        return packageService.installFromArchive(zipFile).whenComplete((installed, error) ->
                Platform.runLater(() -> {
                    setBusy(false);
                    if (handleAsyncError(error)) {
                        return;
                    }
                    publishStatus(Strings.get("statusBar.ready"));
                    selectedPackageName = installed.name();
                    refreshPackagesSafely();
                    if (onArchiveInstalled != null) {
                        onArchiveInstalled.accept(installed);
                    }
                }));
    }

    /** Triggers a user-initiated repository cache refresh without auto-fetching on startup. */
    public CompletableFuture<Void> refreshCache() {
        runOnFx(() -> {
            setInlineError("");
            setBusy(true);
            publishStatus(Strings.get("packages.status.refreshing"));
        });

        return packageService.refreshRepositoryCache().whenComplete((ignored, error) ->
                Platform.runLater(() -> {
                    setBusy(false);
                    if (handleAsyncError(error)) {
                        return;
                    }
                    publishStatus(Strings.get("statusBar.ready"));
                    refreshPackagesSafely();
                }));
    }

    /** Immutable snapshot of currently displayed packages after search and state filtering. */
    public List<PackageInfo> packages() {
        return List.copyOf(visiblePackages);
    }

    /** Search input filtering displayed packages. */
    public TextField searchField() {
        return searchField;
    }

    /** Combo box filtering packages by state ({@code All}, {@code Installed}, {@code Not loaded}, {@code Available}). */
    public ComboBox<StateFilter> stateFilterCombo() {
        return stateFilterCombo;
    }

    /** Button refreshing the repository cache on user demand. */
    public Button refreshButton() {
        return refreshButton;
    }

    /** Button opening a file chooser to install a package {@code .zip} archive. */
    public Button installZipButton() {
        return installZipButton;
    }

    /** Returns the rendered row for {@code packageName}, or {@code null} if filtered out. */
    public Region rowFor(String packageName) {
        return rowsByName.get(packageName);
    }

    /** Returns the state badge label for {@code packageName}, or {@code null} if filtered out. */
    public Label stateBadgeFor(String packageName) {
        return badgesByName.get(packageName);
    }

    /** Highlights {@code packageName} as the selected row in the list. */
    public void selectPackage(String packageName) {
        this.selectedPackageName = packageName;
        syncSelectionStyles();
    }

    /** Whether an asynchronous refresh or archive install is currently running. */
    public boolean isBusy() {
        return busy;
    }

    static String stateLabel(PackageState state) {
        return switch (state) {
            case INSTALLED_LOADED -> Strings.get("packages.state.installedLoaded");
            case INSTALLED_NOT_LOADED -> Strings.get("packages.state.installedNotLoaded");
            case AVAILABLE -> Strings.get("packages.state.available");
        };
    }

    static String stateBadgeStyleClass(PackageState state) {
        return switch (state) {
            case INSTALLED_LOADED -> "waka-package-badge-loaded";
            case INSTALLED_NOT_LOADED -> "waka-package-badge-unloaded";
            case AVAILABLE -> "waka-package-badge-available";
        };
    }

    private void buildHeader() {
        searchField.getStyleClass().addAll("waka-runs-filter", "waka-packages-search");
        searchField.setPromptText(Strings.get("packages.search.prompt"));
        searchField.setAccessibleText(Strings.get("packages.search.accessible"));
        searchField.setMaxWidth(Double.MAX_VALUE);
        searchField.textProperty().addListener((obs, oldText, newText) -> applyFilters());

        stateFilterCombo.setItems(FXCollections.observableArrayList(StateFilter.values()));
        stateFilterCombo.setValue(StateFilter.ALL);
        stateFilterCombo.getStyleClass().addAll("waka-option-combo", "waka-packages-filter-combo");
        stateFilterCombo.setAccessibleText(Strings.get("packages.filter.accessible"));
        stateFilterCombo.setMaxWidth(Double.MAX_VALUE);
        stateFilterCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(StateFilter filter) {
                return filter == null ? "" : filter.label();
            }

            @Override
            public StateFilter fromString(String string) {
                return StateFilter.ALL;
            }
        });
        stateFilterCombo.valueProperty().addListener((obs, oldVal, newVal) -> applyFilters());

        FontIcon refreshIcon = new FontIcon(Feather.REFRESH_CW);
        refreshButton.setGraphic(refreshIcon);
        refreshButton.setGraphicTextGap(6);
        refreshButton.getStyleClass().addAll("waka-toolbar-button", "waka-packages-refresh-btn");
        fixToControlHeight(refreshButton);
        refreshButton.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(refreshButton, Priority.ALWAYS);
        refreshButton.setOnAction(event -> refreshCache());

        FontIcon zipIcon = new FontIcon(Feather.FOLDER_PLUS);
        installZipButton.setGraphic(zipIcon);
        installZipButton.setGraphicTextGap(6);
        installZipButton.getStyleClass().addAll("waka-toolbar-button", "waka-packages-zip-btn");
        fixToControlHeight(installZipButton);
        installZipButton.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(installZipButton, Priority.ALWAYS);
        installZipButton.setOnAction(event -> chooseAndInstallArchive());

        HBox actionRow = new HBox(Geometry.SPACING * 2, refreshButton, installZipButton);
        actionRow.getStyleClass().add("waka-packages-actions");
        actionRow.setAlignment(Pos.CENTER_LEFT);

        inlineErrorLabel.getStyleClass().addAll("waka-caption", "waka-option-error");
        inlineErrorLabel.setWrapText(true);
        setInlineError("");

        VBox header = new VBox(
                Geometry.SPACING * 2,
                searchField,
                stateFilterCombo,
                actionRow,
                inlineErrorLabel);
        header.getStyleClass().add("waka-packages-head");
        root.getChildren().add(header);
    }

    private void buildBody() {
        FontIcon emptyIcon = new FontIcon(Feather.PACKAGE);
        emptyIcon.getStyleClass().add("waka-side-empty-icon");

        emptyTitle.getStyleClass().addAll("waka-body-small", "waka-side-empty-title");
        emptyTitle.setWrapText(true);
        emptyTitle.setTextAlignment(TextAlignment.CENTER);
        emptyTitle.setAlignment(Pos.CENTER);

        emptyBody.getStyleClass().addAll("waka-caption", "waka-side-empty-body");
        emptyBody.setWrapText(true);
        emptyBody.setTextAlignment(TextAlignment.CENTER);
        emptyBody.setAlignment(Pos.CENTER);

        emptyState.getStyleClass().add("waka-side-empty");
        emptyState.setAlignment(Pos.TOP_CENTER);
        emptyState.setSpacing(Geometry.SPACING * 2);
        emptyState.getChildren().setAll(emptyIcon, emptyTitle, emptyBody);

        listBox.getStyleClass().add("waka-packages-list");
        listBox.setMaxWidth(Double.MAX_VALUE);

        scrollPane.getStyleClass().add("waka-packages-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);

        contentSlot.getStyleClass().add("waka-packages-content");
        contentSlot.getChildren().setAll(emptyState, scrollPane);
        VBox.setVgrow(contentSlot, Priority.ALWAYS);

        root.getChildren().add(contentSlot);
    }

    private void applyFilters() {
        String query = searchField.getText() == null
                ? ""
                : searchField.getText().trim().toLowerCase(Locale.ROOT);
        StateFilter filter = stateFilterCombo.getValue() != null
                ? stateFilterCombo.getValue()
                : StateFilter.ALL;

        visiblePackages.clear();
        for (PackageInfo pkg : allPackages) {
            if (filter.matches(pkg.state()) && (query.isEmpty() || matchesQuery(pkg, query))) {
                visiblePackages.add(pkg);
            }
        }
        rebuildRows(allPackages.isEmpty() && query.isEmpty() && filter == StateFilter.ALL);
    }

    private void rebuildRows(boolean catalogEmpty) {
        listBox.getChildren().clear();
        rowsByName.clear();
        badgesByName.clear();

        boolean empty = visiblePackages.isEmpty();
        if (empty) {
            if (catalogEmpty) {
                emptyTitle.setText(Strings.get("sidePanel.packages.emptyTitle"));
                emptyBody.setText(Strings.get("sidePanel.packages.emptyBody"));
            } else {
                emptyTitle.setText(Strings.get("packages.filter.emptyTitle"));
                emptyBody.setText(Strings.get("packages.filter.emptyBody"));
            }
        }
        emptyState.setVisible(empty);
        emptyState.setManaged(empty);
        scrollPane.setVisible(!empty);
        scrollPane.setManaged(!empty);

        for (PackageInfo pkg : visiblePackages) {
            HBox row = createRow(pkg);
            rowsByName.put(pkg.name(), row);
            listBox.getChildren().add(row);
        }
        syncSelectionStyles();
    }

    private HBox createRow(PackageInfo pkg) {
        Label nameLabel = new Label(pkg.name());
        nameLabel.getStyleClass().addAll("waka-body-small", "waka-package-item-name");
        nameLabel.setMinWidth(0);
        nameLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(nameLabel, Priority.ALWAYS);

        Label stateBadge = new Label(stateLabel(pkg.state()));
        stateBadge.getStyleClass().addAll(
                "waka-caption", "waka-package-badge", stateBadgeStyleClass(pkg.state()));
        stateBadge.setMinWidth(Region.USE_PREF_SIZE);
        badgesByName.put(pkg.name(), stateBadge);

        HBox topLine = new HBox(Geometry.SPACING, nameLabel, stateBadge);
        topLine.setAlignment(Pos.CENTER_LEFT);

        String versionSummary = formatVersionSummary(pkg);
        String metaText = pkg.category().isBlank()
                ? versionSummary
                : (versionSummary.isBlank()
                        ? pkg.category()
                        : versionSummary + " \u00B7 " + pkg.category());
        Label metaLabel = new Label(metaText);
        metaLabel.getStyleClass().addAll("waka-caption", "waka-package-item-meta");
        metaLabel.setWrapText(true);

        VBox content = new VBox(2, topLine, metaLabel);
        if (!pkg.title().isBlank() && !pkg.title().equalsIgnoreCase(pkg.name())) {
            Label titleLabel = new Label(pkg.title());
            titleLabel.getStyleClass().addAll("waka-caption", "waka-package-item-title");
            titleLabel.setWrapText(true);
            content.getChildren().add(titleLabel);
        }
        HBox.setHgrow(content, Priority.ALWAYS);

        HBox row = new HBox(content);
        row.getStyleClass().add("waka-package-item");
        row.setAlignment(Pos.CENTER_LEFT);
        row.setMaxWidth(Double.MAX_VALUE);
        row.setOnMouseClicked(event -> {
            selectedPackageName = pkg.name();
            syncSelectionStyles();
            if (onPackageSelected != null) {
                onPackageSelected.accept(pkg);
            }
        });
        return row;
    }

    private void syncSelectionStyles() {
        for (Map.Entry<String, HBox> entry : rowsByName.entrySet()) {
            HBox row = entry.getValue();
            row.getStyleClass().remove("waka-package-item-selected");
            if (entry.getKey().equals(selectedPackageName)) {
                row.getStyleClass().add("waka-package-item-selected");
            }
        }
    }

    private void chooseAndInstallArchive() {
        if (archiveChooser == null || busy) {
            return;
        }
        archiveChooser.get().ifPresent(this::installArchive);
    }

    private boolean handleAsyncError(Throwable error) {
        if (error == null) {
            return false;
        }
        Throwable unwrapped = unwrap(error);
        if (unwrapped instanceof CancellationException) {
            return true;
        }
        setInlineError(cleanMessage(unwrapped));
        publishStatus(Strings.get("statusBar.failed"));
        return true;
    }

    private void refreshPackagesSafely() {
        try {
            refreshPackages();
        } catch (IllegalStateException ignored) {
            // PackageService may have closed before this queued FX callback executed.
        }
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        refreshButton.setDisable(busy);
        installZipButton.setDisable(busy);
    }

    private void setInlineError(String message) {
        boolean hasError = message != null && !message.isBlank();
        inlineErrorLabel.setText(hasError ? message : "");
        inlineErrorLabel.setVisible(hasError);
        inlineErrorLabel.setManaged(hasError);
    }

    private void publishStatus(String text) {
        if (onStatusMessage != null && text != null) {
            onStatusMessage.accept(text);
        }
    }

    private static String formatVersionSummary(PackageInfo pkg) {
        if (pkg.state() == PackageState.AVAILABLE) {
            return pkg.latestVersion();
        }
        if (!pkg.installedVersion().isBlank()
                && !pkg.latestVersion().isBlank()
                && !pkg.installedVersion().equals(pkg.latestVersion())) {
            return Strings.format(
                    "packages.version.installedWithLatest",
                    pkg.installedVersion(),
                    pkg.latestVersion());
        }
        return pkg.installedVersion().isBlank() ? pkg.latestVersion() : pkg.installedVersion();
    }

    private static boolean matchesQuery(PackageInfo pkg, String query) {
        return containsIgnoreCase(pkg.name(), query)
                || containsIgnoreCase(pkg.title(), query)
                || containsIgnoreCase(pkg.category(), query)
                || containsIgnoreCase(pkg.description(), query)
                || containsIgnoreCase(pkg.author(), query);
    }

    private static boolean containsIgnoreCase(String value, String lowerQuery) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerQuery);
    }

    private static void runOnFx(Runnable action) {
        if (Platform.isFxApplicationThread()) {
            action.run();
        } else {
            Platform.runLater(action);
        }
    }

    private static void fixToControlHeight(Region control) {
        control.setMinHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setPrefHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
        control.setMaxHeight(Geometry.TOOLBAR_CONTROL_HEIGHT);
    }

    private static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static String cleanMessage(Throwable error) {
        String msg = error.getMessage();
        return msg == null || msg.isBlank() ? error.getClass().getSimpleName() : msg.trim();
    }
}
