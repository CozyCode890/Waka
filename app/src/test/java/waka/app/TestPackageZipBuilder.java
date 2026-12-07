package waka.app;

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
 * Builds synthetic Weka package archives ({@code .zip}) and seeds an offline {@code repCache}
 * inside a temporary {@code wekaHome} so GUI package tests run 100% offline.
 */
final class TestPackageZipBuilder {

    static final String ECHO_PKG = "offlineEchoPkg";
    static final String ECHO_CLASS = "waka.testpkg.OfflineEchoClassifier";

    static final String DEP_PKG = "offlineDepPkg";
    static final String DEP_CLASS = "waka.testpkg.OfflineDepClassifier";

    static final String THIRD_PKG = "offlineThirdPkg";
    static final String THIRD_CLASS = "waka.testpkg.OfflineThirdClassifier";

    static final String LOCAL_PKG = "offlineLocalPkg";
    static final String LOCAL_CLASS = "waka.testpkg.OfflineLocalClassifier";

    record SeededEnvironment(
            Path wekaHome,
            Path repCacheDir,
            Path echoZip,
            Path depZip100,
            Path depZip110,
            Path thirdZip,
            Path localOnlyZip) {
    }

    private TestPackageZipBuilder() {
    }

    static SeededEnvironment seedOfflineEnvironment(Path wekaHome, Path workDir) throws IOException {
        Path repCache = wekaHome.resolve("repCache");
        Path archivesDir = workDir.resolve("archives");
        Path buildRoot = workDir.resolve("pkg-build");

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
        String echoProps100 = descriptionProps(
                ECHO_PKG,
                "1.0.0",
                "Offline Echo Classifier",
                "Classification",
                "Synthetic test classifier for offline UI package tests.",
                "weka (>=3.8.0)",
                echoZip.toUri().toURL().toExternalForm());
        packageZip(echoZip, echoProps100, echoJar);

        Path depJar = compileAndJar(
                buildRoot.resolve("dep"),
                DEP_CLASS,
                simpleClassifierSource("OfflineDepClassifier", "Offline dep classifier."),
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

        Path thirdJar = compileAndJar(
                buildRoot.resolve("third"),
                THIRD_CLASS,
                simpleClassifierSource("OfflineThirdClassifier", "Available repository classifier."),
                archivesDir.resolve("offlineThirdPkg.jar"));
        Path thirdZip = archivesDir.resolve("offlineThirdPkg-1.0.0.zip");
        String thirdProps100 = descriptionProps(
                THIRD_PKG,
                "1.0.0",
                "Offline Available Classifier",
                "Classification",
                "Repository package left available for 3-state filter verification.",
                "weka (>=3.8.0)",
                thirdZip.toUri().toURL().toExternalForm());
        packageZip(thirdZip, thirdProps100, thirdJar);

        Path localJar = compileAndJar(
                buildRoot.resolve("local"),
                LOCAL_CLASS,
                simpleClassifierSource("OfflineLocalClassifier", "Local-only ZIP classifier."),
                archivesDir.resolve("offlineLocalPkg.jar"));
        Path localZip = archivesDir.resolve("offlineLocalPkg-1.0.0.zip");
        String localProps100 = descriptionProps(
                LOCAL_PKG,
                "1.0.0",
                "Offline Local ZIP Package",
                "Classification",
                "Local archive package not listed in repCache.",
                "weka (>=3.8.0)",
                null);
        packageZip(localZip, localProps100, localJar);

        Files.writeString(
                repCache.resolve("packageList.txt"),
                ECHO_PKG + "\n" + DEP_PKG + "\n" + THIRD_PKG + "\n",
                StandardCharsets.UTF_8);
        Files.writeString(
                repCache.resolve("packageListWithVersion.txt"),
                ECHO_PKG + "=1.0.0\n" + DEP_PKG + "=1.1.0\n" + THIRD_PKG + "=1.0.0\n",
                StandardCharsets.UTF_8);
        Files.writeString(repCache.resolve("numPackages.txt"), "3\n", StandardCharsets.UTF_8);
        Files.writeString(repCache.resolve("forcedRefreshCount.txt"), "0\n", StandardCharsets.UTF_8);

        writeRepoPackageMeta(repCache, ECHO_PKG, List.of("1.0.0"), List.of(echoProps100), echoProps100);
        writeRepoPackageMeta(
                repCache,
                DEP_PKG,
                List.of("1.1.0", "1.0.0"),
                List.of(depProps110, depProps100),
                depProps110);
        writeRepoPackageMeta(repCache, THIRD_PKG, List.of("1.0.0"), List.of(thirdProps100), thirdProps100);

        return new SeededEnvironment(wekaHome, repCache, echoZip, depZip100, depZip110, thirdZip, localZip);
    }

    static Path copyIrisDataset(Path targetDir) throws IOException {
        Path target = targetDir.resolve("iris.arff");
        try (InputStream in = TestPackageZipBuilder.class.getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
        return target;
    }

    private static void writeRepoPackageMeta(
            Path repCache,
            String pkgName,
            List<String> versions,
            List<String> versionProps,
            String latestProps)
            throws IOException {
        Path pkgMetaDir = repCache.resolve(pkgName);
        Files.createDirectories(pkgMetaDir);
        Files.writeString(
                pkgMetaDir.resolve("versions.txt"),
                String.join("\n", versions) + "\n",
                StandardCharsets.UTF_8);
        for (int i = 0; i < versions.size(); i++) {
            Files.writeString(
                    pkgMetaDir.resolve(versions.get(i) + ".props"),
                    versionProps.get(i),
                    StandardCharsets.UTF_8);
        }
        Files.writeString(pkgMetaDir.resolve("Latest.props"), latestProps, StandardCharsets.UTF_8);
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
                        return "Offline echo classifier for Waka package UI tests.";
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

    private static String simpleClassifierSource(String className, String info) {
        return """
                package waka.testpkg;

                import weka.classifiers.AbstractClassifier;
                import weka.core.Capabilities;
                import weka.core.Instance;
                import weka.core.Instances;

                public class %s extends AbstractClassifier {
                    private static final long serialVersionUID = 1L;
                    private int numClasses = 1;

                    public %s() {
                    }

                    public String globalInfo() {
                        return "%s";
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

                    @Override
                    public String toString() {
                        return "%s";
                    }
                }
                """.formatted(className, className, info, className);
    }
}
