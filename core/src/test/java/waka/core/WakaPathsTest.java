package waka.core;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
