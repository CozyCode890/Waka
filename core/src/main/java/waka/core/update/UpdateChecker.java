package waka.core.update;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import waka.core.AppMetadata;
import waka.core.WakaPaths;
import waka.core.json.Json;

/**
 * Fail-silent GitHub Releases update checker for {@code CozyCode890/Waka}.
 *
 * <p>Uses {@link HttpClient} with short timeouts and {@link Json} so update checks require no
 * third-party HTTP or JSON dependencies.
 */
public final class UpdateChecker {

    /** System property controlling startup update checks ({@code false} disables them). */
    public static final String ENABLED_PROPERTY = "waka.updateCheck";

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);
    private static final String SNAPSHOT_SUFFIX = "-SNAPSHOT";

    private final String currentVersion;
    private final URI endpoint;
    private final UpdateTransport transport;

    public UpdateChecker() {
        this(
                AppMetadata.APP_VERSION,
                URI.create(AppMetadata.GITHUB_LATEST_RELEASE_API),
                UpdateChecker::fetchHttpJson);
    }

    public UpdateChecker(String currentVersion, URI endpoint, UpdateTransport transport) {
        this.currentVersion = Objects.requireNonNull(currentVersion, "currentVersion");
        this.endpoint = Objects.requireNonNull(endpoint, "endpoint");
        this.transport = Objects.requireNonNull(transport, "transport");
    }

    /**
     * Returns {@code false} when {@code -Dwaka.updateCheck=false} is set or
     * {@link WakaPaths#isOfflineMode()} is enabled.
     */
    public static boolean isEnabledBySystemProperty() {
        if (WakaPaths.isOfflineMode()) {
            return false;
        }
        String raw = System.getProperty(ENABLED_PROPERTY);
        return raw == null || !"false".equalsIgnoreCase(raw.trim());
    }

    /**
     * Queries the configured release endpoint asynchronously, returning {@link Optional#empty()} on
     * any transport, HTTP status, or JSON parsing failure.
     */
    public CompletableFuture<Optional<UpdateInfo>> checkLatestAsync() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                Optional<String> json = transport.fetchJson(endpoint);
                if (json.isEmpty()) {
                    return Optional.empty();
                }
                return parseReleaseJson(currentVersion, json.get());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return Optional.empty();
            } catch (Exception ex) {
                return Optional.empty();
            }
        });
    }

    /**
     * Parses a GitHub Releases API JSON payload and compares its {@code tag_name} against
     * {@code currentVersion}.
     */
    public static Optional<UpdateInfo> parseReleaseJson(String currentVersion, String json) {
        if (currentVersion == null || currentVersion.isBlank() || json == null || json.isBlank()) {
            return Optional.empty();
        }
        Json.Value parsed;
        try {
            parsed = Json.parse(json);
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
        if (!(parsed instanceof Json.Obj obj)) {
            return Optional.empty();
        }
        if (obj.getBool("draft").orElse(false)) {
            return Optional.empty();
        }

        Optional<String> rawTag = obj.getString("tag_name");
        if (rawTag.isEmpty() || rawTag.get().isBlank()) {
            return Optional.empty();
        }

        String latestVersion = stripLeadingV(rawTag.get().trim());
        if (latestVersion.isEmpty()) {
            return Optional.empty();
        }

        boolean updateAvailable;
        try {
            updateAvailable = compareVersions(currentVersion, latestVersion) < 0;
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }

        String releaseUrl = obj.getString("html_url")
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .orElse(AppMetadata.GITHUB_RELEASES_URL);
        String publishedAt = obj.getString("published_at")
                .map(String::trim)
                .orElse("");

        return Optional.of(new UpdateInfo(
                currentVersion.trim(),
                latestVersion,
                releaseUrl,
                publishedAt,
                updateAvailable));
    }

    /**
     * Compares two {@code major.minor.patch} version strings numerically after stripping an
     * optional leading {@code 'v'} and trailing {@code "-SNAPSHOT"}.
     */
    public static int compareVersions(String left, String right) {
        int[] leftParts = parseSemVer(left);
        int[] rightParts = parseSemVer(right);
        for (int i = 0; i < 3; i++) {
            int cmp = Integer.compare(leftParts[i], rightParts[i]);
            if (cmp != 0) {
                return cmp;
            }
        }
        return 0;
    }

    private static int[] parseSemVer(String raw) {
        Objects.requireNonNull(raw, "version");
        String normalized = stripLeadingV(raw.trim());
        if (normalized.toUpperCase(Locale.ROOT).endsWith(SNAPSHOT_SUFFIX)) {
            normalized = normalized.substring(0, normalized.length() - SNAPSHOT_SUFFIX.length()).trim();
        }
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Version must not be blank");
        }
        String[] parts = normalized.split("\\.", -1);
        if (parts.length > 3) {
            throw new IllegalArgumentException("Expected major.minor.patch version: " + raw);
        }
        int[] numbers = new int[3];
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) {
                throw new IllegalArgumentException("Empty version component in: " + raw);
            }
            int value = Integer.parseInt(parts[i]);
            if (value < 0) {
                throw new IllegalArgumentException("Negative version component in: " + raw);
            }
            numbers[i] = value;
        }
        return numbers;
    }

    private static String stripLeadingV(String version) {
        if (version.startsWith("v") || version.startsWith("V")) {
            return version.substring(1).trim();
        }
        return version;
    }

    private static Optional<String> fetchHttpJson(URI endpoint)
            throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build()) {
            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(REQUEST_TIMEOUT)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", AppMetadata.APP_NAME + "/" + AppMetadata.APP_VERSION)
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(
                    request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                return Optional.empty();
            }
            String body = response.body();
            if (body == null || body.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(body);
        }
    }
}
