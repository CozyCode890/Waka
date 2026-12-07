package waka.app.packages;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import waka.app.Geometry;
import waka.app.shell.HostedPanel;
import waka.core.i18n.Strings;
import waka.core.packages.DependencyPreview;
import waka.core.packages.PackageDependency;
import waka.core.packages.PackageInfo;
import waka.core.packages.PackageService;
import waka.core.packages.PackageState;

/**
 * Non-modal package details, version pinning, dependency preview, and package lifecycle controls
 * hosted inside {@link waka.app.shell.HostedPanelHost}.
 */
public final class PackageDetailView {

    private final PackageService packageService;
    private final Consumer<PackageInfo> onPackageChanged;
    private final Consumer<String> onStatusMessage;
    private final BiConsumer<String, Runnable> onShowUndoToast;

    private final ScrollPane scrollPane = new ScrollPane();
    private final VBox page = new VBox();
    private final HostedPanel hostedPanel;

    private final Label titleLabel = new Label();
    private final Label subtitleLabel = new Label();
    private final Label stateBadge = new Label();
    private final ComboBox<String> versionCombo = new ComboBox<>();
    private final Button installButton = new Button(Strings.get("packages.action.install"));
    private final Button loadToggleButton = new Button(Strings.get("packages.action.unload"));
    private final Button uninstallButton = new Button(Strings.get("packages.action.uninstall"));
    private final Label errorLabel = new Label();
    private final VBox dependencyPreviewBox = new VBox(Geometry.SPACING);
    private final VBox providedClassesBox = new VBox(Geometry.SPACING);

    private final Set<String> localArchivePackages = new LinkedHashSet<>();
    private final List<Path> tempBackupArchives = new ArrayList<>();

    private PackageInfo currentPackage;
    private DependencyPreview currentPreview;
    private boolean syncingControls;
    private boolean busy;

    public PackageDetailView(
            PackageService packageService,
            Consumer<PackageInfo> onPackageChanged,
            Consumer<String> onStatusMessage,
            BiConsumer<String, Runnable> onShowUndoToast) {
        this.packageService = Objects.requireNonNull(packageService, "packageService");
        this.onPackageChanged = onPackageChanged;
        this.onStatusMessage = onStatusMessage;
        this.onShowUndoToast = onShowUndoToast;

        page.getStyleClass().add("waka-package-detail-page");
        page.setMaxWidth(Double.MAX_VALUE);

        scrollPane.getStyleClass().add("waka-package-detail-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setContent(page);

        hostedPanel = new HostedPanel("packages", Strings.get("packages.panelTitle"), scrollPane);

        configureInteractiveControls();
        showPackage(null);
    }

    /** The {@link HostedPanel} descriptor registered with {@link waka.app.shell.HostedPanelHost}. */
    public HostedPanel hostedPanel() {
        return hostedPanel;
    }

    /** The single root JavaFX node reparented across Docked, Pop-out, and Tab hosts. */
    public Region region() {
        return scrollPane;
    }

    /** Displays {@code pkg} details, version pin choices, and dependency preview, or empty state. */
    public void showPackage(PackageInfo pkg) {
        String previousName = currentPackage != null ? currentPackage.name() : null;
        this.currentPackage = pkg;
        this.currentPreview = null;
        page.getChildren().clear();

        if (pkg == null) {
            setErrorText("");
            Label empty = new Label(Strings.get("packages.detail.empty"));
            empty.getStyleClass().addAll("waka-body-small", "waka-package-detail-empty");
            empty.setWrapText(true);
            page.getChildren().add(empty);
            return;
        }

        if (!pkg.name().equals(previousName)) {
            setErrorText("");
        }

        VBox headerCard = buildHeaderCard(pkg);
        VBox actionsCard = buildActionsCard(pkg);
        VBox metadataCard = buildMetadataCard(pkg);
        VBox previewCard = buildDependencyPreviewCard();
        VBox classesCard = buildProvidedClassesCard(pkg);

        page.getChildren().setAll(
                headerCard,
                actionsCard,
                metadataCard,
                previewCard,
                classesCard);

        updateDependencyPreview(pkg.name(), versionCombo.getValue());
        updateActionButtonsState();
    }

    /** Refreshes the currently displayed package from {@link PackageService}, if one is shown. */
    public void refreshIfShowing() {
        if (currentPackage == null) {
            return;
        }
        Optional<PackageInfo> updated = packageService.findPackage(currentPackage.name());
        showPackage(updated.orElse(null));
    }

    /** Records that {@code packageName} was installed from a local archive rather than a repo. */
    public void markInstalledFromArchive(String packageName) {
        if (packageName != null && !packageName.isBlank()) {
            localArchivePackages.add(packageName.trim());
        }
    }

    /** Deletes any temporary backup archives created for uninstall undo operations. */
    public void dispose() {
        for (Path backup : tempBackupArchives) {
            try {
                Files.deleteIfExists(backup);
            } catch (IOException ignored) {
                // Best-effort temp archive cleanup on shutdown.
            }
        }
        tempBackupArchives.clear();
    }

    /** Currently displayed package snapshot, if any. */
    public Optional<PackageInfo> currentPackage() {
        return Optional.ofNullable(currentPackage);
    }

    /** Latest computed dependency preview for the pinned version, if available. */
    public Optional<DependencyPreview> currentPreview() {
        return Optional.ofNullable(currentPreview);
    }

    /** Combo box pinning the version to inspect and install. */
    public ComboBox<String> versionCombo() {
        return versionCombo;
    }

    /** Action button installing the pinned package version from repository. */
    public Button installButton() {
        return installButton;
    }

    /** Action button toggling between loaded and unloaded states for an installed package. */
    public Button loadToggleButton() {
        return loadToggleButton;
    }

    /** Action button uninstalling an installed package immediately with Undo toast support. */
    public Button uninstallButton() {
        return uninstallButton;
    }

    /** Badge displaying the current {@link PackageState}. */
    public Label stateBadge() {
        return stateBadge;
    }

    /** Inline error label surfacing non-modal package operation failures. */
    public Label errorLabel() {
        return errorLabel;
    }

    /** Container rendering the computed {@link DependencyPreview}. */
    public Region dependencyPreviewRegion() {
        return dependencyPreviewBox;
    }

    /** Container rendering {@code providedClasses} in monospace {@code Consolas}. */
    public Region providedClassesRegion() {
        return providedClassesBox;
    }

    /** Whether an asynchronous package operation triggered from this view is currently running. */
    public boolean isBusy() {
        return busy;
    }

    private void configureInteractiveControls() {
        versionCombo.getStyleClass().addAll("waka-option-combo", "waka-package-version-combo");
        versionCombo.setAccessibleText(Strings.get("packages.detail.versionAccessible"));
        versionCombo.valueProperty().addListener((obs, oldVer, newVer) -> {
            if (syncingControls || currentPackage == null) {
                return;
            }
            updateDependencyPreview(currentPackage.name(), newVer);
            updateActionButtonsState();
        });

        installButton.getStyleClass().addAll(
                "waka-toolbar-button", "waka-toolbar-button-primary", "waka-package-install-btn");
        fixToControlHeight(installButton);
        installButton.setOnAction(event -> installPinnedVersion());

        loadToggleButton.getStyleClass().addAll("waka-toolbar-button", "waka-package-load-btn");
        fixToControlHeight(loadToggleButton);
        loadToggleButton.setOnAction(event -> toggleLoadStatus());

        uninstallButton.getStyleClass().addAll("waka-toolbar-button", "waka-package-uninstall-btn");
        fixToControlHeight(uninstallButton);
        uninstallButton.setOnAction(event -> uninstallCurrentPackage());

        errorLabel.getStyleClass().addAll("waka-caption", "waka-option-error");
        errorLabel.setWrapText(true);
        setErrorText("");
    }

    private VBox buildHeaderCard(PackageInfo pkg) {
        titleLabel.setText(pkg.name());
        titleLabel.getStyleClass().setAll("waka-subtitle", "waka-package-detail-title");
        HBox.setHgrow(titleLabel, Priority.ALWAYS);

        stateBadge.setText(PackagesSideView.stateLabel(pkg.state()));
        stateBadge.getStyleClass().setAll(
                "waka-caption",
                "waka-package-badge",
                PackagesSideView.stateBadgeStyleClass(pkg.state()));
        stateBadge.setMinWidth(Region.USE_PREF_SIZE);

        HBox topRow = new HBox(Geometry.SPACING * 2, titleLabel, stateBadge);
        topRow.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(Geometry.SPACING, topRow);
        if (!pkg.title().isBlank() && !pkg.title().equalsIgnoreCase(pkg.name())) {
            subtitleLabel.setText(pkg.title());
            subtitleLabel.getStyleClass().setAll("waka-body-small", "waka-package-detail-subtitle");
            subtitleLabel.setWrapText(true);
            card.getChildren().add(subtitleLabel);
        }
        card.getStyleClass().add("waka-package-detail-card");
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private VBox buildActionsCard(PackageInfo pkg) {
        Label versionLabel = new Label(Strings.get("packages.detail.versionPin"));
        versionLabel.getStyleClass().addAll("waka-caption", "waka-stat-key");

        List<String> versions = resolveSelectableVersions(pkg);
        syncingControls = true;
        try {
            versionCombo.setItems(FXCollections.observableArrayList(versions));
            String defaultSelection = resolveDefaultVersionSelection(pkg, versions);
            if (defaultSelection != null) {
                versionCombo.setValue(defaultSelection);
            } else {
                versionCombo.getSelectionModel().clearSelection();
            }
            versionCombo.setDisable(versions.isEmpty());
        } finally {
            syncingControls = false;
        }

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox row = new HBox(
                Geometry.SPACING * 2,
                versionLabel,
                versionCombo,
                spacer,
                installButton,
                loadToggleButton,
                uninstallButton);
        row.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(Geometry.SPACING * 2, row, errorLabel);
        card.getStyleClass().add("waka-package-detail-card");
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private VBox buildMetadataCard(PackageInfo pkg) {
        Label head = new Label(Strings.get("packages.detail.metadataTitle"));
        head.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        VBox card = new VBox(Geometry.SPACING * 2, head);
        card.getStyleClass().add("waka-package-detail-card");
        card.setMaxWidth(Double.MAX_VALUE);

        if (!pkg.description().isBlank()) {
            Label desc = new Label(pkg.description());
            desc.getStyleClass().addAll("waka-body-small", "waka-package-detail-desc");
            desc.setWrapText(true);
            card.getChildren().add(desc);
        }

        GridPane grid = new GridPane();
        grid.setHgap(Geometry.SPACING * 3);
        grid.setVgap(Geometry.SPACING);
        ColumnConstraints keyCol = new ColumnConstraints();
        keyCol.setMinWidth(96);
        ColumnConstraints valCol = new ColumnConstraints();
        valCol.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().setAll(keyCol, valCol);

        String unset = Strings.get("packages.detail.unset");
        addMetaRow(grid, 0, Strings.get("packages.detail.installedVersion"),
                valueOrFallback(pkg.installedVersion(), unset));
        addMetaRow(grid, 1, Strings.get("packages.detail.latestVersion"),
                valueOrFallback(pkg.latestVersion(), unset));
        addMetaRow(grid, 2, Strings.get("packages.detail.category"),
                valueOrFallback(pkg.category(), unset));
        addMetaRow(grid, 3, Strings.get("packages.detail.author"),
                valueOrFallback(pkg.author(), unset));
        addMetaRow(grid, 4, Strings.get("packages.detail.license"),
                valueOrFallback(pkg.license(), unset));

        card.getChildren().add(grid);
        return card;
    }

    private VBox buildDependencyPreviewCard() {
        Label head = new Label(Strings.get("packages.detail.previewTitle"));
        head.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        dependencyPreviewBox.getStyleClass().add("waka-package-preview-body");
        VBox card = new VBox(Geometry.SPACING * 2, head, dependencyPreviewBox);
        card.getStyleClass().add("waka-package-detail-card");
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private VBox buildProvidedClassesCard(PackageInfo pkg) {
        Label head = new Label(Strings.get("packages.detail.providedClasses"));
        head.getStyleClass().addAll("waka-panel-header", "waka-preprocess-section-head");

        providedClassesBox.getChildren().clear();
        providedClassesBox.getStyleClass().add("waka-package-classes-body");
        if (pkg.providedClasses().isEmpty()) {
            Label empty = new Label(Strings.get("packages.detail.noProvidedClasses"));
            empty.getStyleClass().addAll("waka-caption", "waka-package-muted");
            empty.setWrapText(true);
            providedClassesBox.getChildren().add(empty);
        } else {
            for (String fqcn : pkg.providedClasses()) {
                Label classLabel = new Label(fqcn);
                classLabel.getStyleClass().addAll("waka-mono", "waka-package-provided-class");
                classLabel.setWrapText(true);
                providedClassesBox.getChildren().add(classLabel);
            }
        }

        VBox card = new VBox(Geometry.SPACING * 2, head, providedClassesBox);
        card.getStyleClass().add("waka-package-detail-card");
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private void updateDependencyPreview(String packageName, String selectedVersion) {
        dependencyPreviewBox.getChildren().clear();
        try {
            String versionArg = selectedVersion == null ? "" : selectedVersion;
            DependencyPreview preview = packageService.previewInstall(packageName, versionArg);
            this.currentPreview = preview;
            renderPreview(preview);
        } catch (RuntimeException ex) {
            this.currentPreview = null;
            Label unavailable = new Label(Strings.get("packages.preview.unavailable"));
            unavailable.getStyleClass().addAll("waka-caption", "waka-package-muted");
            unavailable.setWrapText(true);
            dependencyPreviewBox.getChildren().add(unavailable);
        }
    }

    private void renderPreview(DependencyPreview preview) {
        boolean anyEntries = !preview.toInstall().isEmpty()
                || !preview.alreadySatisfied().isEmpty()
                || !preview.conflicts().isEmpty()
                || !preview.warnings().isEmpty();
        if (!anyEntries) {
            Label none = new Label(Strings.get("packages.preview.none"));
            none.getStyleClass().addAll("waka-caption", "waka-package-muted");
            none.setWrapText(true);
            dependencyPreviewBox.getChildren().add(none);
            return;
        }

        if (!preview.toInstall().isEmpty()) {
            addPreviewGroup(Strings.get("packages.preview.toInstall"), preview.toInstall(),
                    "waka-package-preview-install");
        }
        if (!preview.alreadySatisfied().isEmpty()) {
            addPreviewGroup(Strings.get("packages.preview.alreadySatisfied"), preview.alreadySatisfied(),
                    "waka-package-preview-satisfied");
        }
        if (!preview.conflicts().isEmpty()) {
            addPreviewMessages(Strings.get("packages.preview.conflicts"), preview.conflicts(),
                    "waka-package-preview-conflict");
        }
        if (!preview.warnings().isEmpty()) {
            addPreviewMessages(Strings.get("packages.preview.warnings"), preview.warnings(),
                    "waka-package-preview-warning");
        }
    }

    private void addPreviewGroup(
            String headingText, List<PackageDependency> deps, String itemStyleClass) {
        Label heading = new Label(headingText);
        heading.getStyleClass().addAll("waka-caption", "waka-package-preview-heading");
        dependencyPreviewBox.getChildren().add(heading);

        for (PackageDependency dep : deps) {
            String text = dep.note().isBlank()
                    ? Strings.format("packages.preview.depItem", dep.packageName(), dep.versionConstraint())
                    : Strings.format("packages.preview.depItemWithNote",
                            dep.packageName(), dep.versionConstraint(), dep.note());
            Label line = new Label(text.trim());
            line.getStyleClass().addAll("waka-mono", itemStyleClass);
            line.setWrapText(true);
            dependencyPreviewBox.getChildren().add(line);
        }
    }

    private void addPreviewMessages(
            String headingText, List<String> messages, String itemStyleClass) {
        Label heading = new Label(headingText);
        heading.getStyleClass().addAll("waka-caption", "waka-package-preview-heading");
        dependencyPreviewBox.getChildren().add(heading);

        for (String message : messages) {
            Label line = new Label(message);
            line.getStyleClass().addAll("waka-caption", itemStyleClass);
            line.setWrapText(true);
            dependencyPreviewBox.getChildren().add(line);
        }
    }

    private void installPinnedVersion() {
        PackageInfo pkg = currentPackage;
        if (pkg == null || busy) {
            return;
        }
        String selectedVersion = versionCombo.getValue();
        String versionArg = selectedVersion == null ? "" : selectedVersion.trim();

        setErrorText("");
        setBusy(true);
        publishStatus(Strings.format("packages.status.installing", pkg.name()));

        packageService.installFromRepository(pkg.name(), versionArg).whenComplete((installed, error) ->
                Platform.runLater(() -> {
                    setBusy(false);
                    if (error != null) {
                        setErrorText(cleanMessage(unwrap(error)));
                        publishStatus(Strings.get("statusBar.failed"));
                        return;
                    }
                    localArchivePackages.remove(installed.name());
                    publishStatus(Strings.get("statusBar.ready"));
                    if (currentPackage == null || installed.name().equals(currentPackage.name())) {
                        showPackage(installed);
                    }
                    notifyPackageChanged(installed);
                }));
    }

    private void toggleLoadStatus() {
        PackageInfo pkg = currentPackage;
        if (pkg == null || pkg.state() == PackageState.AVAILABLE || busy) {
            return;
        }
        boolean targetLoad = pkg.state() == PackageState.INSTALLED_NOT_LOADED;

        setErrorText("");
        setBusy(true);
        publishStatus(Strings.format("packages.status.updatingLoad", pkg.name()));

        packageService.setPackageLoaded(pkg.name(), targetLoad).whenComplete((updated, error) ->
                Platform.runLater(() -> {
                    setBusy(false);
                    if (error != null) {
                        setErrorText(cleanMessage(unwrap(error)));
                        publishStatus(Strings.get("statusBar.failed"));
                        return;
                    }
                    publishStatus(Strings.get("statusBar.ready"));
                    if (currentPackage == null || updated.name().equals(currentPackage.name())) {
                        showPackage(updated);
                    }
                    notifyPackageChanged(updated);
                    if (!targetLoad && onShowUndoToast != null) {
                        onShowUndoToast.accept(
                                Strings.format("toast.packageUnloaded", updated.name()),
                                () -> undoUnloadPackage(updated.name()));
                    }
                }));
    }

    private void uninstallCurrentPackage() {
        PackageInfo pkg = currentPackage;
        if (pkg == null || pkg.state() == PackageState.AVAILABLE || busy) {
            return;
        }
        String pkgName = pkg.name();
        String previousVersion = pkg.installedVersion();
        boolean wasLoaded = pkg.state() == PackageState.INSTALLED_LOADED;
        boolean wasLocalArchive = localArchivePackages.contains(pkgName);
        Path pkgDir = packageService.environmentInfo().packagesDir().resolve(pkgName);
        Path backupZip = createBackupArchiveQuietly(pkgDir);

        setErrorText("");
        setBusy(true);
        publishStatus(Strings.format("packages.status.uninstalling", pkgName));

        packageService.uninstallPackage(pkgName).whenComplete((ignored, error) ->
                Platform.runLater(() -> {
                    setBusy(false);
                    if (error != null) {
                        setErrorText(cleanMessage(unwrap(error)));
                        publishStatus(Strings.get("statusBar.failed"));
                        return;
                    }
                    publishStatus(Strings.get("statusBar.ready"));
                    PackageInfo refreshed = packageService.findPackage(pkgName).orElse(null);
                    if (currentPackage == null || pkgName.equals(currentPackage.name())) {
                        showPackage(refreshed);
                    }
                    notifyPackageChanged(refreshed);
                    if (onShowUndoToast != null) {
                        onShowUndoToast.accept(
                                Strings.format("toast.packageUninstalled", pkgName),
                                () -> undoUninstallPackage(
                                        pkgName, previousVersion, wasLoaded, wasLocalArchive, backupZip));
                    }
                }));
    }

    private void undoUnloadPackage(String pkgName) {
        setErrorText("");
        setBusy(true);
        publishStatus(Strings.format("packages.status.updatingLoad", pkgName));
        packageService.setPackageLoaded(pkgName, true).whenComplete((reloaded, error) ->
                Platform.runLater(() -> {
                    setBusy(false);
                    if (error != null) {
                        setErrorText(cleanMessage(unwrap(error)));
                        publishStatus(Strings.get("statusBar.failed"));
                        return;
                    }
                    publishStatus(Strings.get("statusBar.ready"));
                    if (currentPackage == null || pkgName.equals(currentPackage.name())) {
                        showPackage(reloaded);
                    }
                    notifyPackageChanged(reloaded);
                }));
    }

    private void undoUninstallPackage(
            String pkgName,
            String previousVersion,
            boolean wasLoaded,
            boolean wasLocalArchive,
            Path backupZip) {
        setErrorText("");
        setBusy(true);
        publishStatus(Strings.format("packages.status.installing", pkgName));

        CompletableFuture<PackageInfo> restoreFuture;
        if (wasLocalArchive && backupZip != null && Files.isRegularFile(backupZip)) {
            restoreFuture = packageService.installFromArchive(backupZip);
        } else {
            restoreFuture = packageService.installFromRepository(pkgName, previousVersion)
                    .exceptionallyCompose(err -> {
                        if (backupZip != null && Files.isRegularFile(backupZip)) {
                            return packageService.installFromArchive(backupZip);
                        }
                        return CompletableFuture.failedFuture(err);
                    });
        }

        CompletableFuture<PackageInfo> finalFuture = restoreFuture.thenCompose(restored ->
                !wasLoaded
                        ? packageService.setPackageLoaded(restored.name(), false)
                        : CompletableFuture.completedFuture(restored));

        finalFuture.whenComplete((restored, error) ->
                Platform.runLater(() -> {
                    setBusy(false);
                    if (error != null) {
                        setErrorText(cleanMessage(unwrap(error)));
                        publishStatus(Strings.get("statusBar.failed"));
                        return;
                    }
                    if (wasLocalArchive) {
                        localArchivePackages.add(pkgName);
                    }
                    publishStatus(Strings.get("statusBar.ready"));
                    if (currentPackage == null || pkgName.equals(currentPackage.name())) {
                        showPackage(restored);
                    }
                    notifyPackageChanged(restored);
                }));
    }

    private void updateActionButtonsState() {
        PackageInfo pkg = currentPackage;
        if (pkg == null) {
            installButton.setDisable(true);
            loadToggleButton.setVisible(false);
            loadToggleButton.setManaged(false);
            uninstallButton.setVisible(false);
            uninstallButton.setManaged(false);
            return;
        }

        boolean installed = pkg.state() != PackageState.AVAILABLE;
        String selectedVersion = versionCombo.getValue();
        boolean sameAsInstalled = installed
                && selectedVersion != null
                && !selectedVersion.isBlank()
                && selectedVersion.equals(pkg.installedVersion());
        boolean hasConflict = currentPreview != null && !currentPreview.conflicts().isEmpty();

        installButton.setDisable(busy || sameAsInstalled || hasConflict || selectedVersion == null);

        loadToggleButton.setVisible(installed);
        loadToggleButton.setManaged(installed);
        loadToggleButton.setText(pkg.state() == PackageState.INSTALLED_LOADED
                ? Strings.get("packages.action.unload")
                : Strings.get("packages.action.load"));
        loadToggleButton.setDisable(busy || !installed);

        uninstallButton.setVisible(installed);
        uninstallButton.setManaged(installed);
        uninstallButton.setDisable(busy || !installed);
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        updateActionButtonsState();
    }

    private void setErrorText(String message) {
        boolean hasError = message != null && !message.isBlank();
        errorLabel.setText(hasError ? message : "");
        errorLabel.setVisible(hasError);
        errorLabel.setManaged(hasError);
    }

    private void notifyPackageChanged(PackageInfo pkg) {
        if (onPackageChanged != null) {
            onPackageChanged.accept(pkg);
        }
    }

    private void publishStatus(String text) {
        if (onStatusMessage != null && text != null) {
            onStatusMessage.accept(text);
        }
    }

    private Path createBackupArchiveQuietly(Path packageDir) {
        if (packageDir == null || !Files.isDirectory(packageDir)) {
            return null;
        }
        try {
            Path tempZip = Files.createTempFile("waka-pkg-undo-", ".zip");
            tempZip.toFile().deleteOnExit();
            try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(tempZip));
                 Stream<Path> files = Files.walk(packageDir)) {
                for (Path path : files.filter(Files::isRegularFile).sorted().toList()) {
                    String entryName = packageDir.relativize(path).toString().replace('\\', '/');
                    zos.putNextEntry(new ZipEntry(entryName));
                    Files.copy(path, zos);
                    zos.closeEntry();
                }
            }
            tempBackupArchives.add(tempZip);
            return tempZip;
        } catch (IOException ex) {
            return null;
        }
    }

    private static List<String> resolveSelectableVersions(PackageInfo pkg) {
        Set<String> versions = new LinkedHashSet<>(pkg.availableVersions());
        if (!pkg.installedVersion().isBlank()) {
            versions.add(pkg.installedVersion());
        }
        if (!pkg.latestVersion().isBlank()) {
            versions.add(pkg.latestVersion());
        }
        return List.copyOf(versions);
    }

    private static String resolveDefaultVersionSelection(PackageInfo pkg, List<String> versions) {
        if (versions.isEmpty()) {
            return null;
        }
        if (!pkg.installedVersion().isBlank() && versions.contains(pkg.installedVersion())) {
            return pkg.installedVersion();
        }
        if (!pkg.latestVersion().isBlank() && versions.contains(pkg.latestVersion())) {
            return pkg.latestVersion();
        }
        return versions.getFirst();
    }

    private static void addMetaRow(GridPane grid, int row, String keyText, String valueText) {
        Label key = new Label(keyText);
        key.getStyleClass().addAll("waka-caption", "waka-stat-key");

        Label value = new Label(valueText);
        value.getStyleClass().addAll("waka-body-small", "waka-stat-value");
        value.setWrapText(true);

        grid.add(key, 0, row);
        grid.add(value, 1, row);
    }

    private static String valueOrFallback(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value;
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
