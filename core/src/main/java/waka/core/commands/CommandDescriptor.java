package waka.core.commands;

import java.util.Objects;

import waka.core.i18n.Strings;

/**
 * Metadata for an executable command exposed in the command palette and keymap.
 *
 * @param id stable command identifier (for example {@code "view.toggleSidePanel"})
 * @param categoryKey bundle key for the command's category label
 * @param labelKey bundle key for the command's action label
 */
public record CommandDescriptor(String id, String categoryKey, String labelKey) {

    public CommandDescriptor {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(categoryKey, "categoryKey");
        Objects.requireNonNull(labelKey, "labelKey");
        if (id.isBlank()) {
            throw new IllegalArgumentException("Command id must not be blank");
        }
        if (categoryKey.isBlank()) {
            throw new IllegalArgumentException("Category key must not be blank");
        }
        if (labelKey.isBlank()) {
            throw new IllegalArgumentException("Label key must not be blank");
        }
    }

    /** Resolves the localized category label from {@link Strings}. */
    public String displayCategory() {
        return Strings.get(categoryKey);
    }

    /** Resolves the localized command label from {@link Strings}. */
    public String displayLabel() {
        return Strings.get(labelKey);
    }

    /** Returns {@code "<category>: <label>"} using the localized bundle strings. */
    public String qualifiedLabel() {
        return Strings.format("command.qualified", displayCategory(), displayLabel());
    }
}
