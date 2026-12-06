package waka.core.i18n;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;

/**
 * Single language pack entry point shared by {@code core} and {@code app}.
 *
 * <p>All visible strings in Waka are looked up by key from {@code waka/core/i18n/strings.properties}
 * so that command descriptors in {@code core} and UI controls in {@code app} read from one source
 * of truth without pulling JavaFX into {@code core}.
 */
public final class Strings {

    private static final String BUNDLE_NAME = "waka.core.i18n.strings";
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(BUNDLE_NAME, Locale.ROOT);

    private Strings() {
    }

    /**
     * Returns the string registered for {@code key}.
     *
     * @throws NullPointerException if {@code key} is null
     * @throws MissingResourceException if {@code key} is not present in the bundle
     */
    public static String get(String key) {
        Objects.requireNonNull(key, "key");
        return BUNDLE.getString(key);
    }

    /**
     * Looks up the {@link MessageFormat} pattern at {@code key} and formats it with {@code args}.
     *
     * @throws NullPointerException if {@code key} is null
     * @throws MissingResourceException if {@code key} is not present in the bundle
     */
    public static String format(String key, Object... args) {
        String pattern = get(key);
        Object[] safeArgs = args == null ? new Object[0] : args;
        return new MessageFormat(pattern, Locale.ROOT).format(safeArgs);
    }

    /** Returns an unmodifiable snapshot of every key defined in the language bundle. */
    public static Set<String> keys() {
        return Set.copyOf(BUNDLE.keySet());
    }

    /** Returns the backing {@link ResourceBundle} loaded for the root English pack. */
    public static ResourceBundle bundle() {
        return BUNDLE;
    }
}
