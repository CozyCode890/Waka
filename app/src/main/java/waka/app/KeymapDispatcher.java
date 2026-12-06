package waka.app;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import javafx.scene.control.TextInputControl;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import waka.core.commands.CommandRegistry;
import waka.core.keymap.KeyChord;
import waka.core.keymap.Keymap;

/**
 * Translates JavaFX {@link KeyEvent}s on the scene into {@link KeyChord} lookups against
 * {@link Keymap} and invokes the matching command in {@link CommandRegistry}.
 */
public final class KeymapDispatcher {

    private final Supplier<Keymap> keymapSupplier;
    private final CommandRegistry commands;

    public KeymapDispatcher(Supplier<Keymap> keymapSupplier, CommandRegistry commands) {
        this.keymapSupplier = Objects.requireNonNull(keymapSupplier, "keymapSupplier");
        this.commands = Objects.requireNonNull(commands, "commands");
    }

    /**
     * Resolves {@code event} against the active keymap and executes the bound command if found.
     *
     * @return {@code true} if a command matched and executed (the event is also consumed)
     */
    public boolean handle(KeyEvent event) {
        if (event == null || event.isConsumed() || event.getEventType() != KeyEvent.KEY_PRESSED) {
            return false;
        }
        Optional<KeyChord> chordOpt = toKeyChord(event);
        if (chordOpt.isEmpty()) {
            return false;
        }
        KeyChord chord = chordOpt.get();
        if (shouldDeferToTextInput(event, chord)) {
            return false;
        }

        Keymap keymap = keymapSupplier.get();
        if (keymap == null) {
            return false;
        }
        Optional<String> commandId = keymap.resolveCommand(chord);
        if (commandId.isEmpty()) {
            return false;
        }
        if (commands.execute(commandId.get())) {
            event.consume();
            return true;
        }
        return false;
    }

    /**
     * Converts a JavaFX key press into a toolkit-independent {@link KeyChord}, ignoring bare
     * modifier keys and unsupported Meta/Windows chords.
     */
    public static Optional<KeyChord> toKeyChord(KeyEvent event) {
        Objects.requireNonNull(event, "event");
        if (event.isMetaDown()) {
            return Optional.empty();
        }
        KeyCode code = event.getCode();
        if (code == null || code == KeyCode.UNDEFINED || code.isModifierKey()) {
            return Optional.empty();
        }
        Optional<String> keyName = mapKeyCode(code);
        if (keyName.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new KeyChord(
                event.isControlDown(),
                event.isShiftDown(),
                event.isAltDown(),
                keyName.get()));
    }

    private static boolean shouldDeferToTextInput(KeyEvent event, KeyChord chord) {
        if (!(event.getTarget() instanceof TextInputControl)) {
            return false;
        }
        return !chord.ctrl() && !chord.alt()
                && !event.getCode().isFunctionKey()
                && event.getCode() != KeyCode.ESCAPE;
    }

    private static Optional<String> mapKeyCode(KeyCode code) {
        if (code.isLetterKey()) {
            return Optional.of(code.getName().toLowerCase(Locale.ROOT));
        }
        if (code.isFunctionKey()) {
            return Optional.of(code.getName().toLowerCase(Locale.ROOT));
        }
        String mapped = switch (code) {
            case DIGIT0, NUMPAD0 -> "0";
            case DIGIT1, NUMPAD1 -> "1";
            case DIGIT2, NUMPAD2 -> "2";
            case DIGIT3, NUMPAD3 -> "3";
            case DIGIT4, NUMPAD4 -> "4";
            case DIGIT5, NUMPAD5 -> "5";
            case DIGIT6, NUMPAD6 -> "6";
            case DIGIT7, NUMPAD7 -> "7";
            case DIGIT8, NUMPAD8 -> "8";
            case DIGIT9, NUMPAD9 -> "9";
            case COMMA -> ",";
            case PERIOD, DECIMAL -> ".";
            case MINUS, SUBTRACT -> "-";
            case PLUS, ADD -> "+";
            case EQUALS -> "=";
            case SLASH, DIVIDE -> "/";
            case BACK_SLASH -> "\\";
            case SEMICOLON -> ";";
            case QUOTE -> "'";
            case BACK_QUOTE -> "`";
            case OPEN_BRACKET -> "[";
            case CLOSE_BRACKET -> "]";
            case MULTIPLY -> "*";
            case ESCAPE -> "escape";
            case ENTER -> "enter";
            case TAB -> "tab";
            case SPACE -> "space";
            case BACK_SPACE -> "backspace";
            case DELETE -> "delete";
            case INSERT -> "insert";
            case HOME -> "home";
            case END -> "end";
            case PAGE_UP -> "pageup";
            case PAGE_DOWN -> "pagedown";
            case UP, KP_UP -> "up";
            case DOWN, KP_DOWN -> "down";
            case LEFT, KP_LEFT -> "left";
            case RIGHT, KP_RIGHT -> "right";
            default -> fallbackKeyName(code);
        };
        return Optional.ofNullable(mapped);
    }

    private static String fallbackKeyName(KeyCode code) {
        String name = code.getName();
        if (name == null || name.isBlank() || name.indexOf('+') >= 0) {
            return null;
        }
        for (int i = 0; i < name.length(); i++) {
            if (Character.isWhitespace(name.charAt(i))) {
                return null;
            }
        }
        return name.toLowerCase(Locale.ROOT);
    }
}
