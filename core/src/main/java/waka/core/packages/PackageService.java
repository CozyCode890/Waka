package waka.core.packages;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * UI-free service wrapping Weka's package manager and isolated package classloader lifecycle.
 */
public interface PackageService extends AutoCloseable {

    CompletableFuture<Void> loadInstalledPackages();

    PackageEnvironmentInfo environmentInfo();

    List<PackageInfo> listPackages();

    Optional<PackageInfo> findPackage(String name);

    DependencyPreview previewInstall(String name, String version);

    CompletableFuture<PackageInfo> installFromRepository(String name, String version);

    CompletableFuture<PackageInfo> installFromArchive(Path zipFile);

    CompletableFuture<Void> uninstallPackage(String name);

    CompletableFuture<PackageInfo> setPackageLoaded(String name, boolean load);

    CompletableFuture<Void> refreshRepositoryCache();

    AutoCloseable addEventListener(Consumer<PackageEvent> listener);

    AutoCloseable addLogSink(PackageLogSink sink);

    @Override
    void close();
}
