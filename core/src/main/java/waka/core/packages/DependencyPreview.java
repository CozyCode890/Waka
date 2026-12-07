package waka.core.packages;

import java.util.List;
import java.util.Objects;

/**
 * Dependency resolution and compatibility preview computed prior to installing a package version.
 */
public record DependencyPreview(
        String targetPackage,
        String targetVersion,
        List<PackageDependency> toInstall,
        List<PackageDependency> alreadySatisfied,
        List<String> conflicts,
        List<String> warnings) {

    public DependencyPreview {
        Objects.requireNonNull(targetPackage, "targetPackage");
        targetPackage = targetPackage.trim();
        if (targetPackage.isEmpty()) {
            throw new IllegalArgumentException("targetPackage must not be blank");
        }
        targetVersion = targetVersion == null ? "" : targetVersion.trim();
        toInstall = toInstall == null ? List.of() : List.copyOf(toInstall);
        alreadySatisfied = alreadySatisfied == null ? List.of() : List.copyOf(alreadySatisfied);
        conflicts = conflicts == null ? List.of() : List.copyOf(conflicts);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}
