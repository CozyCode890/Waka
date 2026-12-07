package waka.core.packages;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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

            // Touch WekaPackageManager after WEKA_HOME property is set so first-time static init
            // targets the requested directory.
            WekaPackageManager.getUnderlyingPackageManager();

            m_wekaHomeEstablished = false;
            m_packagesLoaded = false;
            m_initialPackageLoadingInProcess = false;
            m_noPackageMetaDataAvailable = false;
            m_offline = offlineMode;
            m_doNotLoadList = new HashSet<>();
            setPrivateBoolean("m_loadPackages", true);

            establishWekaHome();

            Path established = WEKA_HOME != null ? WEKA_HOME.toPath().toAbsolutePath().normalize() : null;
            if (!normalizedHome.equals(established)) {
                WEKA_HOME = normalizedHome.toFile();
                PACKAGES_DIR = normalizedPackages.toFile();
                PROPERTIES_DIR = normalizedProps.toFile();
                NATIVE_LIBS_DIR = normalizedNative.toFile();
                PackageManager pm = getUnderlyingPackageManager();
                if (pm != null) {
                    pm.setPackageHome(PACKAGES_DIR);
                }
                m_wekaHomeEstablished = true;
                m_doNotLoadList = readDoNotLoadListSafe(normalizedPackages);
            }
            activeWekaHome = normalizedHome;
        }

        m_offline = offlineMode;
        boolean hasCache = hasLocalRepCache(normalizedCache);
        URL cacheUrl = normalizedCache.toUri().toURL();
        setPrivateField("CACHE_URL", cacheUrl);

        if (hasCache) {
            setPrivateBoolean("INITIAL_CACHE_BUILD_NEEDED", false);
            m_noPackageMetaDataAvailable = false;
            PackageManager pm = getUnderlyingPackageManager();
            if (pm != null) {
                pm.setPackageRepositoryURL(cacheUrl);
            }
        } else if (offlineMode) {
            setPrivateBoolean("INITIAL_CACHE_BUILD_NEEDED", true);
            m_noPackageMetaDataAvailable = true;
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
    }

    static Set<String> currentDoNotLoadList() {
        Set<String> list = getDoNotLoadList();
        return list == null ? Set.of() : Set.copyOf(list);
    }

    static void removeFromDoNotLoadListIfPresent(String packageName) {
        if (packageName == null || packageName.isBlank()) {
            return;
        }
        if (m_doNotLoadList != null && m_doNotLoadList.contains(packageName)) {
            try {
                toggleLoadStatus(List.of(packageName));
            } catch (Exception ignored) {
                m_doNotLoadList.remove(packageName);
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
        WekaPackageLibIsolatingClassLoader loader = clManager.getPackageClassLoader(packageName);
        clManager.removeClassLoaderForPackage(packageName);
        if (loader != null) {
            try {
                loader.close();
            } catch (IOException ex) {
                logSink.append(
                        "[Waka] Warning: failed closing classloader for "
                                + packageName
                                + ": "
                                + ex.getMessage());
            }
        }
        WekaPackageManager.removeExplorerProps(packageName);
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
            m_packagesLoaded = false;
            m_initialPackageLoadingInProcess = false;
            activeWekaHome = null;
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

    static void deleteDirectoryQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // Best-effort cleanup.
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

    @SuppressWarnings("unchecked")
    private static Set<String> readDoNotLoadListSafe(Path packagesDir) {
        Path file = packagesDir.resolve("doNotLoadList");
        if (!Files.isRegularFile(file)) {
            return new HashSet<>();
        }
        try (ObjectInputStream in = new ObjectInputStream(
                new BufferedInputStream(Files.newInputStream(file)))) {
            Object obj = in.readObject();
            if (obj instanceof Set<?> set) {
                Set<String> result = new HashSet<>();
                for (Object item : set) {
                    if (item != null) {
                        result.add(item.toString());
                    }
                }
                return result;
            }
        } catch (IOException | ClassNotFoundException | RuntimeException ignored) {
            // Fall back to empty doNotLoadList if unreadable.
        }
        return new HashSet<>();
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
