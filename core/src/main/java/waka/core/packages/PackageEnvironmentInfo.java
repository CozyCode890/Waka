package waka.core.packages;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Snapshot of effective Weka package directories, offline state, and active package properties.
 */
public record PackageEnvironmentInfo(
        Path wekaHome,
        Path packagesDir,
        Path repCacheDir,
        Path propertiesDir,
        boolean offlineMode,
        Map<String, String> effectiveProps) {

    public PackageEnvironmentInfo {
        Objects.requireNonNull(wekaHome, "wekaHome");
        Objects.requireNonNull(packagesDir, "packagesDir");
        Objects.requireNonNull(repCacheDir, "repCacheDir");
        Objects.requireNonNull(propertiesDir, "propertiesDir");
        if (effectiveProps == null || effectiveProps.isEmpty()) {
            effectiveProps = Map.of();
        } else {
            Map<String, String> copy = new LinkedHashMap<>(effectiveProps.size());
            for (Map.Entry<String, String> entry : effectiveProps.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    copy.put(entry.getKey(), entry.getValue());
                }
            }
            effectiveProps = Collections.unmodifiableMap(copy);
        }
    }
}
