package waka.core.packages;

/**
 * Runtime and installation state of a Weka package managed by {@link PackageService}.
 */
public enum PackageState {
    /** Installed locally and currently loaded in the Weka package classloader. */
    INSTALLED_LOADED,
    /** Installed locally on disk but currently unloaded / disabled. */
    INSTALLED_NOT_LOADED,
    /** Available in the repository cache and not installed locally. */
    AVAILABLE
}
