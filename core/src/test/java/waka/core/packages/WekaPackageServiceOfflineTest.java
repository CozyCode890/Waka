package waka.core.packages;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import waka.core.WakaPaths;
import waka.core.data.DatasetSummary;
import waka.core.engine.DefaultWekaEngine;
import waka.core.engine.EvalConfig;
import waka.core.engine.ExecutionMode;
import waka.core.engine.RunHandle;
import waka.core.engine.RunRequest;
import waka.core.engine.RunResult;
import waka.core.engine.RunStatus;
import waka.core.engine.TaskKind;
import waka.core.engine.TerminalHandle;
import waka.core.engine.TerminalRunner;
import waka.core.options.OptionCatalog;
import waka.core.options.OptionKind;
import waka.core.options.OptionsModel;
import waka.core.options.SchemeCategory;
import waka.core.options.SchemeDescriptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WekaPackageServiceOfflineTest {

    private String prevWakaHome;
    private String prevWekaHome;
    private String prevWakaOffline;
    private String prevWekaOffline;

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @AfterEach
    void restoreProperties() {
        OptionCatalog.clearPackageSchemes();
        restoreProperty(WakaPaths.WEKA_HOME_PROPERTY, prevWakaHome);
        restoreProperty("WEKA_HOME", prevWekaHome);
        restoreProperty(WakaPaths.OFFLINE_PROPERTY, prevWakaOffline);
        restoreProperty("weka.packageManager.offline", prevWekaOffline);
    }

    private void pinIsolatedSystemProperties(Path wekaHome) {
        prevWakaHome = System.getProperty(WakaPaths.WEKA_HOME_PROPERTY);
        prevWekaHome = System.getProperty("WEKA_HOME");
        prevWakaOffline = System.getProperty(WakaPaths.OFFLINE_PROPERTY);
        prevWekaOffline = System.getProperty("weka.packageManager.offline");

        System.setProperty(WakaPaths.WEKA_HOME_PROPERTY, wekaHome.toString());
        System.setProperty("WEKA_HOME", wekaHome.toString());
        System.setProperty(WakaPaths.OFFLINE_PROPERTY, "true");
        System.setProperty("weka.packageManager.offline", "true");
    }

    @Test
    void installsHotLoadsRunsBothEnginesAndUninstallsCompletelyOffline(@TempDir Path tempDir)
            throws Exception {
        OfflinePackageTestSupport.TestEnvironment env =
                OfflinePackageTestSupport.createOfflineEnvironment(tempDir);
        pinIsolatedSystemProperties(env.wekaHome());

        List<String> logs = new CopyOnWriteArrayList<>();
        List<PackageEvent> events = new CopyOnWriteArrayList<>();

        try (WekaPackageService service = new WekaPackageService(env.wekaHome(), true);
             AutoCloseable logReg = service.addLogSink(logs::add);
             AutoCloseable evtReg = service.addEventListener(events::add)) {

            PackageEnvironmentInfo envInfo = service.environmentInfo();
            assertEquals(env.wekaHome().toAbsolutePath().normalize(), envInfo.wekaHome());
            assertTrue(envInfo.offlineMode());
            assertEquals("true", envInfo.effectiveProps().get(WakaPaths.OFFLINE_PROPERTY));

            service.loadInstalledPackages().get(15, TimeUnit.SECONDS);
            service.refreshRepositoryCache().get(15, TimeUnit.SECONDS);

            // (2) Initially AVAILABLE in simulated repCache
            PackageInfo echoAvail = service.findPackage(OfflinePackageTestSupport.ECHO_PKG).orElseThrow();
            assertEquals(PackageState.AVAILABLE, echoAvail.state());
            assertFalse(echoAvail.loadAtStartup());

            PackageInfo depAvail = service.findPackage(OfflinePackageTestSupport.DEP_PKG).orElseThrow();
            assertEquals(PackageState.AVAILABLE, depAvail.state());
            assertEquals("1.1.0", depAvail.latestVersion());
            assertTrue(depAvail.availableVersions().contains("1.0.0"));
            assertTrue(depAvail.availableVersions().contains("1.1.0"));

            // (3) previewInstall lists offlineEchoPkg in toInstall before it is installed
            DependencyPreview previewBefore =
                    service.previewInstall(OfflinePackageTestSupport.DEP_PKG, "1.0.0");
            assertEquals(OfflinePackageTestSupport.DEP_PKG, previewBefore.targetPackage());
            assertEquals("1.0.0", previewBefore.targetVersion());
            assertTrue(previewBefore.conflicts().isEmpty());
            assertTrue(
                    previewBefore.toInstall().stream()
                            .anyMatch(d -> OfflinePackageTestSupport.ECHO_PKG.equals(d.packageName())
                                    && !d.satisfied()),
                    "Expected offlineEchoPkg in toInstall, got: " + previewBefore.toInstall());

            // (6) Install local archive -> INSTALLED_LOADED and hot-registered in OptionCatalog
            PackageInfo installedEcho =
                    service.installFromArchive(env.echoZip()).get(15, TimeUnit.SECONDS);
            assertEquals(PackageState.INSTALLED_LOADED, installedEcho.state());
            assertEquals("1.0.0", installedEcho.installedVersion());
            assertTrue(installedEcho.loadAtStartup());
            assertTrue(installedEcho.providedClasses().contains(OfflinePackageTestSupport.ECHO_CLASS));

            List<SchemeDescriptor> classifiers = OptionCatalog.schemesFor(SchemeCategory.CLASSIFIER);
            assertTrue(classifiers.stream()
                    .anyMatch(s -> OfflinePackageTestSupport.ECHO_CLASS.equals(s.className())));
            assertEquals("weka.classifiers.trees.J48",
                    OptionCatalog.defaultSchemeFor(SchemeCategory.CLASSIFIER).className());
            assertEquals(6, OptionCatalog.builtinSchemes().size());
            assertTrue(OptionCatalog.allSchemes().stream()
                    .anyMatch(s -> OfflinePackageTestSupport.ECHO_CLASS.equals(s.className())));

            SchemeDescriptor echoDesc = OptionCatalog.describe(OfflinePackageTestSupport.ECHO_CLASS);
            assertEquals(OptionKind.INT, echoDesc.findOption("K").orElseThrow().kind());
            OptionsModel echoModel = new OptionsModel(echoDesc);
            echoModel.setValue("K", "7");
            assertTrue(echoModel.toOptionString().contains("-K 7"));
            assertTrue(echoModel.applyOptionString("-K 9").isEmpty());
            assertEquals("9", echoModel.valueOf("K"));

            // previewInstall after offlineEchoPkg is installed shows it in alreadySatisfied
            DependencyPreview previewAfter =
                    service.previewInstall(OfflinePackageTestSupport.DEP_PKG, "1.0.0");
            assertTrue(previewAfter.toInstall().isEmpty(),
                    "Expected empty toInstall once dependency is installed, got: " + previewAfter.toInstall());
            assertTrue(previewAfter.alreadySatisfied().stream()
                    .anyMatch(d -> OfflinePackageTestSupport.ECHO_PKG.equals(d.packageName())
                            && d.satisfied()));

            // (7) Execute OfflineEchoClassifier on iris.arff in-process and subprocess
            Path irisPath = OfflinePackageTestSupport.copyIrisDataset(tempDir);
            try (DefaultWekaEngine engine = new DefaultWekaEngine()) {
                DatasetSummary summary = engine.loadDataset(irisPath).get(15, TimeUnit.SECONDS);
                for (ExecutionMode mode : List.of(ExecutionMode.IN_PROCESS, ExecutionMode.SUBPROCESS)) {
                    RunRequest req = new RunRequest(
                            "pkg-run-" + mode.name(),
                            TaskKind.CLASSIFY,
                            summary.id(),
                            OfflinePackageTestSupport.ECHO_CLASS,
                            "-K 5",
                            "",
                            "",
                            summary.classIndex(),
                            new EvalConfig("TRAINING_SET", 10, 66.0, 1, null, List.of()),
                            mode);
                    RunHandle handle = engine.execute(req, progress -> {});
                    RunResult runResult = handle.future().get(30, TimeUnit.SECONDS);
                    assertEquals(RunStatus.COMPLETED, runResult.status(),
                            "Run failed in " + mode + ": " + runResult.errorMessage());
                    assertTrue(runResult.verbatimOutput().contains("OfflineEchoClassifier (-K 5"),
                            "Missing model output in " + mode + ": " + runResult.verbatimOutput());
                    assertNotNull(runResult.metrics().get("accuracyPct"));
                }
            }

            // (9) TerminalRunner executes `weka waka.testpkg.OfflineEchoClassifier -h`
            try (TerminalRunner terminal = new TerminalRunner()) {
                List<String> stdout = new CopyOnWriteArrayList<>();
                List<String> stderr = new CopyOnWriteArrayList<>();
                TerminalHandle termHandle = terminal.run(
                        "weka " + OfflinePackageTestSupport.ECHO_CLASS + " -h",
                        tempDir,
                        stdout::add,
                        stderr::add);
                int exitCode = termHandle.exitCode().get(20, TimeUnit.SECONDS);
                String combined = String.join("\n", stdout) + "\n" + String.join("\n", stderr);
                assertEquals(0, exitCode, "Terminal output: " + combined);
                assertTrue(combined.contains("-K"), "Expected -K option in terminal help: " + combined);
            }

            // (2) Toggle unload -> INSTALLED_NOT_LOADED and removed from OptionCatalog
            PackageInfo unloaded = service
                    .setPackageLoaded(OfflinePackageTestSupport.ECHO_PKG, false)
                    .get(15, TimeUnit.SECONDS);
            assertEquals(PackageState.INSTALLED_NOT_LOADED, unloaded.state());
            assertFalse(unloaded.loadAtStartup());
            assertFalse(OptionCatalog.schemesFor(SchemeCategory.CLASSIFIER).stream()
                    .anyMatch(s -> OfflinePackageTestSupport.ECHO_CLASS.equals(s.className())));

            // Toggle reload -> INSTALLED_LOADED and back in OptionCatalog
            PackageInfo reloaded = service
                    .setPackageLoaded(OfflinePackageTestSupport.ECHO_PKG, true)
                    .get(15, TimeUnit.SECONDS);
            assertEquals(PackageState.INSTALLED_LOADED, reloaded.state());
            assertTrue(reloaded.loadAtStartup());
            assertTrue(OptionCatalog.schemesFor(SchemeCategory.CLASSIFIER).stream()
                    .anyMatch(s -> OfflinePackageTestSupport.ECHO_CLASS.equals(s.className())));

            // (8) Uninstall closes classloader cleanly on Windows and removes from OptionCatalog
            service.uninstallPackage(OfflinePackageTestSupport.ECHO_PKG).get(15, TimeUnit.SECONDS);
            assertFalse(Files.exists(env.wekaHome().resolve("packages").resolve(OfflinePackageTestSupport.ECHO_PKG)));
            assertFalse(OptionCatalog.schemesFor(SchemeCategory.CLASSIFIER).stream()
                    .anyMatch(s -> OfflinePackageTestSupport.ECHO_CLASS.equals(s.className())));
            assertThrows(IllegalArgumentException.class,
                    () -> OptionCatalog.describe(OfflinePackageTestSupport.ECHO_CLASS));

            // (5) Log sink and event listeners received activity
            assertFalse(logs.isEmpty(), "Expected PackageLogSink to receive log lines");
            assertTrue(events.stream().anyMatch(e -> e.kind() == PackageEvent.Kind.LOADED));
            assertTrue(events.stream().anyMatch(e -> e.kind() == PackageEvent.Kind.CACHE_REFRESHED));
            assertTrue(events.stream().anyMatch(e -> e.kind() == PackageEvent.Kind.INSTALLED));
            assertTrue(events.stream().anyMatch(e -> e.kind() == PackageEvent.Kind.LOAD_STATUS_CHANGED));
            assertTrue(events.stream().anyMatch(e -> e.kind() == PackageEvent.Kind.UNINSTALLED));
        }
    }

    @Test
    void pinsSpecificVersionAndPersistsNotLoadedAcrossRestartAndBlocksNetwork(@TempDir Path tempDir)
            throws Exception {
        OfflinePackageTestSupport.TestEnvironment env =
                OfflinePackageTestSupport.createOfflineEnvironment(tempDir);
        OfflinePackageTestSupport.addUnreachableRemotePackageToCache(env.repCacheDir(), "remoteOnlyPkg");
        pinIsolatedSystemProperties(env.wekaHome());

        // (4) Pin version 1.0.0 when 1.1.0 exists in repCache, plus automatic dependency install
        try (WekaPackageService svc1 = new WekaPackageService(env.wekaHome(), true)) {
            svc1.loadInstalledPackages().get(15, TimeUnit.SECONDS);

            PackageInfo installedDep = svc1
                    .installFromRepository(OfflinePackageTestSupport.DEP_PKG, "1.0.0")
                    .get(20, TimeUnit.SECONDS);
            assertEquals("1.0.0", installedDep.installedVersion());
            assertEquals("1.1.0", installedDep.latestVersion());
            assertEquals(PackageState.INSTALLED_LOADED, installedDep.state());

            PackageInfo depTarget = svc1.findPackage(OfflinePackageTestSupport.ECHO_PKG).orElseThrow();
            assertEquals(PackageState.INSTALLED_LOADED, depTarget.state());

            // (1) Attempting to install an http:// package in offline mode fails without network
            ExecutionException offlineErr = assertThrows(
                    ExecutionException.class,
                    () -> svc1.installFromRepository("remoteOnlyPkg", "1.0.0").get(10, TimeUnit.SECONDS));
            assertTrue(offlineErr.getCause().getMessage().toLowerCase(Locale.ROOT).contains("offline"));

            // Unload offlineDepPkg so it stays INSTALLED_NOT_LOADED across simulated restart
            svc1.setPackageLoaded(OfflinePackageTestSupport.DEP_PKG, false).get(15, TimeUnit.SECONDS);
        }

        // Simulate restart with fresh service on the same WEKA_HOME
        try (WekaPackageService svc2 = new WekaPackageService(env.wekaHome(), true)) {
            svc2.loadInstalledPackages().get(15, TimeUnit.SECONDS);

            PackageInfo depAfterRestart = svc2.findPackage(OfflinePackageTestSupport.DEP_PKG).orElseThrow();
            assertEquals(PackageState.INSTALLED_NOT_LOADED, depAfterRestart.state());
            assertFalse(depAfterRestart.loadAtStartup());
            assertEquals("1.0.0", depAfterRestart.installedVersion());

            PackageInfo echoAfterRestart = svc2.findPackage(OfflinePackageTestSupport.ECHO_PKG).orElseThrow();
            assertEquals(PackageState.INSTALLED_LOADED, echoAfterRestart.state());
            assertTrue(echoAfterRestart.loadAtStartup());
            assertTrue(OptionCatalog.schemesFor(SchemeCategory.CLASSIFIER).stream()
                    .anyMatch(s -> OfflinePackageTestSupport.ECHO_CLASS.equals(s.className())));
        }
    }

    private static void restoreProperty(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }
}
