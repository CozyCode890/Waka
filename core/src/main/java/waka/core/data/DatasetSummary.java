package waka.core.data;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Immutable overview of a dataset registered in {@link DatasetStore}.
 */
public record DatasetSummary(
        DatasetId id,
        String relationName,
        String displayName,
        Path sourcePath,
        String fingerprint,
        int numInstances,
        int numAttributes,
        int classIndex,
        List<AttributeSummary> attributes) {

    public DatasetSummary {
        Objects.requireNonNull(id, "id");
        relationName = relationName == null ? "" : relationName;
        displayName = displayName == null ? "" : displayName;
        Objects.requireNonNull(fingerprint, "fingerprint");
        attributes = attributes == null ? List.of() : List.copyOf(attributes);
    }
}
