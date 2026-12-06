package waka.core.commands;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import waka.core.i18n.Strings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandRegistryTest {

    @Test
    void registersFindsAndExecutesCommandsInOrder() {
        CommandRegistry registry = new CommandRegistry();
        AtomicInteger sidePanelCalls = new AtomicInteger();
        AtomicInteger settingsCalls = new AtomicInteger();

        CommandDescriptor toggleSidePanel = new CommandDescriptor(
                "view.toggleSidePanel",
                "command.category.view",
                "command.view.toggleSidePanel");
        CommandDescriptor openSettings = new CommandDescriptor(
                "app.settings",
                "command.category.app",
                "command.app.settings");

        registry.register(toggleSidePanel, sidePanelCalls::incrementAndGet);
        registry.register(openSettings, settingsCalls::incrementAndGet);

        assertEquals(List.of(toggleSidePanel, openSettings), registry.all());
        assertEquals(toggleSidePanel, registry.find("view.toggleSidePanel").orElseThrow());
        assertTrue(registry.find("unknown.command").isEmpty());

        assertTrue(registry.execute("view.toggleSidePanel"));
        assertEquals(1, sidePanelCalls.get());
        assertEquals(0, settingsCalls.get());

        assertFalse(registry.execute("unknown.command"));
    }

    @Test
    void rejectsDuplicateCommandIds() {
        CommandRegistry registry = new CommandRegistry();
        CommandDescriptor first = new CommandDescriptor(
                "view.toggleBottomPanel",
                "command.category.view",
                "command.view.toggleBottomPanel");
        CommandDescriptor duplicate = new CommandDescriptor(
                "view.toggleBottomPanel",
                "command.category.view",
                "command.view.commandPalette");

        registry.register(first, () -> {
        });

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> registry.register(duplicate, () -> {
                }));
        assertTrue(ex.getMessage().contains("view.toggleBottomPanel"));
    }

    @Test
    void resolvesDescriptorLabelsFromResourceBundle() {
        CommandDescriptor descriptor = new CommandDescriptor(
                "view.toggleRailSide",
                "command.category.view",
                "command.view.toggleRailSide");

        assertEquals(Strings.get("command.category.view"), descriptor.displayCategory());
        assertEquals(Strings.get("command.view.toggleRailSide"), descriptor.displayLabel());
        assertEquals("View: Toggle Rail Side", descriptor.qualifiedLabel());
    }
}
