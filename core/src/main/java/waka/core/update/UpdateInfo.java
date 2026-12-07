package waka.core.update;

import java.util.Objects;

/**
 * Result of checking GitHub Releases for a newer Waka version.
 *
 * @param currentVersion running application version
 * @param latestVersion latest version published on GitHub Releases
 * @param releaseUrl HTML URL of the latest release page
 * @param publishedAt ISO-8601 publication timestamp from GitHub, or empty when absent
 * @param updateAvailable {@code true} when {@code latestVersion} is newer than {@code currentVersion}
 */
public record UpdateInfo(
        String currentVersion,
        String latestVersion,
        String releaseUrl,
        String publishedAt,
        boolean updateAvailable) {

    public UpdateInfo {
        Objects.requireNonNull(currentVersion, "currentVersion");
        Objects.requireNonNull(latestVersion, "latestVersion");
        releaseUrl = releaseUrl == null ? "" : releaseUrl;
        publishedAt = publishedAt == null ? "" : publishedAt;
    }
}
