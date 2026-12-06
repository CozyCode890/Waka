package waka.core.data;

import java.util.Objects;

/**
 * Opaque identifier for a dataset managed inside {@link DatasetStore}.
 *
 * <p>Allows {@code waka.app} to reference loaded datasets without importing {@code weka.*}.
 */
public record DatasetId(String value) {

    public DatasetId {
        Objects.requireNonNull(value, "value");
        if (value.isBlank()) {
            throw new IllegalArgumentException("DatasetId value must not be blank");
        }
    }
}
