package waka.core.keymap;

import java.util.Objects;

/**
 * Single binding entry pairing a {@link KeyChord} with a command identifier.
 *
 * <p>A {@code command} prefixed with {@code "-"} (such as {@code "-view.toggleSidePanel"}) marks a
 * VS Code-style removal of an existing binding for the same chord and command.
 *
 * @param chord keyboard shortcut chord
 * @param command target command identifier, optionally prefixed with {@code "-"} to unbind
 */
public record KeyBinding(KeyChord chord, String command) {

    public KeyBinding {
        Objects.requireNonNull(chord, "chord");
        Objects.requireNonNull(command, "command");
        command = command.trim();
        if (command.isEmpty()) {
            throw new IllegalArgumentException("Binding command must not be blank");
        }
        if (command.startsWith("-") && command.substring(1).isBlank()) {
            throw new IllegalArgumentException("Unbind command must name a command id after '-'");
        }
    }

    /** Returns {@code true} when this entry removes a binding rather than adding one. */
    public boolean isUnbind() {
        return command.startsWith("-");
    }

    /** Returns the command identifier with any leading {@code "-"} unbind prefix stripped. */
    public String targetCommand() {
        return isUnbind() ? command.substring(1).trim() : command;
    }
}
