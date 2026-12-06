package waka.core;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Resolves Waka's configuration directory and standard user config file paths.
 *
 * <p>Uses {@code -Dwaka.configDir} when set so automated tests and isolated runs never touch the
 * user's real {@code %APPDATA%\Waka} directory.
 */
public final class WakaPaths {

    /** System property overriding the configuration directory (used by tests and portable runs). */
    public static final String CONFIG_DIR_PROPERTY = "waka.configDir";

    /** File name of user keybinding overrides inside the configuration directory. */
    public static final String KEYMAP_FILE = "keymap.json";

    /** File name of persisted application settings inside the configuration directory. */
    public static final String SETTINGS_FILE = "settings.json";

    /** Directory name of persisted run history inside the configuration directory. */
    public static final String HISTORY_DIR = "history";

    private static final String APP_DIR_NAME = "Waka";

    private WakaPaths() {
    }

    /**
     * Returns the effective configuration directory.
     *
     * <p>Prefers {@link #CONFIG_DIR_PROPERTY} when non-blank, otherwise resolves
     * {@code %APPDATA%\Waka} (falling back to {@code user.home/AppData/Roaming/Waka} if
     * {@code APPDATA} is unset).
     */
    public static Path configDir() {
        return resolveConfigDir(
                System.getProperty(CONFIG_DIR_PROPERTY),
                System.getenv("APPDATA"),
                System.getProperty("user.home", "."));
    }

    /** Returns {@code keymap.json} inside {@code configDir}. */
    public static Path keymapFile(Path configDir) {
        Objects.requireNonNull(configDir, "configDir");
        return configDir.resolve(KEYMAP_FILE);
    }

    /** Returns {@code settings.json} inside {@code configDir}. */
    public static Path settingsFile(Path configDir) {
        Objects.requireNonNull(configDir, "configDir");
        return configDir.resolve(SETTINGS_FILE);
    }

    /** Returns the {@code history} directory inside {@code configDir}. */
    public static Path historyDir(Path configDir) {
        Objects.requireNonNull(configDir, "configDir");
        return configDir.resolve(HISTORY_DIR);
    }

    static Path resolveConfigDir(String propertyOverride, String appDataEnv, String userHome) {
        if (propertyOverride != null && !propertyOverride.isBlank()) {
            return Path.of(propertyOverride.trim());
        }
        if (appDataEnv != null && !appDataEnv.isBlank()) {
            return Path.of(appDataEnv.trim(), APP_DIR_NAME);
        }
        String safeHome = (userHome == null || userHome.isBlank()) ? "." : userHome.trim();
        return Path.of(safeHome, "AppData", "Roaming", APP_DIR_NAME);
    }
}
