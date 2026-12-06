package waka.core.json;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Dependency-free RFC 8259 JSON parser and serializer using a Java sealed AST.
 *
 * <p>Designed for user-editable configuration files ({@code keymap.json}, {@code settings.json})
 * and structured stores, reporting 1-based line and column positions whenever parsing fails.
 */
public final class Json {

    private static final int MAX_DEPTH = 512;
    private static final String INDENT = "  ";

    private Json() {
    }

    /** Closed hierarchy of JSON values. */
    public sealed interface Value permits Obj, Arr, Str, Num, Bool, Null {
    }

    /** JSON object preserving insertion order of its entries. */
    public record Obj(Map<String, Value> entries) implements Value {

        public Obj {
            Objects.requireNonNull(entries, "entries");
            Map<String, Value> copy = new LinkedHashMap<>(entries.size());
            for (Map.Entry<String, Value> entry : entries.entrySet()) {
                String key = Objects.requireNonNull(entry.getKey(), "entry key");
                Value value = Objects.requireNonNull(entry.getValue(), "entry value");
                copy.put(key, value);
            }
            entries = Collections.unmodifiableMap(copy);
        }

        public Optional<Value> find(String key) {
            return Optional.ofNullable(entries.get(key));
        }

        public Optional<String> getString(String key) {
            return entries.get(key) instanceof Str(var value)
                    ? Optional.of(value)
                    : Optional.empty();
        }

        public Optional<Boolean> getBool(String key) {
            return entries.get(key) instanceof Bool(var value)
                    ? Optional.of(value)
                    : Optional.empty();
        }

        public Optional<Double> getNumber(String key) {
            return entries.get(key) instanceof Num(var value)
                    ? Optional.of(value)
                    : Optional.empty();
        }

        public Optional<Obj> getObj(String key) {
            return entries.get(key) instanceof Obj obj
                    ? Optional.of(obj)
                    : Optional.empty();
        }

        public Optional<Arr> getArr(String key) {
            return entries.get(key) instanceof Arr arr
                    ? Optional.of(arr)
                    : Optional.empty();
        }
    }

    /** JSON array of values. */
    public record Arr(List<Value> elements) implements Value {

        public Arr {
            Objects.requireNonNull(elements, "elements");
            elements = List.copyOf(elements);
        }

        public int size() {
            return elements.size();
        }

        public Value get(int index) {
            return elements.get(index);
        }
    }

    /** JSON string value. */
    public record Str(String value) implements Value {

        public Str {
            Objects.requireNonNull(value, "value");
        }
    }

    /** JSON finite number value. */
    public record Num(double value) implements Value {

        public Num {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("JSON numbers must be finite: " + value);
            }
        }

        public int intValue() {
            return (int) value;
        }

        public long longValue() {
            return (long) value;
        }
    }

    /** JSON boolean value. */
    public record Bool(boolean value) implements Value {
    }

    /** JSON {@code null} value. */
    public record Null() implements Value {

        public static final Null INSTANCE = new Null();
    }

    /**
     * Exception thrown when JSON input violates syntax rules, carrying 1-based line and column
     * coordinates.
     */
    public static final class JsonException extends IllegalArgumentException {

        private final int line;
        private final int column;

        public JsonException(String message, int line, int column) {
            super(message + " at line " + line + ", column " + column);
            this.line = line;
            this.column = column;
        }

        public int line() {
            return line;
        }

        public int column() {
            return column;
        }
    }

    /**
     * Parses a complete JSON document into a {@link Value} AST.
     *
     * @throws NullPointerException if {@code text} is null
     * @throws JsonException if {@code text} is not valid JSON
     */
    public static Value parse(String text) {
        Objects.requireNonNull(text, "text");
        return new Parser(text).parseDocument();
    }

    /**
     * Serializes a {@link Value} AST to JSON text.
     *
     * @param value the root value to serialize
     * @param pretty {@code true} for 2-space indented multiline output, {@code false} for compact
     * @throws NullPointerException if {@code value} is null
     */
    public static String stringify(Value value, boolean pretty) {
        Objects.requireNonNull(value, "value");
        StringBuilder out = new StringBuilder();
        writeValue(value, pretty, 0, out);
        return out.toString();
    }

    private static void writeValue(Value value, boolean pretty, int depth, StringBuilder out) {
        switch (value) {
            case Obj(var entries) -> writeObject(entries, pretty, depth, out);
            case Arr(var elements) -> writeArray(elements, pretty, depth, out);
            case Str(var text) -> writeString(text, out);
            case Num(var number) -> out.append(formatNumber(number));
            case Bool(var flag) -> out.append(flag);
            case Null() -> out.append("null");
        }
    }

    private static void writeObject(
            Map<String, Value> entries, boolean pretty, int depth, StringBuilder out) {
        if (entries.isEmpty()) {
            out.append("{}");
            return;
        }
        out.append('{');
        int index = 0;
        for (Map.Entry<String, Value> entry : entries.entrySet()) {
            if (index > 0) {
                out.append(',');
            }
            if (pretty) {
                out.append('\n');
                appendIndent(depth + 1, out);
            }
            writeString(entry.getKey(), out);
            out.append(pretty ? ": " : ":");
            writeValue(entry.getValue(), pretty, depth + 1, out);
            index++;
        }
        if (pretty) {
            out.append('\n');
            appendIndent(depth, out);
        }
        out.append('}');
    }

    private static void writeArray(
            List<Value> elements, boolean pretty, int depth, StringBuilder out) {
        if (elements.isEmpty()) {
            out.append("[]");
            return;
        }
        out.append('[');
        for (int i = 0; i < elements.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            if (pretty) {
                out.append('\n');
                appendIndent(depth + 1, out);
            }
            writeValue(elements.get(i), pretty, depth + 1, out);
        }
        if (pretty) {
            out.append('\n');
            appendIndent(depth, out);
        }
        out.append(']');
    }

    private static void writeString(String text, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    private static String formatNumber(double value) {
        if (value == 0.0) {
            return Double.doubleToRawLongBits(value) < 0 ? "-0" : "0";
        }
        if (value == Math.rint(value)
                && value >= -9007199254740992.0
                && value <= 9007199254740992.0) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    private static void appendIndent(int depth, StringBuilder out) {
        for (int i = 0; i < depth; i++) {
            out.append(INDENT);
        }
    }

    private static final class Parser {

        private final String input;
        private int pos;
        private int line = 1;
        private int column = 1;
        private int depth;

        Parser(String input) {
            this.input = input;
        }

        Value parseDocument() {
            skipWhitespace();
            if (isAtEnd()) {
                throw error("Unexpected end of JSON input");
            }
            Value root = parseValue();
            skipWhitespace();
            if (!isAtEnd()) {
                throw error("Unexpected trailing character '" + peek() + "'");
            }
            return root;
        }

        private Value parseValue() {
            if (isAtEnd()) {
                throw error("Unexpected end of JSON input");
            }
            char c = peek();
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> new Str(parseString());
                case 't' -> parseLiteral("true", new Bool(true));
                case 'f' -> parseLiteral("false", new Bool(false));
                case 'n' -> parseLiteral("null", Null.INSTANCE);
                default -> {
                    if (c == '-' || isAsciiDigit(c)) {
                        yield parseNumber();
                    }
                    throw error("Unexpected character '" + c + "'");
                }
            };
        }

        private Obj parseObject() {
            enterContainer();
            try {
                advance(); // '{'
                skipWhitespace();
                if (!isAtEnd() && peek() == '}') {
                    advance();
                    return new Obj(Map.of());
                }
                Map<String, Value> entries = new LinkedHashMap<>();
                while (true) {
                    skipWhitespace();
                    if (isAtEnd() || peek() != '"') {
                        throw error("Expected string key in object");
                    }
                    String key = parseString();
                    skipWhitespace();
                    if (isAtEnd() || peek() != ':') {
                        throw error("Expected ':' after object key");
                    }
                    advance();
                    skipWhitespace();
                    Value value = parseValue();
                    entries.put(key, value);
                    skipWhitespace();
                    if (isAtEnd()) {
                        throw error("Unterminated object");
                    }
                    char next = peek();
                    if (next == ',') {
                        advance();
                    } else if (next == '}') {
                        advance();
                        return new Obj(entries);
                    } else {
                        throw error("Expected ',' or '}' in object");
                    }
                }
            } finally {
                depth--;
            }
        }

        private Arr parseArray() {
            enterContainer();
            try {
                advance(); // '['
                skipWhitespace();
                if (!isAtEnd() && peek() == ']') {
                    advance();
                    return new Arr(List.of());
                }
                List<Value> elements = new ArrayList<>();
                while (true) {
                    skipWhitespace();
                    elements.add(parseValue());
                    skipWhitespace();
                    if (isAtEnd()) {
                        throw error("Unterminated array");
                    }
                    char next = peek();
                    if (next == ',') {
                        advance();
                    } else if (next == ']') {
                        advance();
                        return new Arr(elements);
                    } else {
                        throw error("Expected ',' or ']' in array");
                    }
                }
            } finally {
                depth--;
            }
        }

        private String parseString() {
            int startLine = line;
            int startColumn = column;
            advance(); // opening '"'
            StringBuilder sb = new StringBuilder();
            while (!isAtEnd()) {
                char c = peek();
                if (c == '"') {
                    advance();
                    return sb.toString();
                }
                if (c < 0x20) {
                    throw error("Unescaped control character in string");
                }
                if (c == '\\') {
                    sb.append(parseEscape());
                } else {
                    advance();
                    sb.append(c);
                }
            }
            throw new JsonException("Unterminated string", startLine, startColumn);
        }

        private char parseEscape() {
            int escLine = line;
            int escColumn = column;
            advance(); // '\'
            if (isAtEnd()) {
                throw new JsonException("Unterminated escape sequence in string", escLine, escColumn);
            }
            int codeLine = line;
            int codeColumn = column;
            char esc = advance();
            return switch (esc) {
                case '"' -> '"';
                case '\\' -> '\\';
                case '/' -> '/';
                case 'b' -> '\b';
                case 'f' -> '\f';
                case 'n' -> '\n';
                case 'r' -> '\r';
                case 't' -> '\t';
                case 'u' -> parseUnicodeEscape();
                default -> throw new JsonException(
                        "Invalid escape sequence '\\" + esc + "'", codeLine, codeColumn);
            };
        }

        private char parseUnicodeEscape() {
            int codeUnit = 0;
            for (int i = 0; i < 4; i++) {
                if (isAtEnd()) {
                    throw error("Incomplete Unicode escape in string");
                }
                int hexLine = line;
                int hexColumn = column;
                char hex = advance();
                int digit = hexValue(hex);
                if (digit < 0) {
                    throw new JsonException(
                            "Invalid hex digit '" + hex + "' in Unicode escape", hexLine, hexColumn);
                }
                codeUnit = (codeUnit << 4) | digit;
            }
            return (char) codeUnit;
        }

        private Num parseNumber() {
            int startPos = pos;
            int startLine = line;
            int startColumn = column;

            if (peek() == '-') {
                advance();
            }
            if (isAtEnd() || !isAsciiDigit(peek())) {
                throw error("Expected digit in number");
            }
            if (peek() == '0') {
                advance();
                if (!isAtEnd() && isAsciiDigit(peek())) {
                    throw error("Leading zeros are not allowed in JSON numbers");
                }
            } else {
                while (!isAtEnd() && isAsciiDigit(peek())) {
                    advance();
                }
            }

            if (!isAtEnd() && peek() == '.') {
                advance();
                if (isAtEnd() || !isAsciiDigit(peek())) {
                    throw error("Expected digit after decimal point");
                }
                while (!isAtEnd() && isAsciiDigit(peek())) {
                    advance();
                }
            }

            if (!isAtEnd() && (peek() == 'e' || peek() == 'E')) {
                advance();
                if (!isAtEnd() && (peek() == '+' || peek() == '-')) {
                    advance();
                }
                if (isAtEnd() || !isAsciiDigit(peek())) {
                    throw error("Expected digit in number exponent");
                }
                while (!isAtEnd() && isAsciiDigit(peek())) {
                    advance();
                }
            }

            String raw = input.substring(startPos, pos);
            double parsed = Double.parseDouble(raw);
            if (!Double.isFinite(parsed)) {
                throw new JsonException("JSON number out of range: " + raw, startLine, startColumn);
            }
            return new Num(parsed);
        }

        private Value parseLiteral(String expected, Value result) {
            for (int i = 0; i < expected.length(); i++) {
                if (isAtEnd() || peek() != expected.charAt(i)) {
                    throw error("Expected literal '" + expected + "'");
                }
                advance();
            }
            return result;
        }

        private void enterContainer() {
            depth++;
            if (depth > MAX_DEPTH) {
                throw error("Maximum JSON nesting depth (" + MAX_DEPTH + ") exceeded");
            }
        }

        private void skipWhitespace() {
            while (!isAtEnd()) {
                char c = peek();
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    advance();
                } else {
                    return;
                }
            }
        }

        private boolean isAtEnd() {
            return pos >= input.length();
        }

        private char peek() {
            return input.charAt(pos);
        }

        private char advance() {
            char c = input.charAt(pos++);
            if (c == '\r') {
                if (!isAtEnd() && input.charAt(pos) == '\n') {
                    pos++;
                }
                line++;
                column = 1;
            } else if (c == '\n') {
                line++;
                column = 1;
            } else {
                column++;
            }
            return c;
        }

        private JsonException error(String message) {
            return new JsonException(message, line, column);
        }

        private static boolean isAsciiDigit(char c) {
            return c >= '0' && c <= '9';
        }

        private static int hexValue(char c) {
            if (c >= '0' && c <= '9') {
                return c - '0';
            }
            if (c >= 'a' && c <= 'f') {
                return 10 + (c - 'a');
            }
            if (c >= 'A' && c <= 'F') {
                return 10 + (c - 'A');
            }
            return -1;
        }
    }
}
