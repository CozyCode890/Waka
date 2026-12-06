package waka.app;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.event.Event;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.text.Font;

import waka.app.shell.BottomPanel;
import waka.app.shell.BottomPanelProvider;
import waka.app.terminal.TerminalView;
import waka.core.i18n.Strings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Off-screen integration tests for {@link TerminalView} hosted inside
 * {@link BottomPanelProvider#TERMINAL}.
 */
class TerminalViewTest extends OffScreenApplicationTest {

    private static final List<String> MONO_FAMILIES = List.of("Cascadia Mono", "Consolas");
    private static final String SILENT_FALLBACK_FAMILY = "System";

    @Test
    @DisplayName("opens Terminal tab, executes echo command, and renders output in Consolas")
    void opensTerminalTabRunsEchoAndUsesMonoFont() throws Exception {
        onFxThread(() -> Event.fireEvent(
                bottomPanel().tab(BottomPanelProvider.TERMINAL), mouseClick()));

        assertSame(BottomPanelProvider.TERMINAL, onFxThread(() -> bottomPanel().activeProvider()));
        assertTrue(onFxThread(() -> terminalView().region().isVisible()));

        onFxThread(() -> {
            terminalView().inputField().setText("echo waka-ui-ok");
            terminalView().runButton().fire();
        });

        waitUntil(10_000, () -> onFxThread(() ->
                terminalView().outputArea().getText().lines()
                        .anyMatch(line -> line.trim().equals("waka-ui-ok"))
                        && !terminalView().runButton().isDisabled()));

        String outputText = onFxThread(() -> terminalView().outputArea().getText());
        assertTrue(outputText.lines().anyMatch(line -> line.trim().equals("waka-ui-ok")),
                "Expected waka-ui-ok line in output: " + outputText);
        assertTrue(outputText.contains(Strings.format("terminal.processExited", 0)),
                "Expected exit status 0 in output: " + outputText);
        assertTrue(onFxThread(() -> terminalView().outputArea().getStyleClass().contains("waka-mono")),
                "Terminal output must carry .waka-mono");

        String family = onFxThread(() -> {
            layOut();
            return terminalView().outputArea().getFont().getFamily();
        });
        List<String> loadable = onFxThread(Font::getFamilies);
        assertNotEquals(SILENT_FALLBACK_FAMILY, family,
                "Terminal output font fell back silently to System");
        assertTrue(loadable.contains(family),
                "Terminal output resolved to unlisted font family: " + family);
        assertTrue(MONO_FAMILIES.contains(family),
                "Terminal output resolved to " + family + " instead of " + MONO_FAMILIES);
    }

    @Test
    @DisplayName("Stop button terminates a long-running command cleanly and Clear resets output")
    void stopButtonStopsLongRunningCommandCleanly() throws Exception {
        boolean windows = System.getProperty("os.name", "")
                .toLowerCase(Locale.ROOT)
                .contains("win");
        String longCommand = windows ? "ping -n 30 127.0.0.1" : "sleep 30";

        onFxThread(() -> Event.fireEvent(
                bottomPanel().tab(BottomPanelProvider.TERMINAL), mouseClick()));

        onFxThread(() -> {
            terminalView().inputField().setText(longCommand);
            terminalView().runButton().fire();
        });

        waitUntil(5_000, () -> onFxThread(() -> !terminalView().stopButton().isDisabled()));
        Thread.sleep(150);

        long startNanos = System.nanoTime();
        onFxThread(() -> terminalView().stopButton().fire());

        waitUntil(2_000, () -> onFxThread(() ->
                terminalView().stopButton().isDisabled()
                        && !terminalView().runButton().isDisabled()));
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertTrue(elapsedMs < 2_000, "Stopping terminal command took " + elapsedMs + "ms");
        String text = onFxThread(() -> terminalView().outputArea().getText());
        assertTrue(text.contains(Strings.get("terminal.processCancelled")),
                "Expected cancelled marker in terminal output: " + text);

        onFxThread(() -> terminalView().clearButton().fire());
        assertEquals("", onFxThread(() -> terminalView().outputArea().getText()));
        assertFalse(onFxThread(() -> terminalView().runButton().isDisabled()));
    }

    @FunctionalInterface
    private interface Condition {
        boolean check() throws Exception;
    }

    private static void waitUntil(long timeoutMillis, Condition condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        while (System.nanoTime() < deadline) {
            if (condition.check()) {
                return;
            }
            Thread.sleep(25);
        }
        assertTrue(condition.check(), "Timed out after " + timeoutMillis + "ms waiting for condition");
    }

    private static MouseEvent mouseClick() {
        return new MouseEvent(
                MouseEvent.MOUSE_CLICKED,
                0, 0, 0, 0,
                MouseButton.PRIMARY, 1,
                false, false, false, false,
                true, false, false,
                true, false, false,
                null);
    }

    private BottomPanel bottomPanel() {
        return application.shell().bottomPanel();
    }

    private TerminalView terminalView() {
        return bottomPanel().terminalView();
    }
}
