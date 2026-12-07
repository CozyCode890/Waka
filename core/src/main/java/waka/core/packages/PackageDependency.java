package waka.core.packages;

import java.util.Objects;

/**
 * Immutable summary of one package dependency and whether the current environment satisfies it.
 */
public record PackageDependency(
        String packageName,
        String versionConstraint,
        boolean satisfied,
        String installedVersion,
        String note) {

    public PackageDependency {
        Objects.requireNonNull(packageName, "packageName");
        packageName = packageName.trim();
        if (packageName.isEmpty()) {
            throw new IllegalArgumentException("packageName must not be blank");
        }
        versionConstraint = versionConstraint == null ? "" : versionConstraint.trim();
        installedVersion = installedVersion == null ? "" : installedVersion.trim();
        note = note == null ? "" : note.trim();
    }
}
