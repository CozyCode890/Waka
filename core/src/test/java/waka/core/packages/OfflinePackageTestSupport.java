package waka.core.packages;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Builds synthetic Weka package archives ({@code .zip}) and an offline {@code repCache} inside a
 * temporary directory using the JDK compiler so tests never touch the network or
 * {@code %USERPROFILE%\wekafiles}.
 */
final class OfflinePackageTestSupport {

    static final String ECHO_PKG = "offlineEchoPkg";
    static final String ECHO_CLASS = "waka.testpkg.OfflineEchoClassifier";
    static final String DEP_PKG = "offlineDepPkg";
    static final String DEP_CLASS = "waka.testpkg.OfflineDepClassifier";

    record TestEnvironment(
            Path wekaHome,
            Path repCacheDir,
            Path echoZip,
            Path depZip100,
            Path depZip110) {
    }

    private OfflinePackageTestSupport() {
    }

    static TestEnvironment createOfflineEnvironment(Path rootDir) throws IOException {
        Path wekaHome = rootDir.resolve("weka-home");
        Path repCache = wekaHome.resolve("repCache");
        Path archivesDir = rootDir.resolve("archives");
        Path buildRoot = rootDir.resolve("build");

        Files.createDirectories(wekaHome.resolve("packages"));
        Files.createDirectories(wekaHome.resolve("props"));
        Files.createDirectories(wekaHome.resolve("native"));
        Files.createDirectories(repCache);
        Files.createDirectories(archivesDir);

        Path echoJar = compileAndJar(
                buildRoot.resolve("echo"),
                ECHO_CLASS,
                echoClassifierSource(),
                archivesDir.resolve("offlineEchoPkg.jar"));
        Path echoZip = archivesDir.resolve("offlineEchoPkg-1.0.0.zip");
        String echoZipUrl = echoZip.toUri().toURL().toExternalForm();
        String echoRepoProps100 = descriptionProps(
                ECHO_PKG,
                "1.0.0",
                "Offline Echo Classifier",
                "Classification",
                "Synthetic test classifier for offline package tests.",
                "weka (>=3.8.0)",
                echoZipUrl);
        packageZip(echoZip, echoRepoProps100, echoJar);

        Path depJar = compileAndJar(
                buildRoot.resolve("dep"),
                DEP_CLASS,
                depClassifierSource(),
                archivesDir.resolve("offlineDepPkg.jar"));

        Path depZip100 = archivesDir.resolve("offlineDepPkg-1.0.0.zip");
        String depProps100 = descriptionProps(
                DEP_PKG,
                "1.0.0",
                "Offline Dependent Package",
                "Classification",
                "Dependent package pinned to 1.0.0.",
                "weka (>=3.8.0), " + ECHO_PKG + " (>=1.0.0)",
                depZip100.toUri().toURL().toExternalForm());
        packageZip(depZip100, depProps100, depJar);

        Path depZip110 = archivesDir.resolve("offlineDepPkg-1.1.0.zip");
        String depProps110 = descriptionProps(
                DEP_PKG,
                "1.1.0",
                "Offline Dependent Package",
                "Classification",
                "Dependent package latest version 1.1.0.",
                "weka (>=3.8.0), " + ECHO_PKG + " (>=1.0.0)",
                depZip110.toUri().toURL().toExternalForm());
        packageZip(depZip110, depProps110, depJar);

        // Build simulated local repCache.
        Files.writeString(
                repCache.resolve("packageList.txt"),
                ECHO_PKG + "\n" + DEP_PKG + "\n",
                StandardCharsets.UTF_8);
        Files.writeString(
                repCache.resolve("packageListWithVersion.txt"),
                ECHO_PKG + "=1.0.0\n" + DEP_PKG + "=1.1.0\n",
                StandardCharsets.UTF_8);
        Files.writeString(repCache.resolve("numPackages.txt"), "2\n", StandardCharsets.UTF_8);
        Files.writeString(repCache.resolve("forcedRefreshCount.txt"), "0\n", StandardCharsets.UTF_8);

        Path echoMetaDir = repCache.resolve(ECHO_PKG);
        Files.createDirectories(echoMetaDir);
        Files.writeString(echoMetaDir.resolve("versions.txt"), "1.0.0\n", StandardCharsets.UTF_8);
        Files.writeString(echoMetaDir.resolve("1.0.0.props"), echoRepoProps100, StandardCharsets.UTF_8);
        Files.writeString(echoMetaDir.resolve("Latest.props"), echoRepoProps100, StandardCharsets.UTF_8);

        Path depMetaDir = repCache.resolve(DEP_PKG);
        Files.createDirectories(depMetaDir);
        Files.writeString(depMetaDir.resolve("versions.txt"), "1.1.0\n1.0.0\n", StandardCharsets.UTF_8);
        Files.writeString(depMetaDir.resolve("1.0.0.props"), depProps100, StandardCharsets.UTF_8);
        Files.writeString(depMetaDir.resolve("1.1.0.props"), depProps110, StandardCharsets.UTF_8);
        Files.writeString(depMetaDir.resolve("Latest.props"), depProps110, StandardCharsets.UTF_8);

        return new TestEnvironment(wekaHome, repCache, echoZip, depZip100, depZip110);
    }

    static void addUnreachableRemotePackageToCache(Path repCache, String pkgName) throws IOException {
        Path pkgMetaDir = repCache.resolve(pkgName);
        Files.createDirectories(pkgMetaDir);
        String props = descriptionProps(
                pkgName,
                "1.0.0",
                "Unreachable Remote Package",
                "Classification",
                "Test package pointing to an uncontactable URL.",
                "weka (>=3.8.0)",
                "http://127.0.0.1:1/unreachable.zip");
        Files.writeString(pkgMetaDir.resolve("versions.txt"), "1.0.0\n", StandardCharsets.UTF_8);
        Files.writeString(pkgMetaDir.resolve("1.0.0.props"), props, StandardCharsets.UTF_8);
        Files.writeString(pkgMetaDir.resolve("Latest.props"), props, StandardCharsets.UTF_8);

        String existingList = Files.readString(repCache.resolve("packageList.txt"), StandardCharsets.UTF_8);
        if (!existingList.contains(pkgName)) {
            Files.writeString(
                    repCache.resolve("packageList.txt"),
                    existingList + pkgName + "\n",
                    StandardCharsets.UTF_8);
        }
    }

    static Path copyIrisDataset(Path targetDir) throws IOException {
        Path target = targetDir.resolve("iris.arff");
        try (InputStream in = OfflinePackageTestSupport.class.getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }

    private static Path compileAndJar(
            Path workDir, String fqcn, String sourceCode, Path targetJar) throws IOException {
        Path srcDir = workDir.resolve("src");
        Path classesDir = workDir.resolve("classes");
        Files.createDirectories(srcDir);
        Files.createDirectories(classesDir);

        Path sourceFile = srcDir.resolve(fqcn.replace('.', '/') + ".java");
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, sourceCode, StandardCharsets.UTF_8);

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("System JavaCompiler is unavailable in test runtime");
        }
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fileManager =
                compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            Iterable<? extends JavaFileObject> units =
                    fileManager.getJavaFileObjectsFromFiles(List.of(sourceFile.toFile()));
            List<String> options = List.of(
                    "-d", classesDir.toString(),
                    "-classpath", System.getProperty("java.class.path", ""));
            Boolean ok = compiler.getTask(
                    null, fileManager, diagnostics, options, null, units).call();
            if (!Boolean.TRUE.equals(ok)) {
                throw new IllegalStateException(
                        "Failed compiling synthetic package class " + fqcn + ": "
                                + diagnostics.getDiagnostics());
            }
        }

        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        try (JarOutputStream jarOut = new JarOutputStream(Files.newOutputStream(targetJar), manifest);
             Stream<Path> files = Files.walk(classesDir)) {
            for (Path classFile : files.filter(Files::isRegularFile).sorted().toList()) {
                String entryName = classesDir.relativize(classFile).toString().replace('\\', '/');
                jarOut.putNextEntry(new JarEntry(entryName));
                Files.copy(classFile, jarOut);
                jarOut.closeEntry();
            }
        }
        return targetJar;
    }

    private static void packageZip(Path zipFile, String descriptionPropsContent, Path jarFile)
            throws IOException {
        try (ZipOutputStream zipOut = new ZipOutputStream(Files.newOutputStream(zipFile))) {
            zipOut.putNextEntry(new ZipEntry("Description.props"));
            zipOut.write(descriptionPropsContent.getBytes(StandardCharsets.UTF_8));
            zipOut.closeEntry();

            zipOut.putNextEntry(new ZipEntry(jarFile.getFileName().toString()));
            Files.copy(jarFile, zipOut);
            zipOut.closeEntry();
        }
    }

    private static String descriptionProps(
            String name,
            String version,
            String title,
            String category,
            String description,
            String depends,
            String packageUrl) {
        StringBuilder sb = new StringBuilder();
        sb.append("PackageName=").append(name).append('\n');
        sb.append("Version=").append(version).append('\n');
        sb.append("Date=2026-12-07\n");
        sb.append("Title=").append(title).append('\n');
        sb.append("Category=").append(category).append('\n');
        sb.append("Author=Waka Offline Test\n");
        sb.append("Maintainer=Waka Offline Test\n");
        sb.append("License=GPL 3.0\n");
        sb.append("Description=").append(description).append('\n');
        sb.append("Depends=").append(depends).append('\n');
        if (packageUrl != null && !packageUrl.isBlank()) {
            sb.append("PackageURL=").append(packageUrl).append('\n');
        }
        return sb.toString();
    }

    private static String echoClassifierSource() {
        return """
                package waka.testpkg;

                import java.util.Collections;
                import java.util.Enumeration;
                import java.util.Vector;

                import weka.classifiers.AbstractClassifier;
                import weka.core.Capabilities;
                import weka.core.Instance;
                import weka.core.Instances;
                import weka.core.Option;
                import weka.core.Utils;

                public class OfflineEchoClassifier extends AbstractClassifier {
                    private static final long serialVersionUID = 1L;
                    private int k = 3;
                    private int numClasses = 1;
                    private int majorityClass = 0;

                    public OfflineEchoClassifier() {
                    }

                    public String globalInfo() {
                        return "Offline echo classifier for Waka package tests.";
                    }

                    public int getK() {
                        return k;
                    }

                    public void setK(int k) {
                        this.k = k;
                    }

                    @Override
                    public Capabilities getCapabilities() {
                        Capabilities result = super.getCapabilities();
                        result.disableAll();
                        result.enable(Capabilities.Capability.NOMINAL_ATTRIBUTES);
                        result.enable(Capabilities.Capability.NUMERIC_ATTRIBUTES);
                        result.enable(Capabilities.Capability.MISSING_VALUES);
                        result.enable(Capabilities.Capability.NOMINAL_CLASS);
                        result.enable(Capabilities.Capability.MISSING_CLASS_VALUES);
                        return result;
                    }

                    @Override
                    public void buildClassifier(Instances data) throws Exception {
                        getCapabilities().testWithFail(data);
                        numClasses = Math.max(1, data.numClasses());
                        int[] counts = new int[numClasses];
                        for (int i = 0; i < data.numInstances(); i++) {
                            Instance inst = data.instance(i);
                            if (!inst.classIsMissing()) {
                                int cls = (int) inst.classValue();
                                if (cls >= 0 && cls < numClasses) {
                                    counts[cls]++;
                                }
                            }
                        }
                        majorityClass = 0;
                        for (int c = 1; c < numClasses; c++) {
                            if (counts[c] > counts[majorityClass]) {
                                majorityClass = c;
                            }
                        }
                    }

                    @Override
                    public double[] distributionForInstance(Instance instance) throws Exception {
                        double[] dist = new double[numClasses];
                        dist[majorityClass] = 1.0;
                        return dist;
                    }

                    @Override
                    public Enumeration<Option> listOptions() {
                        Vector<Option> opts = new Vector<>();
                        opts.add(new Option("\\tEcho factor K (default 3).", "K", 1, "-K <int>"));
                        opts.addAll(Collections.list(super.listOptions()));
                        return opts.elements();
                    }

                    @Override
                    public void setOptions(String[] options) throws Exception {
                        String kStr = Utils.getOption('K', options);
                        k = kStr.isEmpty() ? 3 : Integer.parseInt(kStr);
                        super.setOptions(options);
                    }

                    @Override
                    public String[] getOptions() {
                        Vector<String> opts = new Vector<>();
                        opts.add("-K");
                        opts.add(Integer.toString(k));
                        Collections.addAll(opts, super.getOptions());
                        return opts.toArray(String[]::new);
                    }

                    @Override
                    public String toString() {
                        return "OfflineEchoClassifier (-K " + k + ", majorityClass=" + majorityClass + ")";
                    }

                    public static void main(String[] args) {
                        runClassifier(new OfflineEchoClassifier(), args);
                    }
                }
                """;
    }

    private static String depClassifierSource() {
        return """
                package waka.testpkg;

                import weka.classifiers.AbstractClassifier;
                import weka.core.Capabilities;
                import weka.core.Instance;
                import weka.core.Instances;

                public class OfflineDepClassifier extends AbstractClassifier {
                    private static final long serialVersionUID = 1L;
                    private int numClasses = 1;

                    public OfflineDepClassifier() {
                    }

                    @Override
                    public Capabilities getCapabilities() {
                        Capabilities result = super.getCapabilities();
                        result.disableAll();
                        result.enable(Capabilities.Capability.NOMINAL_ATTRIBUTES);
                        result.enable(Capabilities.Capability.NUMERIC_ATTRIBUTES);
                        result.enable(Capabilities.Capability.NOMINAL_CLASS);
                        return result;
                    }

                    @Override
                    public void buildClassifier(Instances data) throws Exception {
                        getCapabilities().testWithFail(data);
                        numClasses = Math.max(1, data.numClasses());
                    }

                    @Override
                    public double[] distributionForInstance(Instance instance) throws Exception {
                        double[] dist = new double[numClasses];
                        dist[0] = 1.0;
                        return dist;
                    }
                }
                """;
    }
}
