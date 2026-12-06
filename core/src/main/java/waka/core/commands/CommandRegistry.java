package waka.core.commands;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Central registry mapping command identifiers to their descriptors and actions.
 *
 * <p>Preserves registration order so callers such as the command palette receive a deterministic
 * list, and rejects duplicate command IDs to catch wiring mistakes immediately.
 */
public final class CommandRegistry {

    private record Entry(CommandDescriptor descriptor, Runnable action) {
    }

    private final Map<String, Entry> commands = new LinkedHashMap<>();

    /**
     * Registers a command and the action executed when it is invoked.
     *
     * @throws NullPointerException if {@code descriptor} or {@code action} is null
     * @throws IllegalArgumentException if a command with the same {@code id} is already registered
     */
    public void register(CommandDescriptor descriptor, Runnable action) {
        Objects.requireNonNull(descriptor, "descriptor");
        Objects.requireNonNull(action, "action");
        if (commands.containsKey(descriptor.id())) {
            throw new IllegalArgumentException("Duplicate command id: " + descriptor.id());
        }
        commands.put(descriptor.id(), new Entry(descriptor, action));
    }

    /** Looks up a registered descriptor by its {@code commandId}. */
    public Optional<CommandDescriptor> find(String commandId) {
        Objects.requireNonNull(commandId, "commandId");
        Entry entry = commands.get(commandId);
        return entry == null ? Optional.empty() : Optional.of(entry.descriptor());
    }

    /** Returns an unmodifiable list of all registered descriptors in registration order. */
    public List<CommandDescriptor> all() {
        return commands.values().stream()
                .map(Entry::descriptor)
                .toList();
    }

    /**
     * Executes the action registered for {@code commandId}.
     *
     * @return {@code true} if the command existed and ran, {@code false} if unknown
     */
    public boolean execute(String commandId) {
        Objects.requireNonNull(commandId, "commandId");
        Entry entry = commands.get(commandId);
        if (entry == null) {
            return false;
        }
        entry.action().run();
        return true;
    }
}
