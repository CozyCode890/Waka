package waka.core.json;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonTest {

    @Test
    void parsesAndSerializesAllValueTypes() {
        Map<String, Json.Value> nested = new LinkedHashMap<>();
        nested.put("enabled", new Json.Bool(true));
        nested.put("count", new Json.Num(42));

        Map<String, Json.Value> rootEntries = new LinkedHashMap<>();
        rootEntries.put("name", new Json.Str("Waka"));
        rootEntries.put("ratio", new Json.Num(-3.25));
        rootEntries.put("active", new Json.Bool(false));
        rootEntries.put("nothing", Json.Null.INSTANCE);
        rootEntries.put("items", new Json.Arr(List.of(
                new Json.Num(0),
                new Json.Str("ok"),
                new Json.Obj(Map.of()))));
        rootEntries.put("nested", new Json.Obj(nested));

        Json.Obj expected = new Json.Obj(rootEntries);

        String compact = Json.stringify(expected, false);
        assertEquals(expected, Json.parse(compact));

        String pretty = Json.stringify(expected, true);
        assertTrue(pretty.contains("\n  \"name\": \"Waka\""));
        assertEquals(expected, Json.parse(pretty));
    }

    @Test
    void handlesStringEscapesAndUnicode() {
        String json = "{\"escaped\":\"line1\\nline2\\t\\\"quote\\\"\\\\slash\\/\\b\\f\\r\\u0007\\u00e9\\uD83D\\uDE00\"}";
        Json.Obj obj = assertInstanceOf(Json.Obj.class, Json.parse(json));
        String decoded = obj.getString("escaped").orElseThrow();
        assertEquals("line1\nline2\t\"quote\"\\slash/\b\f\r\u0007\u00e9\uD83D\uDE00", decoded);

        String reserialized = Json.stringify(obj, false);
        assertEquals(obj, Json.parse(reserialized));
    }

    @Test
    void parsesScientificNotationAndEmptyContainers() {
        Json.Value arr = Json.parse(" [ 1e2 , -2.5E-1 , {} , [] ] ");
        Json.Arr expected = new Json.Arr(List.of(
                new Json.Num(100.0),
                new Json.Num(-0.25),
                new Json.Obj(Map.of()),
                new Json.Arr(List.of())));
        assertEquals(expected, arr);
    }

    @Test
    void reportsExactLineAndColumnOnSyntaxErrors() {
        String trailingComma = "{\n  \"key\": [\n    1,\n    ]\n}";
        Json.JsonException ex = assertThrows(Json.JsonException.class, () -> Json.parse(trailingComma));
        assertEquals(4, ex.line());
        assertEquals(5, ex.column());
        assertTrue(ex.getMessage().contains("line 4, column 5"));

        String crlfInvalidLiteral = "{\r\n  \"a\": tru\r\n}";
        Json.JsonException crlfEx = assertThrows(
                Json.JsonException.class, () -> Json.parse(crlfInvalidLiteral));
        assertEquals(2, crlfEx.line());
        assertEquals(11, crlfEx.column());
    }

    @Test
    void rejectsInvalidNumbersStringsAndTrailingTokens() {
        assertThrows(Json.JsonException.class, () -> Json.parse(""));
        assertThrows(Json.JsonException.class, () -> Json.parse("01"));
        assertThrows(Json.JsonException.class, () -> Json.parse("1."));
        assertThrows(Json.JsonException.class, () -> Json.parse("1e+"));
        assertThrows(Json.JsonException.class, () -> Json.parse("\"unterminated"));
        assertThrows(Json.JsonException.class, () -> Json.parse("\"raw\nnewline\""));
        assertThrows(Json.JsonException.class, () -> Json.parse("\"bad\\x\""));
        assertThrows(Json.JsonException.class, () -> Json.parse("{\"a\" 1}"));
        assertThrows(Json.JsonException.class, () -> Json.parse("{} 123"));
        assertThrows(IllegalArgumentException.class, () -> new Json.Num(Double.NaN));
    }
}
