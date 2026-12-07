package waka.core.update;

import java.io.IOException;
import java.net.URI;
import java.util.Optional;

/**
 * Transport abstraction for fetching release metadata JSON so tests can stub GitHub responses
 * without opening network connections.
 */
@FunctionalInterface
public interface UpdateTransport {

    /**
     * Fetches JSON text from {@code endpoint}, returning {@link Optional#empty()} when no usable
     * payload (such as a non-2xx HTTP status or empty response) is available.
     */
    Optional<String> fetchJson(URI endpoint) throws IOException, InterruptedException;
}
