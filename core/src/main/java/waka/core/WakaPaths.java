package waka.core;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.Locale;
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

    /** System property overriding Weka's {@code WEKA_HOME} directory. */
    public static final String WEKA_HOME_PROPERTY = "waka.wekaHome";

    /** System property enabling offline mode for Weka package operations. */
    public static final String OFFLINE_PROPERTY = "waka.offline";

    /** System property overriding the About audio directory ({@code assets/audio}). */
    public static final String AUDIO_DIR_PROPERTY = "waka.audioDir";

    private static final String WEKA_HOME_KEY = "WEKA_HOME";
    private static final String WEKA_OFFLINE_PROPERTY = "weka.packageManager.offline";
    private static final String WEKAFILES_DIR_NAME = "wekafiles";
    private static final String APP_DIR_NAME = "Waka";
    private static final String ASSETS_DIR_NAME = "assets";
    private static final String AUDIO_DIR_NAME = "audio";
    private static final String PACKAGED_APP_SUBDIR = "app";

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

    /**
     * Returns the effective Weka package home directory ({@code WEKA_HOME}).
     *
     * <p>Priority order: {@code -Dwaka.wekaHome} &gt; {@code -DWEKA_HOME} &gt; environment variable
     * {@code WEKA_HOME} &gt; {@code user.home/wekafiles}.
     */
    public static Path wekaHome() {
        return resolveWekaHome(
                System.getProperty(WEKA_HOME_PROPERTY),
                System.getProperty(WEKA_HOME_KEY),
                System.getenv(WEKA_HOME_KEY),
                System.getProperty("user.home", "."));
    }

    /**
     * Returns whether offline package mode is enabled via {@code -Dwaka.offline} or
     * {@code -Dweka.packageManager.offline}.
     */
    public static boolean isOfflineMode() {
        return resolveOfflineMode(
                System.getProperty(OFFLINE_PROPERTY),
                System.getProperty(WEKA_OFFLINE_PROPERTY));
    }

    /**
     * Synchronizes {@code System.setProperty("WEKA_HOME", ...)} with {@link #wekaHome()} and
     * returns the normalized path.
     */
    public static Path applyWekaHomeSystemProperty() {
        Path normalized = wekaHome().toAbsolutePath().normalize();
        System.setProperty(WEKA_HOME_KEY, normalized.toString());
        return normalized;
    }

    /**
     * Returns the directory containing optional user-supplied About audio files.
     *
     * <p>Priority order: {@code -Dwaka.audioDir} &gt; {@code <installDir>/assets/audio} (resolved
     * from the packaged {@code app/} jar parent) &gt; {@code <cwd>/assets/audio}.
     */
    public static Path audioDir() {
        return resolveAudioDir(
                System.getProperty(AUDIO_DIR_PROPERTY),
                codeSourcePath(),
                Path.of(""));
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

    static Path resolveWekaHome(
            String wakaHomeProp, String wekaHomeProp, String wekaHomeEnv, String userHome) {
        if (wakaHomeProp != null && !wakaHomeProp.isBlank()) {
            return Path.of(wakaHomeProp.trim());
        }
        if (wekaHomeProp != null && !wekaHomeProp.isBlank()) {
            return Path.of(wekaHomeProp.trim());
        }
        if (wekaHomeEnv != null && !wekaHomeEnv.isBlank()) {
            return Path.of(wekaHomeEnv.trim());
        }
        String safeHome = (userHome == null || userHome.isBlank()) ? "." : userHome.trim();
        return Path.of(safeHome, WEKAFILES_DIR_NAME);
    }

    static boolean resolveOfflineMode(String wakaOfflineProp, String wekaOfflineProp) {
        if (wakaOfflineProp != null && !wakaOfflineProp.isBlank()) {
            return Boolean.parseBoolean(wakaOfflineProp.trim());
        }
        if (wekaOfflineProp != null && !wekaOfflineProp.isBlank()) {
            return Boolean.parseBoolean(wekaOfflineProp.trim());
        }
        return false;
    }

    static Path resolveAudioDir(String propertyOverride, Path codeSourceLocation, Path cwd) {
        if (propertyOverride != null && !propertyOverride.isBlank()) {
            return Path.of(propertyOverride.trim());
        }
        Path installAudio = resolveInstallAudioDir(codeSourceLocation);
        if (installAudio != null) {
            return installAudio;
        }
        Path safeCwd = cwd == null
                ? Path.of("").toAbsolutePath().normalize()
                : cwd.toAbsolutePath().normalize();
        Path cwdAudio = safeCwd.resolve(ASSETS_DIR_NAME).resolve(AUDIO_DIR_NAME);
        if (Files.isDirectory(cwdAudio)) {
            return cwdAudio;
        }
        Path parent = safeCwd.getParent();
        if (parent != null) {
            Path parentAudio = parent.resolve(ASSETS_DIR_NAME).resolve(AUDIO_DIR_NAME);
            if (Files.isDirectory(parentAudio)) {
                return parentAudio;
            }
        }
        return cwdAudio;
    }

    private static Path resolveInstallAudioDir(Path codeSourceLocation) {
        if (codeSourceLocation == null) {
            return null;
        }
        Path normalized = codeSourceLocation.toAbsolutePath().normalize();
        Path fileNamePath = normalized.getFileName();
        String fileName = fileNamePath != null ? fileNamePath.toString() : "";
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            return null;
        }
        Path jarDir = normalized.getParent();
        if (jarDir == null) {
            return null;
        }
        Path jarDirName = jarDir.getFileName();
        if (jarDirName != null && PACKAGED_APP_SUBDIR.equalsIgnoreCase(jarDirName.toString())) {
            Path installRoot = jarDir.getParent();
            if (installRoot != null) {
                Path candidate = installRoot.resolve(ASSETS_DIR_NAME).resolve(AUDIO_DIR_NAME);
                if (Files.isDirectory(candidate)) {
                    return candidate;
                }
            }
        }
        Path sibling = jarDir.resolve(ASSETS_DIR_NAME).resolve(AUDIO_DIR_NAME);
        return Files.isDirectory(sibling) ? sibling : null;
    }

    private static Path codeSourcePath() {
        try {
            CodeSource source = WakaPaths.class.getProtectionDomain().getCodeSource();
            if (source == null || source.getLocation() == null) {
                return null;
            }
            return Path.of(source.getLocation().toURI());
        } catch (URISyntaxException | SecurityException | IllegalArgumentException ex) {
            return null;
        }
    }
}
