package waka.core.packages;

import java.util.List;
import java.util.Objects;

/**
 * UI-independent metadata and runtime status snapshot for a Weka package.
 */
public record PackageInfo(
        String name,
        String title,
        String category,
        String author,
        String license,
        String description,
        String installedVersion,
        String latestVersion,
        List<String> availableVersions,
        PackageState state,
        boolean loadAtStartup,
        List<PackageDependency> dependencies,
        List<String> providedClasses) {

    public PackageInfo {
        Objects.requireNonNull(name, "name");
        name = name.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        title = title == null ? "" : title.trim();
        category = category == null ? "" : category.trim();
        author = author == null ? "" : author.trim();
        license = license == null ? "" : license.trim();
        description = description == null ? "" : description.trim();
        installedVersion = installedVersion == null ? "" : installedVersion.trim();
        latestVersion = latestVersion == null ? "" : latestVersion.trim();
        availableVersions = availableVersions == null ? List.of() : List.copyOf(availableVersions);
        Objects.requireNonNull(state, "state");
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        providedClasses = providedClasses == null ? List.of() : List.copyOf(providedClasses);
    }
}
