package waka.core.options;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OptionCodecTest {

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @Test
    void syncsTwoWayAcrossFormEditsAndCliStrings() {
        assertTrue(GraphicsEnvironment.isHeadless());

        OptionsModel j48 = new OptionsModel(OptionCatalog.describe("weka.classifiers.trees.J48"));
        assertEquals("-C 0.25 -M 2", j48.toOptionString());

        Optional<String> applied = j48.applyOptionString("-C 0.15 -M 7 -B");
        assertTrue(applied.isEmpty(), () -> "Unexpected error: " + applied.orElse(""));
        assertEquals("0.15", j48.valueOf("C"));
        assertEquals("7", j48.valueOf("M"));
        assertEquals("true", j48.valueOf("B"));
        assertEquals("false", j48.valueOf("U"));

        j48.resetToDefaults();
        assertTrue(j48.isDefault());
        assertEquals("-C 0.25 -M 2", j48.toOptionString());

        OptionsModel remove = new OptionsModel(
                OptionCatalog.describe("weka.filters.unsupervised.attribute.Remove"));
        remove.setValue("R", "1-3,5");
        remove.setValue("V", "true");
        assertEquals("-V -R 1-3,5", remove.toOptionString());
        assertTrue(remove.applyOptionString("").isEmpty());
        assertEquals("false", remove.valueOf("V"));
        assertEquals("", remove.valueOf("R"));

        OptionsModel standardize = new OptionsModel(
                OptionCatalog.describe("weka.filters.unsupervised.attribute.Standardize"));
        standardize.setValue("unset-class-temporarily", "true");
        assertEquals("-unset-class-temporarily", standardize.toOptionString());
        assertTrue(standardize.applyOptionString("").isEmpty());
        assertEquals("false", standardize.valueOf("unset-class-temporarily"));
    }

    @Test
    void preservesWekaQuotingForNestedSchemesAndStringsWithSpaces() {
        OptionsModel smo = new OptionsModel(OptionCatalog.describe("weka.classifiers.functions.SMO"));
        String before = smo.toOptionString();

        Optional<String> err = smo.applyOptionString(
                "-C 2.0 -N 1 -M -K \"weka.classifiers.functions.supportVector.RBFKernel -G 0.5\"");
        assertTrue(err.isEmpty(), () -> "Unexpected error: " + err.orElse(""));
        assertEquals("2.0", smo.valueOf("C"));
        assertEquals("1", smo.valueOf("N"));
        assertEquals("true", smo.valueOf("M"));
        assertTrue(smo.valueOf("K").startsWith("weka.classifiers.functions.supportVector.RBFKernel"));
        assertTrue(smo.toOptionString().contains("-G 0.5"));

        smo.resetToDefaults();
        assertEquals(before, smo.toOptionString());

        OptionsModel custom = new OptionsModel(OptionCatalog.describe(FlagOnlyOptionHandler.class.getName()));
        custom.setValue("T", "two words");
        String cli = custom.toOptionString();
        assertTrue(cli.contains("\"two words\""));
        OptionsModel reparsed = new OptionsModel(custom.scheme());
        assertTrue(reparsed.applyOptionString(cli).isEmpty());
        assertEquals("two words", reparsed.valueOf("T"));
    }

    @Test
    void reportsClearErrorsForInvalidNestedOptionStringsWithoutCorruptingModel() {
        OptionsModel smo = new OptionsModel(OptionCatalog.describe("weka.classifiers.functions.SMO"));
        smo.setValue("C", "3.0");
        String snapshot = smo.toOptionString();

        List<String> invalidInputs = List.of(
                "-K \"com.example.NonExistentKernel\"",
                "-K \"weka.classifiers.trees.J48\"",
                "-K \"weka.classifiers.functions.supportVector.PolyKernel -unknownFlag 9\"",
                "-K \"weka.classifiers.functions.supportVector.PolyKernel -E notANumber\"",
                "-K \"\"",
                "-K \"weka.classifiers.functions.supportVector.PolyKernel \\\"unclosed\"",
                "-calibrator \"weka.classifiers.functions.supportVector.PolyKernel\"",
                "-calibrator \"weka.classifiers.functions.Logistic -bogus 1\"");

        for (String badCli : invalidInputs) {
            Optional<String> error = smo.applyOptionString(badCli);
            assertTrue(error.isPresent(), "Expected error for: " + badCli);
            assertFalse(error.get().isBlank(), "Error message must not be blank for: " + badCli);
            assertEquals("3.0", smo.valueOf("C"), "Failed applyOptionString must leave model unchanged");
            assertEquals(snapshot, smo.toOptionString());
        }

        smo.setValue("K", "weka.classifiers.trees.J48");
        Optional<String> fieldErr = smo.validateOption("K");
        assertTrue(fieldErr.isPresent());
        assertTrue(fieldErr.get().contains("-K"));

        smo.setValue("K", "com.example.MissingKernel");
        Optional<String> missingErr = smo.validate();
        assertTrue(missingErr.isPresent());
        assertTrue(missingErr.get().contains("-K"));
    }

    @Test
    void reportsClearErrorsForConflictingOrInvalidFlags() {
        OptionsModel j48 = new OptionsModel(OptionCatalog.describe("weka.classifiers.trees.J48"));

        Optional<String> syntaxErr = j48.applyOptionString("-C \"unterminated");
        assertTrue(syntaxErr.isPresent());

        // Weka 3.8.7 does not reject "-U -C 0.15": J48 prints a warning and silently drops -C.
        // Waka must show exactly what Weka will run, so the dropped -C is gone from the output.
        assertTrue(j48.applyOptionString("-U -C 0.15").isEmpty());
        assertEquals("-U -M 2", j48.toOptionString());

        Optional<String> badNumberErr = j48.applyOptionString("-M abc");
        assertTrue(badNumberErr.isPresent());

        Optional<String> unknownFlagErr = j48.applyOptionString("-nonexistent 42");
        assertTrue(unknownFlagErr.isPresent());

        Optional<String> missingArgErr = j48.applyOptionString("-C");
        assertTrue(missingArgErr.isPresent());
        assertTrue(missingArgErr.get().contains("-C"));
    }

    @Test
    void coreMainSourcesContainZeroJavaFxImports() throws IOException {
        Path coreMainJava = resolveCoreMainJava();
        List<Path> files;
        try (Stream<Path> walk = Files.walk(coreMainJava)) {
            files = walk.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".java"))
                    .sorted()
                    .toList();
        }
        assertFalse(files.isEmpty());
        for (Path file : files) {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (String line : lines) {
                String trimmed = line.trim();
                assertFalse(
                        trimmed.startsWith("import javafx."),
                        "Forbidden JavaFX import in core: " + file + " -> " + trimmed);
            }
        }
    }

    private static Path resolveCoreMainJava() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.isDirectory(cwd.resolve("src/main/java"))) {
            return cwd.resolve("src/main/java");
        }
        if (Files.isDirectory(cwd.resolve("core/src/main/java"))) {
            return cwd.resolve("core/src/main/java");
        }
        throw new IllegalStateException("Could not locate core/src/main/java from " + cwd);
    }
}
