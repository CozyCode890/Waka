package waka.core.packages;

import java.beans.Introspector;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import weka.associations.Associator;
import weka.attributeSelection.ASEvaluation;
import weka.attributeSelection.ASSearch;
import weka.classifiers.Classifier;
import weka.clusterers.Clusterer;
import weka.core.WekaPackageClassLoaderManager;
import weka.core.WekaPackageLibIsolatingClassLoader;
import weka.core.WekaPackageManager;
import weka.core.packageManagement.Package;
import weka.core.packageManagement.PackageManager;
import weka.filters.Filter;

import waka.core.options.OptionCatalog;
import waka.core.options.SchemeCategory;

/**
 * Package-private bridge extending {@link WekaPackageManager} so {@link WekaPackageService} can
 * switch {@code WEKA_HOME} cleanly across isolated runs, capture Weka's noisy console streams,
 * close Windows JAR classloaders before uninstall, and scan loaded package JARs without booting
 * Swing or AWT.
 */
final class WekaPackageBridge extends WekaPackageManager {

    static {
        URLConnection.setDefaultUseCaches("jar", false);
    }

    private static Path activeWekaHome;

    private WekaPackageBridge() {
    }

    static void ensureEnvironment(
            Path targetHome,
            Path packagesDir,
            Path repCacheDir,
            Path propertiesDir,
            boolean offlineMode,
            PackageLogSink logSink)
            throws IOException {
        URLConnection.setDefaultUseCaches("jar", false);

        Path normalizedHome = targetHome.toAbsolutePath().normalize();
        Path normalizedPackages = packagesDir.toAbsolutePath().normalize();
        Path normalizedCache = repCacheDir.toAbsolutePath().normalize();
        Path normalizedProps = propertiesDir.toAbsolutePath().normalize();
        Path normalizedNative = normalizedHome.resolve("native");

        Files.createDirectories(normalizedHome);
        Files.createDirectories(normalizedPackages);
        Files.createDirectories(normalizedProps);
        Files.createDirectories(normalizedNative);

        System.setProperty("WEKA_HOME", normalizedHome.toString());
        System.setProperty("weka.packageManager.offline", Boolean.toString(offlineMode));

        boolean homeChanged = activeWekaHome == null || !activeWekaHome.equals(normalizedHome);
        if (homeChanged) {
            // Unload any classloaders belonging to a prior WEKA_HOME before switching.
            unloadAllClassLoaders(logSink);
            OptionCatalog.clearPackageSchemes();
            // DefaultPackageManager keeps the installed-package list of the previous WEKA_HOME in
            // a static field; without this, a fresh home reports the old home's packages.
            clearInstalledPackageListCache();

            // Touch WekaPackageManager after WEKA_HOME property is set so first-time static init
            // targets the requested directory. Avoid re-running establishWekaHome() on later
            // home switches because Weka's Environment singleton caches the initial WEKA_HOME.
            PackageManager currentPm = WekaPackageManager.getUnderlyingPackageManager();
            if (WEKA_HOME == null) {
                establishWekaHome();
                currentPm = WekaPackageManager.getUnderlyingPackageManager();
            }

            WEKA_HOME = normalizedHome.toFile();
            PACKAGES_DIR = normalizedPackages.toFile();
            PROPERTIES_DIR = normalizedProps.toFile();
            NATIVE_LIBS_DIR = normalizedNative.toFile();
            resetUnderlyingPackageManager(currentPm, PACKAGES_DIR, null);

            m_wekaHomeEstablished = true;
            m_packagesLoaded = false;
            m_initialPackageLoadingInProcess = false;
            m_noPackageMetaDataAvailable = false;
            m_offline = offlineMode;
            m_doNotLoadList = null;
            setPrivateBoolean("m_loadPackages", true);

            m_doNotLoadList = loadDoNotLoadListSafely();
            activeWekaHome = normalizedHome;
        }

        m_offline = offlineMode;
        boolean hasCache = hasLocalRepCache(normalizedCache);
        URL cacheUrl = normalizedCache.toUri().toURL();
        setPrivateField("CACHE_URL", cacheUrl);

        PackageManager pm = getUnderlyingPackageManager();
        if (hasCache) {
            setPrivateBoolean("INITIAL_CACHE_BUILD_NEEDED", false);
            m_noPackageMetaDataAvailable = false;
            if (pm != null) {
                pm.setPackageRepositoryURL(cacheUrl);
            }
        } else if (offlineMode) {
            setPrivateBoolean("INITIAL_CACHE_BUILD_NEEDED", true);
            m_noPackageMetaDataAvailable = true;
            if (pm != null) {
                pm.setPackageRepositoryURL(cacheUrl);
            }
        } else {
            setPrivateBoolean("INITIAL_CACHE_BUILD_NEEDED", true);
            m_noPackageMetaDataAvailable = false;
            if (pm != null && getPrivateField("REP_URL") instanceof URL repUrl) {
                pm.setPackageRepositoryURL(repUrl);
            }
        }
    }

    static boolean hasLocalRepCache(Path repCacheDir) {
        if (repCacheDir == null || !Files.isDirectory(repCacheDir)) {
            return false;
        }
        return Files.isRegularFile(repCacheDir.resolve("packageList.txt"))
                || Files.isRegularFile(repCacheDir.resolve("packageListWithVersion.txt"));
    }

    static void prepareForLoadPackages() {
        m_packagesLoaded = false;
        m_initialPackageLoadingInProcess = false;
        setPrivateBoolean("m_loadPackages", true);
        loadDoNotLoadListSafely();
    }

    static Set<String> currentDoNotLoadList() {
        return Set.copyOf(loadDoNotLoadListSafely());
    }

    static void removeFromDoNotLoadListIfPresent(String packageName) {
        if (packageName == null || packageName.isBlank()) {
            return;
        }
        if (currentDoNotLoadList().contains(packageName)) {
            try {
                toggleLoadStatus(List.of(packageName));
            } catch (Exception ignored) {
                if (m_doNotLoadList != null) {
                    m_doNotLoadList.remove(packageName);
                }
            }
        }
    }

    static void loadSinglePackageIntoClassLoader(
            Package pkg, Path packageDir, PrintStream logStream) throws Exception {
        if (pkg == null || packageDir == null || !Files.isDirectory(packageDir)) {
            return;
        }
        WekaPackageClassLoaderManager clManager =
                WekaPackageClassLoaderManager.getWekaPackageClassLoaderManager();
        if (clManager.getPackageClassLoader(pkg.getName()) != null) {
            return;
        }
        boolean ok = WekaPackageManager.loadCheck(pkg, packageDir.toFile(), logStream);
        if (!ok) {
            throw new IllegalStateException(
                    "Package '" + pkg.getName() + "' failed Weka load check");
        }
        clManager.addPackageToClassLoader(packageDir.toFile());
        Path pluginProps = packageDir.resolve("PluginManager.props");
        if (Files.isRegularFile(pluginProps)) {
            processPluginManagerProps(pkg.getName(), pluginProps.toFile());
        }
    }

    static void unloadSinglePackage(String packageName, PackageLogSink logSink) {
        if (packageName == null || packageName.isBlank()) {
            return;
        }
        WekaPackageClassLoaderManager clManager =
                WekaPackageClassLoaderManager.getWekaPackageClassLoaderManager();
        Map<WekaPackageLibIsolatingClassLoader, Boolean> loadersToClose = new IdentityHashMap<>();

        WekaPackageLibIsolatingClassLoader directLoader = clManager.getPackageClassLoader(packageName);
        if (directLoader != null) {
            loadersToClose.put(directLoader, Boolean.TRUE);
        }

        Object jarLoadersObj = getInstanceField(clManager, "m_packageJarClassLoaders");
        if (jarLoadersObj instanceof Map<?, ?> jarLoaders) {
            Object mapped = jarLoaders.get(packageName);
            if (mapped instanceof WekaPackageLibIsolatingClassLoader pkgLoader) {
                loadersToClose.put(pkgLoader, Boolean.TRUE);
            }
        }

        Object classLookupObj = getInstanceField(clManager, "m_classBasedClassLoaderLookup");
        if (classLookupObj instanceof Map<?, ?> classLookup) {
            for (Object val : classLookup.values()) {
                if (val instanceof WekaPackageLibIsolatingClassLoader candidate
                        && (loadersToClose.containsKey(candidate)
                                || packageName.equals(candidate.getPackageName()))) {
                    loadersToClose.put(candidate, Boolean.TRUE);
                }
            }
        }

        clManager.removeClassLoaderForPackage(packageName);

        if (jarLoadersObj instanceof Map<?, ?> jarLoaders) {
            synchronized (clManager) {
                Iterator<? extends Map.Entry<?, ?>> it = jarLoaders.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<?, ?> entry = it.next();
                    Object val = entry.getValue();
                    if (packageName.equals(entry.getKey())
                            || (val instanceof WekaPackageLibIsolatingClassLoader loader
                                    && loadersToClose.containsKey(loader))) {
                        it.remove();
                    }
                }
            }
        }

        if (classLookupObj instanceof Map<?, ?> classLookup) {
            synchronized (clManager) {
                Iterator<? extends Map.Entry<?, ?>> it = classLookup.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<?, ?> entry = it.next();
                    Object val = entry.getValue();
                    if (val instanceof WekaPackageLibIsolatingClassLoader loader
                            && (loadersToClose.containsKey(loader)
                                    || packageName.equals(loader.getPackageName()))) {
                        it.remove();
                    }
                }
            }
        }

        for (WekaPackageLibIsolatingClassLoader loader : loadersToClose.keySet()) {
            closeClassLoaderQuietly(loader, packageName, logSink);
        }

        Introspector.flushCaches();
        WekaPackageManager.removeExplorerProps(packageName);
    }

    private static void closeClassLoaderQuietly(
            WekaPackageLibIsolatingClassLoader loader, String packageName, PackageLogSink logSink) {
        if (loader == null) {
            return;
        }
        try {
            Method closeMethod =
                    WekaPackageLibIsolatingClassLoader.class.getDeclaredMethod("closeClassLoader");
            closeMethod.setAccessible(true);
            closeMethod.invoke(loader);
        } catch (Throwable ignored) {
            // Fall through to URLClassLoader.close().
        }
        try {
            loader.close();
        } catch (IOException ex) {
            if (logSink != null) {
                logSink.append(
                        "[Waka] Warning: failed closing classloader for "
                                + packageName
                                + ": "
                                + ex.getMessage());
            }
        }
        try {
            ResourceBundle.clearCache(loader);
        } catch (RuntimeException ignored) {
            // Best-effort cache cleanup.
        }
    }

    static void unloadAllClassLoaders(PackageLogSink logSink) {
        WekaPackageClassLoaderManager clManager =
                WekaPackageClassLoaderManager.getWekaPackageClassLoaderManager();
        Set<String> names = new LinkedHashSet<>();

        Object mapObj = getInstanceField(clManager, "m_packageJarClassLoaders");
        if (mapObj instanceof Map<?, ?> map) {
            for (Object key : map.keySet()) {
                if (key != null) {
                    names.add(key.toString());
                }
            }
        }
        Object classMapObj = getInstanceField(clManager, "m_classBasedClassLoaderLookup");
        if (classMapObj instanceof Map<?, ?> classMap) {
            for (Object val : classMap.values()) {
                if (val instanceof WekaPackageLibIsolatingClassLoader loader
                        && loader.getPackageName() != null) {
                    names.add(loader.getPackageName());
                }
            }
        }
        try {
            for (Package pkg : WekaPackageManager.getInstalledPackages()) {
                if (pkg != null && pkg.getName() != null) {
                    names.add(pkg.getName());
                }
            }
        } catch (Exception ignored) {
            // Ignore errors while scanning previously installed packages during switch.
        }

        for (String name : names) {
            unloadSinglePackage(name, logSink);
        }
    }

    static void releaseActiveEnvironment(Path wekaHome, PackageLogSink logSink) {
        Path normalized = wekaHome.toAbsolutePath().normalize();
        if (activeWekaHome != null && activeWekaHome.equals(normalized)) {
            unloadAllClassLoaders(logSink);
            OptionCatalog.clearPackageSchemes();
            Introspector.flushCaches();
            resetUnderlyingPackageManager(getUnderlyingPackageManager(), null, null);
            m_wekaHomeEstablished = false;
            m_packagesLoaded = false;
            m_initialPackageLoadingInProcess = false;
            m_noPackageMetaDataAvailable = false;
            m_doNotLoadList = null;
            setPrivateField("CACHE_URL", null);
            activeWekaHome = null;
        }
    }

    /**
     * Replaces {@link WekaPackageManager}'s underlying {@link PackageManager} with a fresh
     * instance so any internal package or repository caches cannot leak across {@code WEKA_HOME}
     * directories within the same JVM.
     */
    private static void resetUnderlyingPackageManager(
            PackageManager previous, File packagesDir, URL repoUrl) {
        PackageManager fresh = PackageManager.create();
        if (fresh == null) {
            if (previous != null && packagesDir != null) {
                previous.setPackageHome(packagesDir);
                if (repoUrl != null) {
                    previous.setPackageRepositoryURL(repoUrl);
                }
            }
            return;
        }
        String baseName = previous != null ? previous.getBaseSystemName() : null;
        fresh.setBaseSystemName(baseName != null && !baseName.isBlank() ? baseName : "weka");
        Object baseVersion = previous != null ? previous.getBaseSystemVersion() : null;
        if (baseVersion != null) {
            fresh.setBaseSystemVersion(baseVersion);
        }
        fresh.establishProxy();
        if (previous != null && previous.getProxy() != null) {
            fresh.setProxy(previous.getProxy());
        }
        if (packagesDir != null) {
            fresh.setPackageHome(packagesDir);
        }
        if (repoUrl != null) {
            fresh.setPackageRepositoryURL(repoUrl);
        }
        setPrivateField("PACKAGE_MANAGER", fresh);
    }

    static void finalizeLeakedWekaHandlesForTestCleanup() {
        Introspector.flushCaches();
        System.gc();
        try {
            Thread.sleep(60L);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    static Map<String, List<String>> scanLoadedPackageSchemes(
            Path packagesDir, List<Package> installedPackages) {
        Map<SchemeCategory, List<String>> byCategory = new EnumMap<>(SchemeCategory.class);
        for (SchemeCategory cat : SchemeCategory.values()) {
            byCategory.put(cat, new ArrayList<>());
        }
        Map<String, List<String>> classesByPackage = new LinkedHashMap<>();

        WekaPackageClassLoaderManager clManager =
                WekaPackageClassLoaderManager.getWekaPackageClassLoaderManager();

        for (Package pkg : installedPackages) {
            if (pkg == null || pkg.getName() == null || pkg.getName().isBlank()) {
                continue;
            }
            String pkgName = pkg.getName().trim();
            if (clManager.getPackageClassLoader(pkgName) == null) {
                continue;
            }

            Path pkgDir = packagesDir.resolve(pkgName);
            List<String> discoveredForPackage = scanPackageDirectoryJars(pkgDir, byCategory);
            classesByPackage.put(pkgName, List.copyOf(discoveredForPackage));
        }

        OptionCatalog.updatePackageSchemes(byCategory);
        return classesByPackage;
    }

    private static List<String> scanPackageDirectoryJars(
            Path pkgDir, Map<SchemeCategory, List<String>> byCategory) {
        if (!Files.isDirectory(pkgDir)) {
            return List.of();
        }
        List<Path> jarFiles = new ArrayList<>();
        try (Stream<Path> entries = Files.list(pkgDir)) {
            entries.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .sorted()
                    .forEach(jarFiles::add);
        } catch (IOException ex) {
            return List.of();
        }

        Set<String> classNames = new LinkedHashSet<>();
        for (Path jarPath : jarFiles) {
            try (ZipFile zip = new ZipFile(jarPath.toFile())) {
                Enumeration<? extends ZipEntry> zipEntries = zip.entries();
                while (zipEntries.hasMoreElements()) {
                    ZipEntry entry = zipEntries.nextElement();
                    if (entry.isDirectory()) {
                        continue;
                    }
                    String entryName = entry.getName();
                    if (!entryName.endsWith(".class")
                            || entryName.contains("$")
                            || entryName.equals("module-info.class")
                            || entryName.endsWith("/package-info.class")
                            || entryName.equals("package-info.class")) {
                        continue;
                    }
                    String fqcn = entryName
                            .substring(0, entryName.length() - ".class".length())
                            .replace('/', '.');
                    classNames.add(fqcn);
                }
            } catch (IOException ignored) {
                // Skip unreadable jar archives without aborting remaining scans.
            }
        }

        List<String> matched = new ArrayList<>();
        for (String fqcn : classNames) {
            try {
                Class<?> clazz = WekaPackageClassLoaderManager.forName(fqcn, false);
                int mod = clazz.getModifiers();
                if (!Modifier.isPublic(mod) || Modifier.isAbstract(mod) || clazz.isInterface()) {
                    continue;
                }
                clazz.getConstructor();
                SchemeCategory category = classifyScheme(clazz);
                if (category != null) {
                    byCategory.get(category).add(fqcn);
                    matched.add(fqcn);
                }
            } catch (Throwable ignored) {
                // Skip helper classes, missing optional deps, or non-instantiable types.
            }
        }
        return matched;
    }

    private static SchemeCategory classifyScheme(Class<?> clazz) {
        if (Classifier.class.isAssignableFrom(clazz)) {
            return SchemeCategory.CLASSIFIER;
        }
        if (Filter.class.isAssignableFrom(clazz)) {
            return SchemeCategory.FILTER;
        }
        if (Clusterer.class.isAssignableFrom(clazz)) {
            return SchemeCategory.CLUSTERER;
        }
        if (Associator.class.isAssignableFrom(clazz)) {
            return SchemeCategory.ASSOCIATOR;
        }
        if (ASEvaluation.class.isAssignableFrom(clazz)) {
            return SchemeCategory.ATTRIBUTE_EVALUATOR;
        }
        if (ASSearch.class.isAssignableFrom(clazz)) {
            return SchemeCategory.ATTRIBUTE_SEARCH;
        }
        return null;
    }

    static <T> T runWithCapturedLogs(
            PackageLogSink logSink, CallableWithPrintStream<T> action) throws Exception {
        PrintStream origOut = System.out;
        PrintStream origErr = System.err;
        try (LineDispatchPrintStream captureStream = new LineDispatchPrintStream(logSink)) {
            System.setOut(captureStream);
            System.setErr(captureStream);
            T result = action.call(captureStream);
            captureStream.flush();
            return result;
        } finally {
            System.setOut(origOut);
            System.setErr(origErr);
        }
    }

    static void deleteDirectoryOrThrow(Path dir) throws IOException {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        IOException lastFailure = null;
        for (int attempt = 0; attempt < 6; attempt++) {
            try {
                List<Path> paths;
                try (Stream<Path> walk = Files.walk(dir)) {
                    paths = walk.sorted(Comparator.reverseOrder()).toList();
                }
                for (Path path : paths) {
                    Files.deleteIfExists(path);
                }
                if (!Files.exists(dir)) {
                    return;
                }
            } catch (IOException ex) {
                lastFailure = ex;
            }
            finalizeLeakedWekaHandlesForTestCleanup();
        }
        if (Files.exists(dir)) {
            throw lastFailure != null
                    ? lastFailure
                    : new IOException("Failed to delete package directory: " + dir);
        }
    }

    @FunctionalInterface
    interface CallableWithPrintStream<T> {
        T call(PrintStream logStream) throws Exception;
    }

    static final class LineDispatchPrintStream extends PrintStream {

        private final LineBufferOutputStream buffer;

        LineDispatchPrintStream(PackageLogSink sink) {
            this(new LineBufferOutputStream(sink));
        }

        private LineDispatchPrintStream(LineBufferOutputStream buffer) {
            super(buffer, true, StandardCharsets.UTF_8);
            this.buffer = buffer;
        }

        @Override
        public void flush() {
            super.flush();
            buffer.flushPending();
        }

        @Override
        public void close() {
            buffer.flushPending();
            super.close();
        }
    }

    private static final class LineBufferOutputStream extends OutputStream {

        private final PackageLogSink sink;
        private final ByteArrayOutputStream lineBytes = new ByteArrayOutputStream(256);

        LineBufferOutputStream(PackageLogSink sink) {
            this.sink = sink;
        }

        @Override
        public synchronized void write(int b) {
            if (b == '\n') {
                emitBuffer();
            } else if (b != '\r') {
                lineBytes.write(b);
            }
        }

        @Override
        public synchronized void write(byte[] b, int off, int len) {
            if (b == null || len <= 0) {
                return;
            }
            for (int i = 0; i < len; i++) {
                write(b[off + i]);
            }
        }

        synchronized void flushPending() {
            if (lineBytes.size() > 0) {
                emitBuffer();
            }
        }

        private void emitBuffer() {
            String line = lineBytes.toString(StandardCharsets.UTF_8).stripTrailing();
            lineBytes.reset();
            if (!line.isEmpty() && sink != null) {
                sink.append(line);
            }
        }
    }

    private static Set<String> loadDoNotLoadListSafely() {
        try {
            Set<String> list = getDoNotLoadList();
            if (list != null) {
                return list;
            }
        } catch (NullPointerException ignored) {
            // Some Weka code paths assume m_doNotLoadList is non-null before reading from disk.
        }
        m_doNotLoadList = new HashSet<>();
        try {
            Set<String> list = getDoNotLoadList();
            if (list != null) {
                return list;
            }
        } catch (RuntimeException ignored) {
            // Fall back to empty set.
        }
        return m_doNotLoadList;
    }

    private static void clearInstalledPackageListCache() {
        try {
            Field field = weka.core.packageManagement.DefaultPackageManager.class
                    .getDeclaredField("s_installedPackageList");
            field.setAccessible(true);
            field.set(null, null);
        } catch (ReflectiveOperationException ignored) {
            // Best-effort: getInstalledPackages() rebuilds the list from disk when it is null.
        }
    }

    private static void setPrivateBoolean(String fieldName, boolean value) {
        setPrivateField(fieldName, Boolean.valueOf(value));
    }

    private static void setPrivateField(String fieldName, Object value) {
        try {
            Field field = WekaPackageManager.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(null, value);
        } catch (ReflectiveOperationException ignored) {
            // Best-effort bridge update.
        }
    }

    private static Object getPrivateField(String fieldName) {
        try {
            Field field = WekaPackageManager.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            return field.get(null);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static Object getInstanceField(Object target, String fieldName) {
        if (target == null) {
            return null;
        }
        try {
            Field field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }
}
