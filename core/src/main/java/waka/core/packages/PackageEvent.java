package waka.core.packages;

import java.time.Instant;
import java.util.Objects;

/**
 * Change notification published by {@link PackageService} when package state or catalog changes.
 */
public record PackageEvent(
        Kind kind,
        String packageName,
        String version,
        Instant timestamp,
        String message) {

    /** Kinds of lifecycle changes emitted by {@link PackageService}. */
    public enum Kind {
        LOADED,
        CACHE_REFRESHED,
        INSTALLED,
        UNINSTALLED,
        LOAD_STATUS_CHANGED
    }

    public PackageEvent {
        Objects.requireNonNull(kind, "kind");
        packageName = packageName == null ? "" : packageName.trim();
        version = version == null ? "" : version.trim();
        timestamp = timestamp == null ? Instant.now() : timestamp;
        message = message == null ? "" : message.trim();
    }
}
