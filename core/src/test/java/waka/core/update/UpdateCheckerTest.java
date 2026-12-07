package waka.core.update;

import java.io.IOException;
import java.net.URI;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import waka.core.WakaPaths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateCheckerTest {

    private static final URI STUB_ENDPOINT =
            URI.create("https://example.invalid/repos/CozyCode890/Waka/releases/latest");

    @Test
    void parsesGithubReleaseJsonAndComputesUpdateAvailability() {
        String json = """
                {
                  "tag_name": "v0.2.0",
                  "html_url": "https://github.com/CozyCode890/Waka/releases/tag/v0.2.0",
                  "published_at": "2026-06-01T12:00:00Z"
                }
                """;

        Optional<UpdateInfo> parsed = UpdateChecker.parseReleaseJson("0.1.0", json);

        assertTrue(parsed.isPresent());
        UpdateInfo info = parsed.get();
        assertEquals("0.1.0", info.currentVersion());
        assertEquals("0.2.0", info.latestVersion());
        assertEquals("https://github.com/CozyCode890/Waka/releases/tag/v0.2.0", info.releaseUrl());
        assertEquals("2026-06-01T12:00:00Z", info.publishedAt());
        assertTrue(info.updateAvailable());

        Optional<UpdateInfo> same = UpdateChecker.parseReleaseJson("0.2.0", json);
        assertTrue(same.isPresent());
        assertFalse(same.get().updateAvailable());
    }

    @Test
    void comparesVersionsNumericallyIgnoringVPrefixAndSnapshotSuffix() {
        assertTrue(UpdateChecker.compareVersions("0.1.0", "v1.0.0") < 0);
        assertEquals(0, UpdateChecker.compareVersions("0.1.0", "v0.1.0"));
        assertTrue(UpdateChecker.compareVersions("0.1.0", "v0.0.9") > 0);
        assertTrue(UpdateChecker.compareVersions("0.2.0", "0.10.0") < 0);
        assertEquals(0, UpdateChecker.compareVersions("0.1.0-SNAPSHOT", "v0.1.0"));
        assertTrue(UpdateChecker.compareVersions("0.1.0-SNAPSHOT", "v0.2.0") < 0);
    }

    @Test
    void checkLatestAsyncFailsSilentlyOnNotFoundEmptyMalformedAndIoErrors() throws Exception {
        UpdateChecker notFoundChecker = new UpdateChecker(
                "0.1.0", STUB_ENDPOINT, endpoint -> Optional.empty());
        assertTrue(notFoundChecker.checkLatestAsync().get(5, TimeUnit.SECONDS).isEmpty());

        UpdateChecker emptyBodyChecker = new UpdateChecker(
                "0.1.0", STUB_ENDPOINT, endpoint -> Optional.of("   "));
        assertTrue(emptyBodyChecker.checkLatestAsync().get(5, TimeUnit.SECONDS).isEmpty());

        UpdateChecker malformedJsonChecker = new UpdateChecker(
                "0.1.0", STUB_ENDPOINT, endpoint -> Optional.of("{not-valid-json"));
        assertTrue(malformedJsonChecker.checkLatestAsync().get(5, TimeUnit.SECONDS).isEmpty());

        UpdateChecker missingTagChecker = new UpdateChecker(
                "0.1.0", STUB_ENDPOINT, endpoint -> Optional.of("{\"html_url\":\"https://example.invalid\"}"));
        assertTrue(missingTagChecker.checkLatestAsync().get(5, TimeUnit.SECONDS).isEmpty());

        UpdateChecker ioFailureChecker = new UpdateChecker(
                "0.1.0",
                STUB_ENDPOINT,
                endpoint -> {
                    throw new IOException("simulated offline failure");
                });
        assertTrue(ioFailureChecker.checkLatestAsync().get(5, TimeUnit.SECONDS).isEmpty());
    }

    @Test
    void isEnabledBySystemPropertyRespectsUpdateCheckAndOfflineFlags() {
        String prevUpdateCheck = System.getProperty(UpdateChecker.ENABLED_PROPERTY);
        String prevOffline = System.getProperty(WakaPaths.OFFLINE_PROPERTY);
        String prevWekaOffline = System.getProperty("weka.packageManager.offline");
        try {
            System.clearProperty(UpdateChecker.ENABLED_PROPERTY);
            System.clearProperty(WakaPaths.OFFLINE_PROPERTY);
            System.clearProperty("weka.packageManager.offline");
            assertTrue(UpdateChecker.isEnabledBySystemProperty());

            System.setProperty(UpdateChecker.ENABLED_PROPERTY, "false");
            assertFalse(UpdateChecker.isEnabledBySystemProperty());

            System.setProperty(UpdateChecker.ENABLED_PROPERTY, "true");
            assertTrue(UpdateChecker.isEnabledBySystemProperty());

            System.setProperty(WakaPaths.OFFLINE_PROPERTY, "true");
            assertFalse(UpdateChecker.isEnabledBySystemProperty());
        } finally {
            restoreProperty(UpdateChecker.ENABLED_PROPERTY, prevUpdateCheck);
            restoreProperty(WakaPaths.OFFLINE_PROPERTY, prevOffline);
            restoreProperty("weka.packageManager.offline", prevWekaOffline);
        }
    }

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, previousValue);
        }
    }
}
