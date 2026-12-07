package waka.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WakaPathsTest {

    @Test
    void configDirPrefersSystemPropertyOverride(@TempDir Path tempDir) {
        String previous = System.getProperty(WakaPaths.CONFIG_DIR_PROPERTY);
        try {
            System.setProperty(WakaPaths.CONFIG_DIR_PROPERTY, tempDir.toString());
            assertEquals(tempDir, WakaPaths.configDir());
            assertEquals(tempDir.resolve("keymap.json"), WakaPaths.keymapFile(WakaPaths.configDir()));
            assertEquals(tempDir.resolve("settings.json"), WakaPaths.settingsFile(WakaPaths.configDir()));
            assertEquals(tempDir.resolve("history"), WakaPaths.historyDir(WakaPaths.configDir()));
            assertEquals("history", WakaPaths.HISTORY_DIR);
        } finally {
            if (previous == null) {
                System.clearProperty(WakaPaths.CONFIG_DIR_PROPERTY);
            } else {
                System.setProperty(WakaPaths.CONFIG_DIR_PROPERTY, previous);
            }
        }
    }

    @Test
    void resolvesAppDataAndHomeFallbackWithoutTouchingRealUserDirs(@TempDir Path tempDir) {
        Path overrideDir = tempDir.resolve("override");
        Path fakeAppData = tempDir.resolve("appdata");
        Path fakeHome = tempDir.resolve("home");

        assertEquals(
                overrideDir,
                WakaPaths.resolveConfigDir(overrideDir.toString(), fakeAppData.toString(), fakeHome.toString()));

        assertEquals(
                fakeAppData.resolve("Waka"),
                WakaPaths.resolveConfigDir("   ", fakeAppData.toString(), fakeHome.toString()));

        assertEquals(
                fakeHome.resolve("AppData").resolve("Roaming").resolve("Waka"),
                WakaPaths.resolveConfigDir(null, " ", fakeHome.toString()));
    }

    @Test
    void wekaHomePrecedenceAndApplyPropertyWithoutTouchingRealWekafiles(@TempDir Path tempDir) {
        Path wakaHomeDir = tempDir.resolve("waka-prop-home");
        Path wekaPropDir = tempDir.resolve("weka-prop-home");
        Path envDir = tempDir.resolve("env-home");
        Path fakeUserHome = tempDir.resolve("user-home");

        assertEquals(
                wakaHomeDir,
                WakaPaths.resolveWekaHome(
                        wakaHomeDir.toString(),
                        wekaPropDir.toString(),
                        envDir.toString(),
                        fakeUserHome.toString()));

        assertEquals(
                wekaPropDir,
                WakaPaths.resolveWekaHome(
                        " ",
                        wekaPropDir.toString(),
                        envDir.toString(),
                        fakeUserHome.toString()));

        assertEquals(
                envDir,
                WakaPaths.resolveWekaHome(
                        null,
                        "",
                        envDir.toString(),
                        fakeUserHome.toString()));

        assertEquals(
                fakeUserHome.resolve("wekafiles"),
                WakaPaths.resolveWekaHome(
                        null,
                        null,
                        "  ",
                        fakeUserHome.toString()));

        String prevWakaHome = System.getProperty(WakaPaths.WEKA_HOME_PROPERTY);
        String prevWekaProp = System.getProperty("WEKA_HOME");
        try {
            System.setProperty(WakaPaths.WEKA_HOME_PROPERTY, wakaHomeDir.toString());
            System.clearProperty("WEKA_HOME");

            assertEquals(wakaHomeDir, WakaPaths.wekaHome());
            Path applied = WakaPaths.applyWekaHomeSystemProperty();
            assertEquals(wakaHomeDir.toAbsolutePath().normalize(), applied);
            assertEquals(applied.toString(), System.getProperty("WEKA_HOME"));
        } finally {
            restoreProperty(WakaPaths.WEKA_HOME_PROPERTY, prevWakaHome);
            restoreProperty("WEKA_HOME", prevWekaProp);
        }
    }

    @Test
    void offlineModeHonorsWakaAndWekaProperties() {
        assertFalse(WakaPaths.resolveOfflineMode(null, null));
        assertTrue(WakaPaths.resolveOfflineMode("true", null));
        assertFalse(WakaPaths.resolveOfflineMode("false", "true"));
        assertTrue(WakaPaths.resolveOfflineMode(null, "true"));

        String prevWakaOffline = System.getProperty(WakaPaths.OFFLINE_PROPERTY);
        String prevWekaOffline = System.getProperty("weka.packageManager.offline");
        try {
            System.setProperty(WakaPaths.OFFLINE_PROPERTY, "true");
            assertTrue(WakaPaths.isOfflineMode());

            System.setProperty(WakaPaths.OFFLINE_PROPERTY, "false");
            System.setProperty("weka.packageManager.offline", "true");
            assertFalse(WakaPaths.isOfflineMode());

            System.clearProperty(WakaPaths.OFFLINE_PROPERTY);
            assertTrue(WakaPaths.isOfflineMode());
        } finally {
            restoreProperty(WakaPaths.OFFLINE_PROPERTY, prevWakaOffline);
            restoreProperty("weka.packageManager.offline", prevWekaOffline);
        }
    }

    @Test
    void audioDirHonorsPropertyInstallDirAndCwdPrecedence(@TempDir Path tempDir) throws IOException {
        Path overrideDir = tempDir.resolve("custom-audio");
        Path installDir = tempDir.resolve("install");
        Path packagedJar = installDir.resolve("app").resolve("waka-core-0.1.0.jar");
        Files.createDirectories(packagedJar.getParent());
        Path installAudio = installDir.resolve("assets").resolve("audio");
        Files.createDirectories(installAudio);

        Path cwdDir = tempDir.resolve("workspace");
        Path cwdAudio = cwdDir.resolve("assets").resolve("audio");
        Files.createDirectories(cwdAudio);

        assertEquals(
                overrideDir,
                WakaPaths.resolveAudioDir(overrideDir.toString(), packagedJar, cwdDir));

        assertEquals(
                installAudio,
                WakaPaths.resolveAudioDir("  ", packagedJar, cwdDir));

        assertEquals(
                cwdAudio,
                WakaPaths.resolveAudioDir(null, tempDir.resolve("classes"), cwdDir));

        String prevAudioProp = System.getProperty(WakaPaths.AUDIO_DIR_PROPERTY);
        try {
            System.setProperty(WakaPaths.AUDIO_DIR_PROPERTY, overrideDir.toString());
            assertEquals(overrideDir, WakaPaths.audioDir());
        } finally {
            restoreProperty(WakaPaths.AUDIO_DIR_PROPERTY, prevAudioProp);
        }
    }

    private static void restoreProperty(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }
}
