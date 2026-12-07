package waka.core.packages;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import weka.core.WekaPackageClassLoaderManager;
import weka.core.WekaPackageManager;
import weka.core.packageManagement.Dependency;
import weka.core.packageManagement.Package;
import weka.core.packageManagement.PackageConstraint;

import waka.core.WakaPaths;
import waka.core.options.OptionCatalog;

/**
 * Default {@link PackageService} backed by Weka's {@link WekaPackageManager} and
 * {@link WekaPackageClassLoaderManager}.
 *
 * <p>All Weka package operations are serialized under a shared lock, routed through
 * {@code loadPackages(false, false, false)} so Swing/AWT is never booted, and bridged into
 * {@link OptionCatalog} and {@link PackageLogSink}.
 */
public final class WekaPackageService implements PackageService {

    static {
        URLConnection.setDefaultUseCaches("jar", false);
    }

    private static final Object WEKA_PKG_LOCK = new Object();
    private static final Map<Path, AtomicInteger> OPEN_SERVICES_BY_HOME = new ConcurrentHashMap<>();

    private final Path wekaHome;
    private final Path packagesDir;
    private final Path repCacheDir;
    private final Path propertiesDir;
    private final boolean offlineMode;
    private final boolean isolatedOverride;
    private final String previousWekaHomeProp;
    private final String previousWekaOfflineProp;

    private final ExecutorService executor;
    private final CopyOnWriteArrayList<Consumer<PackageEvent>> eventListeners =
            new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<PackageLogSink> logSinks = new CopyOnWriteArrayList<>();
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private volatile Thread executorThread;
    private volatile Map<String, List<String>> providedClassesByPackage = Map.of();

    /** Creates a service targeting the effective {@link WakaPaths#wekaHome()} environment. */
    public WekaPackageService() {
        this(null, WakaPaths.isOfflineMode(), false);
    }

    /**
     * Creates a service pinned to {@code wekaHomeOverride} and {@code offlineMode} (primarily for
     * isolated offline tests).
     */
    public WekaPackageService(Path wekaHomeOverride, boolean offlineMode) {
        this(wekaHomeOverride, offlineMode, true);
    }

    private WekaPackageService(
            Path wekaHomeOverride, boolean offlineMode, boolean isolatedOverride) {
        Path resolved = wekaHomeOverride != null
                ? wekaHomeOverride.toAbsolutePath().normalize()
                : WakaPaths.applyWekaHomeSystemProperty();
        this.wekaHome = resolved;
        this.packagesDir = resolved.resolve("packages");
        this.repCacheDir = resolved.resolve("repCache");
        this.propertiesDir = resolved.resolve("props");
        this.offlineMode = offlineMode;
        this.isolatedOverride = isolatedOverride;
        this.previousWekaHomeProp = isolatedOverride ? System.getProperty("WEKA_HOME") : null;
        this.previousWekaOfflineProp =
                isolatedOverride ? System.getProperty("weka.packageManager.offline") : null;

        OPEN_SERVICES_BY_HOME
                .computeIfAbsent(this.wekaHome, ignored -> new AtomicInteger(0))
                .incrementAndGet();

        this.executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread t = new Thread(runnable, "waka-packages");
            t.setDaemon(true);
            this.executorThread = t;
            return t;
        });
    }

    @Override
    public CompletableFuture<Void> loadInstalledPackages() {
        ensureOpen();
        return CompletableFuture.runAsync(() -> {
            ensureTaskActive();
            synchronized (WEKA_PKG_LOCK) {
                ensureTaskActive();
                ensureEnvironmentLocked();
                dispatchLog("[Waka] Loading installed Weka packages from " + wekaHome);
                try {
                    WekaPackageBridge.prepareForLoadPackages();
                    WekaPackageBridge.runWithCapturedLogs(this::dispatchLog, logStream -> {
                        WekaPackageManager.loadPackages(false, false, false);
                        ensureTaskActive();
                        ensureStartupPackagesLoadedLocked(logStream);
                        return null;
                    });
                    ensureTaskActive();
                    refreshSchemesLocked();
                } catch (CancellationException ex) {
                    throw ex;
                } catch (Exception ex) {
                    throw wrapFailure("Failed to load installed Weka packages", ex);
                }
            }
            emitEvent(new PackageEvent(
                    PackageEvent.Kind.LOADED,
                    "",
                    "",
                    Instant.now(),
                    "Loaded installed packages from " + wekaHome));
        }, executor);
    }

    @Override
    public PackageEnvironmentInfo environmentInfo() {
        Map<String, String> props = new LinkedHashMap<>();
        Path propsFile = propertiesDir.resolve("PackageManager.props");
        if (Files.isRegularFile(propsFile)) {
            Properties loaded = new Properties();
            try (InputStream in = new BufferedInputStream(Files.newInputStream(propsFile))) {
                loaded.load(in);
                for (String key : loaded.stringPropertyNames()) {
                    props.put(key, loaded.getProperty(key, ""));
                }
            } catch (IOException ignored) {
                // Keep effective baseline properties even if PackageManager.props is unreadable.
            }
        }
        props.put("WEKA_HOME", wekaHome.toString());
        props.put(WakaPaths.WEKA_HOME_PROPERTY, nonNull(System.getProperty(WakaPaths.WEKA_HOME_PROPERTY)));
        props.put(WakaPaths.OFFLINE_PROPERTY, Boolean.toString(offlineMode));
        props.put("weka.packageManager.offline", Boolean.toString(offlineMode));
        props.put("weka.packagesDir", packagesDir.toString());
        props.put("weka.repCacheDir", repCacheDir.toString());
        props.put("weka.propertiesDir", propertiesDir.toString());

        return new PackageEnvironmentInfo(
                wekaHome, packagesDir, repCacheDir, propertiesDir, offlineMode, props);
    }

    @Override
    public List<PackageInfo> listPackages() {
        ensureOpen();
        synchronized (WEKA_PKG_LOCK) {
            ensureEnvironmentLocked();
            return listPackagesLocked();
        }
    }

    @Override
    public Optional<PackageInfo> findPackage(String name) {
        Objects.requireNonNull(name, "name");
        String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }
        ensureOpen();
        synchronized (WEKA_PKG_LOCK) {
            ensureEnvironmentLocked();
            return listPackagesLocked().stream()
                    .filter(pkg -> pkg.name().equals(trimmed))
                    .findFirst();
        }
    }

    @Override
    public DependencyPreview previewInstall(String name, String version) {
        Objects.requireNonNull(name, "name");
        String trimmedName = name.trim();
        if (trimmedName.isEmpty()) {
            throw new IllegalArgumentException("Package name must not be blank");
        }
        String requestedVersion = version == null ? "" : version.trim();
        ensureOpen();
        synchronized (WEKA_PKG_LOCK) {
            ensureEnvironmentLocked();
            Package targetPkg = resolveTargetPackageLocked(trimmedName, requestedVersion);
            String resolvedVersion = requestedVersion.isEmpty()
                    ? meta(targetPkg, WekaPackageManager.VERSION_KEY)
                    : requestedVersion;
            return buildPreviewLocked(trimmedName, targetPkg, resolvedVersion);
        }
    }

    @Override
    public CompletableFuture<PackageInfo> installFromRepository(String name, String version) {
        Objects.requireNonNull(name, "name");
        String trimmedName = name.trim();
        if (trimmedName.isEmpty()) {
            throw new IllegalArgumentException("Package name must not be blank");
        }
        String requestedVersion = version == null ? "" : version.trim();
        ensureOpen();

        return CompletableFuture.supplyAsync(() -> {
            ensureTaskActive();
            PackageInfo result;
            synchronized (WEKA_PKG_LOCK) {
                ensureTaskActive();
                ensureEnvironmentLocked();
                if (offlineMode && !WekaPackageBridge.hasLocalRepCache(repCacheDir)) {
                    throw new IllegalStateException(
                            "Offline mode is active and no local repository cache exists at "
                                    + repCacheDir);
                }

                try {
                    Package targetPkg = resolveRepositoryPackageLocked(trimmedName, requestedVersion);
                    String resolvedVersion = requestedVersion.isEmpty()
                            ? meta(targetPkg, WekaPackageManager.VERSION_KEY)
                            : requestedVersion;

                    DependencyPreview preview =
                            buildPreviewLocked(trimmedName, targetPkg, resolvedVersion);
                    if (!preview.conflicts().isEmpty()) {
                        throw new IllegalStateException(
                                "Package dependency conflict for "
                                        + trimmedName
                                        + ": "
                                        + String.join("; ", preview.conflicts()));
                    }

                    List<Package> missingRepoPackages = resolveMissingRepositoryPackagesLocked(targetPkg);
                    if (offlineMode) {
                        verifyAllLocalFileUrls(targetPkg, missingRepoPackages);
                    }

                    Set<String> packagesToPrepare = new LinkedHashSet<>();
                    for (Package depPkg : missingRepoPackages) {
                        packagesToPrepare.add(depPkg.getName());
                    }
                    packagesToPrepare.add(trimmedName);

                    Set<String> classesToInvalidate = new LinkedHashSet<>();
                    for (String pkgName : packagesToPrepare) {
                        classesToInvalidate.addAll(providedClassesByPackage.getOrDefault(pkgName, List.of()));
                        WekaPackageBridge.unloadSinglePackage(pkgName, this::dispatchLog);
                        WekaPackageBridge.removeFromDoNotLoadListIfPresent(pkgName);
                    }

                    dispatchLog("[Waka] Installing " + trimmedName + " " + resolvedVersion + " from repository");
                    WekaPackageBridge.runWithCapturedLogs(this::dispatchLog, logStream -> {
                        boolean installedOk = false;
                        try {
                            installedOk = WekaPackageManager.installPackageFromRepository(
                                    trimmedName, resolvedVersion, logStream);
                        } catch (Exception ex) {
                            if (!offlineMode) {
                                throw ex;
                            }
                            logStream.println("[Waka] Direct repo install fallback for local cache: " + ex.getMessage());
                        }

                        Package installedCheck = WekaPackageManager.getInstalledPackageInfo(trimmedName);
                        boolean versionMatches = installedCheck != null
                                && (resolvedVersion.isEmpty()
                                        || resolvedVersion.equals(meta(installedCheck, WekaPackageManager.VERSION_KEY)));
                        boolean depsInstalled = arePackagesInstalledLocked(missingRepoPackages);

                        if (!installedOk || !versionMatches || !depsInstalled) {
                            List<Package> batch = new ArrayList<>(missingRepoPackages);
                            batch.add(targetPkg);
                            WekaPackageManager.getUnderlyingPackageManager()
                                    .installPackages(batch, logStream);
                        }

                        for (String pkgName : packagesToPrepare) {
                            Package installedPkg = WekaPackageManager.getInstalledPackageInfo(pkgName);
                            if (installedPkg != null) {
                                WekaPackageBridge.loadSinglePackageIntoClassLoader(
                                        installedPkg, packagesDir.resolve(pkgName), logStream);
                            }
                        }
                        return null;
                    });

                    OptionCatalog.invalidateCache(classesToInvalidate);
                    refreshSchemesLocked();
                    result = findPackageLocked(trimmedName).orElseThrow(() -> new IllegalStateException(
                            "Package '" + trimmedName + "' did not appear as installed after installation"));
                } catch (Exception ex) {
                    throw wrapFailure(
                            "Failed to install package '" + trimmedName + "' from repository", ex);
                }
            }
            emitEvent(new PackageEvent(
                    PackageEvent.Kind.INSTALLED,
                    result.name(),
                    result.installedVersion(),
                    Instant.now(),
                    "Installed " + result.name() + " " + result.installedVersion()));
            return result;
        }, executor);
    }

    @Override
    public CompletableFuture<PackageInfo> installFromArchive(Path zipFile) {
        Objects.requireNonNull(zipFile, "zipFile");
        Path normalizedZip = zipFile.toAbsolutePath().normalize();
        ensureOpen();

        return CompletableFuture.supplyAsync(() -> {
            ensureTaskActive();
            PackageInfo result;
            synchronized (WEKA_PKG_LOCK) {
                ensureTaskActive();
                ensureEnvironmentLocked();
                if (!Files.isRegularFile(normalizedZip)) {
                    throw new IllegalArgumentException("Package archive does not exist: " + normalizedZip);
                }

                try {
                    Package archiveInfo = WekaPackageManager.getPackageArchiveInfo(normalizedZip.toString());
                    String archivePkgName = archiveInfo != null ? nonNull(archiveInfo.getName()).trim() : "";
                    if (!archivePkgName.isEmpty()) {
                        Set<String> prevClasses = new LinkedHashSet<>(
                                providedClassesByPackage.getOrDefault(archivePkgName, List.of()));
                        WekaPackageBridge.unloadSinglePackage(archivePkgName, this::dispatchLog);
                        WekaPackageBridge.removeFromDoNotLoadListIfPresent(archivePkgName);
                        OptionCatalog.invalidateCache(prevClasses);
                    }

                    dispatchLog("[Waka] Installing package archive " + normalizedZip.getFileName());
                    String installedName = WekaPackageBridge.runWithCapturedLogs(
                            this::dispatchLog,
                            logStream -> {
                                String name = WekaPackageManager.installPackageFromArchive(
                                        normalizedZip.toString(), logStream);
                                String resolvedName = (name == null || name.isBlank())
                                        ? archivePkgName
                                        : name.trim();
                                Package installedPkg =
                                        WekaPackageManager.getInstalledPackageInfo(resolvedName);
                                if (installedPkg != null) {
                                    WekaPackageBridge.loadSinglePackageIntoClassLoader(
                                            installedPkg, packagesDir.resolve(resolvedName), logStream);
                                }
                                return resolvedName;
                            });

                    String finalName = (installedName == null || installedName.isBlank())
                            ? archivePkgName
                            : installedName.trim();
                    refreshSchemesLocked();
                    result = findPackageLocked(finalName).orElseThrow(() -> new IllegalStateException(
                            "Package '" + finalName + "' did not appear as installed after archive install"));
                } catch (Exception ex) {
                    throw wrapFailure("Failed to install package archive " + normalizedZip, ex);
                }
            }
            emitEvent(new PackageEvent(
                    PackageEvent.Kind.INSTALLED,
                    result.name(),
                    result.installedVersion(),
                    Instant.now(),
                    "Installed " + result.name() + " " + result.installedVersion() + " from archive"));
            return result;
        }, executor);
    }

    @Override
    public CompletableFuture<Void> uninstallPackage(String name) {
        Objects.requireNonNull(name, "name");
        String trimmedName = name.trim();
        if (trimmedName.isEmpty()) {
            throw new IllegalArgumentException("Package name must not be blank");
        }
        ensureOpen();

        return CompletableFuture.runAsync(() -> {
            ensureTaskActive();
            String previousVersion;
            synchronized (WEKA_PKG_LOCK) {
                ensureTaskActive();
                ensureEnvironmentLocked();
                try {
                    Package installed = WekaPackageManager.getInstalledPackageInfo(trimmedName);
                    if (installed == null) {
                        throw new IllegalArgumentException("Package is not installed: " + trimmedName);
                    }
                    previousVersion = meta(installed, WekaPackageManager.VERSION_KEY);
                    Set<String> oldClasses = new LinkedHashSet<>(
                            providedClassesByPackage.getOrDefault(trimmedName, List.of()));

                    try {
                        WekaPackageBridge.removeFromDoNotLoadListIfPresent(trimmedName);
                        WekaPackageBridge.unloadSinglePackage(trimmedName, this::dispatchLog);

                        dispatchLog("[Waka] Uninstalling package " + trimmedName);
                        WekaPackageBridge.runWithCapturedLogs(this::dispatchLog, logStream -> {
                            WekaPackageManager.uninstallPackage(trimmedName, true, logStream);
                            return null;
                        });

                        Path remainingDir = packagesDir.resolve(trimmedName);
                        if (Files.exists(remainingDir)) {
                            WekaPackageBridge.deleteDirectoryOrThrow(remainingDir);
                        }
                    } finally {
                        OptionCatalog.invalidateCache(oldClasses);
                        refreshSchemesLocked();
                    }
                } catch (Exception ex) {
                    throw wrapFailure("Failed to uninstall package '" + trimmedName + "'", ex);
                }
            }
            emitEvent(new PackageEvent(
                    PackageEvent.Kind.UNINSTALLED,
                    trimmedName,
                    previousVersion,
                    Instant.now(),
                    "Uninstalled " + trimmedName));
        }, executor);
    }

    @Override
    public CompletableFuture<PackageInfo> setPackageLoaded(String name, boolean load) {
        Objects.requireNonNull(name, "name");
        String trimmedName = name.trim();
        if (trimmedName.isEmpty()) {
            throw new IllegalArgumentException("Package name must not be blank");
        }
        ensureOpen();

        return CompletableFuture.supplyAsync(() -> {
            ensureTaskActive();
            PackageInfo result;
            synchronized (WEKA_PKG_LOCK) {
                ensureTaskActive();
                ensureEnvironmentLocked();
                try {
                    Package installed = WekaPackageManager.getInstalledPackageInfo(trimmedName);
                    if (installed == null) {
                        throw new IllegalArgumentException("Package is not installed: " + trimmedName);
                    }
                    Set<String> affectedClasses = new LinkedHashSet<>(
                            providedClassesByPackage.getOrDefault(trimmedName, List.of()));
                    boolean inDoNotLoad =
                            WekaPackageBridge.currentDoNotLoadList().contains(trimmedName);

                    if (load) {
                        if (inDoNotLoad) {
                            WekaPackageManager.toggleLoadStatus(List.of(trimmedName));
                        }
                        dispatchLog("[Waka] Loading package " + trimmedName);
                        WekaPackageBridge.runWithCapturedLogs(this::dispatchLog, logStream -> {
                            WekaPackageBridge.loadSinglePackageIntoClassLoader(
                                    installed, packagesDir.resolve(trimmedName), logStream);
                            return null;
                        });
                    } else {
                        if (!inDoNotLoad) {
                            WekaPackageManager.toggleLoadStatus(List.of(trimmedName));
                        }
                        dispatchLog("[Waka] Unloading package " + trimmedName);
                        WekaPackageBridge.unloadSinglePackage(trimmedName, this::dispatchLog);
                    }

                    OptionCatalog.invalidateCache(affectedClasses);
                    refreshSchemesLocked();
                    result = findPackageLocked(trimmedName).orElseThrow(() -> new IllegalStateException(
                            "Package '" + trimmedName + "' disappeared after load status update"));
                } catch (Exception ex) {
                    throw wrapFailure(
                            "Failed to " + (load ? "load" : "unload") + " package '" + trimmedName + "'",
                            ex);
                }
            }
            emitEvent(new PackageEvent(
                    PackageEvent.Kind.LOAD_STATUS_CHANGED,
                    result.name(),
                    result.installedVersion(),
                    Instant.now(),
                    (load ? "Loaded " : "Unloaded ") + result.name()));
            return result;
        }, executor);
    }

    @Override
    public CompletableFuture<Void> refreshRepositoryCache() {
        ensureOpen();
        return CompletableFuture.runAsync(() -> {
            ensureTaskActive();
            synchronized (WEKA_PKG_LOCK) {
                ensureTaskActive();
                ensureEnvironmentLocked();
                if (offlineMode) {
                    dispatchLog("[Waka] Offline mode enabled; skipping remote repository cache refresh");
                } else {
                    dispatchLog("[Waka] Refreshing Weka package repository cache");
                    try {
                        Exception error = WekaPackageBridge.runWithCapturedLogs(
                                this::dispatchLog,
                                logStream -> WekaPackageManager.refreshCache(logStream));
                        if (error != null) {
                            throw error;
                        }
                        ensureEnvironmentLocked();
                    } catch (Exception ex) {
                        throw wrapFailure("Failed to refresh Weka repository cache", ex);
                    }
                }
            }
            emitEvent(new PackageEvent(
                    PackageEvent.Kind.CACHE_REFRESHED,
                    "",
                    "",
                    Instant.now(),
                    offlineMode
                            ? "Offline repository cache verified"
                            : "Repository cache refreshed"));
        }, executor);
    }

    @Override
    public AutoCloseable addEventListener(Consumer<PackageEvent> listener) {
        Objects.requireNonNull(listener, "listener");
        eventListeners.add(listener);
        return () -> eventListeners.remove(listener);
    }

    @Override
    public AutoCloseable addLogSink(PackageLogSink sink) {
        Objects.requireNonNull(sink, "sink");
        logSinks.add(sink);
        return () -> logSinks.remove(sink);
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        executor.shutdownNow();
        eventListeners.clear();
        logSinks.clear();

        if (Thread.currentThread() != executorThread) {
            boolean interrupted = false;
            try {
                executor.awaitTermination(5L, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                interrupted = true;
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }

        AtomicInteger count = OPEN_SERVICES_BY_HOME.get(wekaHome);
        boolean lastForHome = count != null && count.decrementAndGet() <= 0;
        if (lastForHome) {
            OPEN_SERVICES_BY_HOME.remove(wekaHome, count);
            synchronized (WEKA_PKG_LOCK) {
                WekaPackageBridge.releaseActiveEnvironment(wekaHome, this::dispatchLog);
                if (isolatedOverride) {
                    WekaPackageBridge.finalizeLeakedWekaHandlesForTestCleanup();
                    restoreSystemProperty("WEKA_HOME", previousWekaHomeProp);
                    restoreSystemProperty("weka.packageManager.offline", previousWekaOfflineProp);
                }
            }
        }
    }

    private void ensureOpen() {
        if (closed.get()) {
            throw new IllegalStateException("WekaPackageService has been closed");
        }
    }

    private void ensureTaskActive() {
        if (closed.get() || Thread.currentThread().isInterrupted()) {
            throw new CancellationException("WekaPackageService has been closed");
        }
    }

    private void ensureEnvironmentLocked() {
        ensureOpen();
        try {
            WekaPackageBridge.ensureEnvironment(
                    wekaHome, packagesDir, repCacheDir, propertiesDir, offlineMode, this::dispatchLog);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to initialize WEKA_HOME at " + wekaHome, ex);
        }
    }

    private void ensureStartupPackagesLoadedLocked(PrintStream logStream) throws Exception {
        Set<String> doNotLoad = WekaPackageBridge.currentDoNotLoadList();
        WekaPackageClassLoaderManager clManager =
                WekaPackageClassLoaderManager.getWekaPackageClassLoaderManager();
        for (Package pkg : WekaPackageManager.getInstalledPackages()) {
            ensureTaskActive();
            if (pkg == null || pkg.getName() == null) {
                continue;
            }
            String pkgName = pkg.getName().trim();
            if (doNotLoad.contains(pkgName)) {
                continue;
            }
            if (clManager.getPackageClassLoader(pkgName) == null) {
                try {
                    WekaPackageBridge.loadSinglePackageIntoClassLoader(
                            pkg, packagesDir.resolve(pkgName), logStream);
                } catch (Exception ex) {
                    logStream.println(
                            "[Waka] Could not load package '" + pkgName + "': " + ex.getMessage());
                }
            }
        }
    }

    private void refreshSchemesLocked() {
        try {
            List<Package> installed = WekaPackageManager.getInstalledPackages();
            providedClassesByPackage = WekaPackageBridge.scanLoadedPackageSchemes(packagesDir, installed);
        } catch (Exception ex) {
            dispatchLog("[Waka] Warning: failed scanning package schemes: " + ex.getMessage());
        }
    }

    private List<PackageInfo> listPackagesLocked() {
        Map<String, Package> installedByName = new LinkedHashMap<>();
        try {
            for (Package pkg : WekaPackageManager.getInstalledPackages()) {
                if (pkg != null && pkg.getName() != null && !pkg.getName().isBlank()) {
                    installedByName.put(pkg.getName().trim(), pkg);
                }
            }
        } catch (Exception ex) {
            throw wrapFailure("Failed to list installed Weka packages", ex);
        }

        boolean hasCache = WekaPackageBridge.hasLocalRepCache(repCacheDir);
        Map<String, Package> repoByName = new LinkedHashMap<>();
        if (hasCache) {
            try {
                for (Package pkg : WekaPackageManager.getAllPackages()) {
                    if (pkg != null && pkg.getName() != null && !pkg.getName().isBlank()) {
                        repoByName.put(pkg.getName().trim(), pkg);
                    }
                }
            } catch (Exception ex) {
                dispatchLog("[Waka] Warning: failed reading repository cache: " + ex.getMessage());
            }
        }

        Set<String> allNames = new LinkedHashSet<>(installedByName.keySet());
        allNames.addAll(repoByName.keySet());
        List<String> sortedNames = new ArrayList<>(allNames);
        sortedNames.sort(String.CASE_INSENSITIVE_ORDER);

        Set<String> doNotLoad = WekaPackageBridge.currentDoNotLoadList();
        WekaPackageClassLoaderManager clManager =
                WekaPackageClassLoaderManager.getWekaPackageClassLoaderManager();

        List<PackageInfo> result = new ArrayList<>(sortedNames.size());
        for (String pkgName : sortedNames) {
            Package installedPkg = installedByName.get(pkgName);
            Package repoPkg = repoByName.get(pkgName);
            result.add(toPackageInfo(
                    pkgName, installedPkg, repoPkg, installedByName, doNotLoad, clManager, hasCache));
        }
        return List.copyOf(result);
    }

    private Optional<PackageInfo> findPackageLocked(String pkgName) {
        return listPackagesLocked().stream()
                .filter(p -> p.name().equals(pkgName))
                .findFirst();
    }

    private PackageInfo toPackageInfo(
            String pkgName,
            Package installedPkg,
            Package repoPkg,
            Map<String, Package> installedByName,
            Set<String> doNotLoad,
            WekaPackageClassLoaderManager clManager,
            boolean hasCache) {
        Package primary = installedPkg != null ? installedPkg : repoPkg;

        String title = meta(primary, "Title");
        if (title.isEmpty()) {
            title = pkgName;
        }
        String category = meta(primary, "Category");
        String author = meta(primary, "Author");
        String license = meta(primary, "License");
        String description = plainText(meta(primary, "Description"));

        String installedVersion = installedPkg != null ? meta(installedPkg, WekaPackageManager.VERSION_KEY) : "";
        String latestVersion = repoPkg != null
                ? meta(repoPkg, WekaPackageManager.VERSION_KEY)
                : installedVersion;

        List<String> availableVersions = resolveAvailableVersions(pkgName, repoPkg, latestVersion, hasCache);
        if (latestVersion.isEmpty() && !availableVersions.isEmpty()) {
            latestVersion = availableVersions.getFirst();
        }

        PackageState state;
        boolean loadAtStartup;
        if (installedPkg != null) {
            boolean isLoaded = clManager.getPackageClassLoader(pkgName) != null
                    || WekaPackageManager.hasBeenLoaded(installedPkg);
            state = isLoaded ? PackageState.INSTALLED_LOADED : PackageState.INSTALLED_NOT_LOADED;
            loadAtStartup = !doNotLoad.contains(pkgName);
        } else {
            state = PackageState.AVAILABLE;
            loadAtStartup = false;
        }

        List<PackageDependency> dependencies = buildDependenciesList(primary, installedByName);
        List<String> providedClasses = state == PackageState.INSTALLED_LOADED
                ? providedClassesByPackage.getOrDefault(pkgName, List.of())
                : List.of();

        return new PackageInfo(
                pkgName,
                title,
                category,
                author,
                license,
                description,
                installedVersion,
                latestVersion,
                availableVersions,
                state,
                loadAtStartup,
                dependencies,
                providedClasses);
    }

    private List<String> resolveAvailableVersions(
            String pkgName, Package repoPkg, String latestVersion, boolean hasCache) {
        if (!hasCache || repoPkg == null) {
            return latestVersion.isEmpty() ? List.of() : List.of(latestVersion);
        }
        try {
            List<Object> raw = WekaPackageManager.getRepositoryPackageVersions(pkgName);
            if (raw != null && !raw.isEmpty()) {
                Set<String> versions = new LinkedHashSet<>();
                for (Object v : raw) {
                    if (v != null && !v.toString().isBlank()) {
                        versions.add(v.toString().trim());
                    }
                }
                if (!versions.isEmpty()) {
                    return List.copyOf(versions);
                }
            }
        } catch (Exception ignored) {
            // Fall back to latestVersion if versions list is unavailable.
        }
        return latestVersion.isEmpty() ? List.of() : List.of(latestVersion);
    }

    private Package resolveTargetPackageLocked(String name, String version) {
        if (WekaPackageBridge.hasLocalRepCache(repCacheDir) || !offlineMode) {
            try {
                Package repoPkg = version.isEmpty()
                        ? WekaPackageManager.getRepositoryPackageInfo(name)
                        : WekaPackageManager.getRepositoryPackageInfo(name, version);
                if (repoPkg != null) {
                    return repoPkg;
                }
            } catch (Exception ignored) {
                // Fall back to installed info if repository lookup fails.
            }
        }
        try {
            Package installed = WekaPackageManager.getInstalledPackageInfo(name);
            if (installed != null) {
                return installed;
            }
        } catch (Exception ignored) {
            // Handled below.
        }
        throw new IllegalArgumentException(
                "Unknown package '" + name + (version.isEmpty() ? "'" : "' version " + version));
    }

    private Package resolveRepositoryPackageLocked(String name, String version) throws Exception {
        Package pkg = version.isEmpty()
                ? WekaPackageManager.getRepositoryPackageInfo(name)
                : WekaPackageManager.getRepositoryPackageInfo(name, version);
        if (pkg == null) {
            throw new IllegalArgumentException(
                    "Repository package not found: " + name + (version.isEmpty() ? "" : " " + version));
        }
        return pkg;
    }

    private DependencyPreview buildPreviewLocked(
            String targetName, Package targetPkg, String targetVersion) {
        Map<String, Package> installedByName = new LinkedHashMap<>();
        List<Package> installedList = new ArrayList<>();
        try {
            for (Package pkg : WekaPackageManager.getInstalledPackages()) {
                if (pkg != null && pkg.getName() != null) {
                    installedByName.put(pkg.getName().trim(), pkg);
                    installedList.add(pkg);
                }
            }
        } catch (Exception ex) {
            throw wrapFailure("Failed inspecting installed packages for preview", ex);
        }

        List<PackageDependency> toInstall = new ArrayList<>();
        List<PackageDependency> alreadySatisfied = new ArrayList<>();
        List<String> conflicts = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Set<String> seenDeps = new LinkedHashSet<>();

        try {
            List<Dependency> baseDeps = targetPkg.getBaseSystemDependency();
            boolean baseCompatible = targetPkg.isCompatibleBaseSystem();
            String baseVersion = baseSystemVersion();
            if (baseDeps != null) {
                for (Dependency baseDep : baseDeps) {
                    PackageDependency mapped = toPackageDependency(
                            baseDep, baseCompatible, baseVersion, baseCompatible ? "" : "Incompatible base Weka version");
                    if (seenDeps.add(mapped.packageName())) {
                        if (baseCompatible) {
                            alreadySatisfied.add(mapped);
                        } else {
                            conflicts.add("Requires " + mapped.packageName() + " " + mapped.versionConstraint()
                                    + " (installed: " + baseVersion + ")");
                            toInstall.add(mapped);
                        }
                    }
                }
            }
        } catch (Exception ex) {
            warnings.add("Could not verify base system dependency: " + cleanMessage(ex));
        }

        Map<String, List<Dependency>> conflictMap = new LinkedHashMap<>();
        List<Dependency> collectedDeps = new ArrayList<>();
        try {
            List<Dependency> direct = targetPkg.getDependencies();
            if (direct != null) {
                collectedDeps.addAll(direct);
            }
        } catch (Exception ex) {
            warnings.add("Could not read direct dependencies: " + cleanMessage(ex));
        }
        try {
            List<Dependency> transitive =
                    WekaPackageManager.getAllDependenciesForPackage(targetPkg, conflictMap);
            if (transitive != null) {
                collectedDeps.addAll(transitive);
            }
        } catch (Exception ex) {
            warnings.add("Could not resolve transitive dependencies: " + cleanMessage(ex));
        }

        for (Dependency dep : collectedDeps) {
            if (dep == null || dep.getTarget() == null || dep.getTarget().getPackage() == null) {
                continue;
            }
            PackageConstraint constraint = dep.getTarget();
            String depName = nonNull(constraint.getPackage().getName()).trim();
            if (depName.isEmpty() || depName.equals(targetName) || !seenDeps.add(depName)) {
                continue;
            }
            Package installedDep = installedByName.get(depName);
            String installedVer = installedDep != null
                    ? meta(installedDep, WekaPackageManager.VERSION_KEY)
                    : "";
            boolean satisfied = false;
            String note = "";
            if (installedDep != null) {
                try {
                    satisfied = constraint.checkConstraint(installedDep);
                    if (!satisfied) {
                        note = "Installed version " + installedVer + " does not satisfy constraint";
                    }
                } catch (Exception ex) {
                    note = cleanMessage(ex);
                }
            } else {
                note = "Will be installed from repository";
            }
            PackageDependency mapped = toPackageDependency(dep, satisfied, installedVer, note);
            if (satisfied) {
                alreadySatisfied.add(mapped);
            } else {
                toInstall.add(mapped);
            }
        }

        for (Map.Entry<String, List<Dependency>> entry : conflictMap.entrySet()) {
            conflicts.add("Conflicting dependency constraints for '" + entry.getKey() + "': " + entry.getValue());
        }
        try {
            List<Dependency> incompatible = targetPkg.getIncompatibleDependencies(installedList);
            if (incompatible != null) {
                for (Dependency dep : incompatible) {
                    conflicts.add("Incompatible with installed package: " + dep);
                }
            }
        } catch (Exception ignored) {
            // Best-effort conflict inspection.
        }
        try {
            List<Package> precluded = targetPkg.getPrecludedPackages(installedList);
            if (precluded != null) {
                for (Package pkg : precluded) {
                    conflicts.add("Precluded by installed package: " + pkg.getName());
                }
            }
        } catch (Exception ignored) {
            // Best-effort preclusion inspection.
        }

        if (!WekaPackageManager.osAndArchCheck(targetPkg)) {
            warnings.add("Package metadata indicates an OS/architecture restriction");
        }
        if (!WekaPackageManager.vmVersionCheck(targetPkg)) {
            warnings.add("Package metadata indicates a Java VM version restriction");
        }

        return new DependencyPreview(
                targetName, targetVersion, toInstall, alreadySatisfied, conflicts, warnings);
    }

    private List<PackageDependency> buildDependenciesList(
            Package pkg, Map<String, Package> installedByName) {
        if (pkg == null) {
            return List.of();
        }
        List<PackageDependency> deps = new ArrayList<>();
        try {
            List<Dependency> rawDeps = pkg.getDependencies();
            if (rawDeps != null) {
                for (Dependency dep : rawDeps) {
                    if (dep == null || dep.getTarget() == null || dep.getTarget().getPackage() == null) {
                        continue;
                    }
                    String depName = nonNull(dep.getTarget().getPackage().getName()).trim();
                    if (depName.isEmpty()) {
                        continue;
                    }
                    Package installed = installedByName.get(depName);
                    String installedVer = installed != null
                            ? meta(installed, WekaPackageManager.VERSION_KEY)
                            : "";
                    boolean satisfied = false;
                    if (installed != null) {
                        try {
                            satisfied = dep.getTarget().checkConstraint(installed);
                        } catch (Exception ignored) {
                            satisfied = false;
                        }
                    }
                    deps.add(toPackageDependency(dep, satisfied, installedVer, ""));
                }
            }
        } catch (Exception ignored) {
            // Ignore malformed dependency strings in metadata.
        }
        return List.copyOf(deps);
    }

    private static PackageDependency toPackageDependency(
            Dependency dep, boolean satisfied, String installedVersion, String note) {
        PackageConstraint constraint = dep.getTarget();
        String depName = constraint != null && constraint.getPackage() != null
                ? nonNull(constraint.getPackage().getName()).trim()
                : "";
        String rawConstraint = constraint != null ? nonNull(constraint.toString()).trim() : "";
        if (!depName.isEmpty() && rawConstraint.startsWith(depName)) {
            rawConstraint = rawConstraint.substring(depName.length()).trim();
        }
        return new PackageDependency(depName, rawConstraint, satisfied, installedVersion, note);
    }

    private List<Package> resolveMissingRepositoryPackagesLocked(Package targetPkg) throws Exception {
        Map<String, List<Dependency>> conflicts = new LinkedHashMap<>();
        List<Dependency> allDeps = WekaPackageManager.getAllDependenciesForPackage(targetPkg, conflicts);
        if (allDeps == null || allDeps.isEmpty()) {
            allDeps = targetPkg.getDependencies();
        }
        if (allDeps == null || allDeps.isEmpty()) {
            return List.of();
        }
        List<Package> missing = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Dependency dep : allDeps) {
            if (dep == null || dep.getTarget() == null || dep.getTarget().getPackage() == null) {
                continue;
            }
            String depName = nonNull(dep.getTarget().getPackage().getName()).trim();
            if (depName.isEmpty() || depName.equals(targetPkg.getName()) || !seen.add(depName)) {
                continue;
            }
            Package installed = WekaPackageManager.getInstalledPackageInfo(depName);
            if (installed != null && dep.getTarget().checkConstraint(installed)) {
                continue;
            }
            Package candidate = WekaPackageManager.mostRecentVersionWithRespectToConstraint(dep.getTarget());
            if (candidate == null) {
                candidate = WekaPackageManager.getRepositoryPackageInfo(depName);
            }
            if (candidate != null) {
                missing.add(candidate);
            }
        }
        return missing;
    }

    private static boolean arePackagesInstalledLocked(List<Package> requiredPackages) {
        for (Package req : requiredPackages) {
            if (req == null || req.getName() == null) {
                continue;
            }
            try {
                if (WekaPackageManager.getInstalledPackageInfo(req.getName()) == null) {
                    return false;
                }
            } catch (Exception ex) {
                return false;
            }
        }
        return true;
    }

    private static void verifyAllLocalFileUrls(Package targetPkg, List<Package> dependencies)
            throws Exception {
        verifyLocalFileUrl(targetPkg);
        for (Package dep : dependencies) {
            verifyLocalFileUrl(dep);
        }
    }

    private static void verifyLocalFileUrl(Package pkg) throws Exception {
        URL url = pkg.getPackageURL();
        if (url == null || !"file".equalsIgnoreCase(url.getProtocol())) {
            throw new IllegalStateException(
                    "Offline mode blocks non-local package URL for '"
                            + pkg.getName()
                            + "': "
                            + url);
        }
        Path archivePath = Path.of(url.toURI());
        if (!Files.isRegularFile(archivePath)) {
            throw new IllegalStateException(
                    "Local package archive does not exist for '" + pkg.getName() + "': " + archivePath);
        }
    }

    private static String baseSystemVersion() {
        Object ver = WekaPackageManager.getUnderlyingPackageManager().getBaseSystemVersion();
        return ver == null ? "" : ver.toString().trim();
    }

    /**
     * Turns the small HTML subset Weka package descriptions use ({@code <br/>}, {@code <p>},
     * links, entities) into plain text with line breaks, so the UI never shows raw tags.
     */
    static String plainText(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        String text = html
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</?p\\s*/?>", "\n")
                .replaceAll("(?i)<li\\s*>", "\n- ")
                .replaceAll("<[^>]+>", "")
                .replace("&nbsp;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&amp;", "&");
        StringBuilder out = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            out.append(line.replaceAll("[ \\t]+", " ").strip()).append('\n');
        }
        return out.toString().replaceAll("\n{3,}", "\n\n").strip();
    }

    private static String meta(Package pkg, String key) {
        if (pkg == null) {
            return "";
        }
        Object val = pkg.getPackageMetaDataElement(key);
        return val == null ? "" : val.toString().trim();
    }

    private void dispatchLog(String line) {
        if (closed.get() || line == null || line.isBlank()) {
            return;
        }
        for (PackageLogSink sink : logSinks) {
            try {
                sink.append(line);
            } catch (RuntimeException ignored) {
                // Listener exceptions must not abort package operations.
            }
        }
    }

    private void emitEvent(PackageEvent event) {
        if (closed.get()) {
            return;
        }
        for (Consumer<PackageEvent> listener : eventListeners) {
            try {
                listener.accept(event);
            } catch (RuntimeException ignored) {
                // Listener exceptions must not abort package operations.
            }
        }
    }

    private static void restoreSystemProperty(String key, String previousValue) {
        if (previousValue == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, previousValue);
        }
    }

    private static CompletionException wrapFailure(String context, Throwable ex) {
        if (ex instanceof CompletionException ce) {
            return ce;
        }
        return new CompletionException(context + ": " + cleanMessage(ex), ex);
    }

    private static String cleanMessage(Throwable ex) {
        String msg = ex.getMessage();
        return (msg == null || msg.isBlank()) ? ex.getClass().getSimpleName() : msg.trim();
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }
}
