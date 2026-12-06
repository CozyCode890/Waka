package waka.core.options;

import java.awt.GraphicsEnvironment;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OptionParserTest {

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @Test
    void parsesAllBuiltinSchemesHeadlesslyIntoEditableModels() {
        assertTrue(GraphicsEnvironment.isHeadless(), "Core option tests must run headless");

        List<SchemeDescriptor> builtins = OptionCatalog.builtinSchemes();
        assertEquals(6, builtins.size());
        assertEquals(
                List.of(
                        "weka.classifiers.trees.J48",
                        "weka.classifiers.trees.RandomForest",
                        "weka.classifiers.functions.SMO",
                        "weka.filters.unsupervised.attribute.RemoveUseless",
                        "weka.filters.unsupervised.attribute.Remove",
                        "weka.filters.unsupervised.attribute.Standardize"),
                builtins.stream().map(SchemeDescriptor::className).toList());

        for (SchemeDescriptor scheme : builtins) {
            assertFalse(scheme.options().isEmpty(), "Expected options for " + scheme.className());
            for (OptionSpec spec : scheme.options()) {
                assertFalse(spec.flag().isBlank());
                assertFalse(spec.displayName().isBlank());
            }
            OptionsModel model = new OptionsModel(scheme);
            assertTrue(model.isDefault());
            assertTrue(model.validate().isEmpty(), "Default model invalid for " + scheme.className());
        }
    }

    @Test
    void parsesJ48RandomForestSmoAndRemoveUselessMetadataAndKinds() {
        SchemeDescriptor j48 = OptionCatalog.describe("weka.classifiers.trees.J48");
        assertEquals(OptionKind.DOUBLE, j48.findOption("C").orElseThrow().kind());
        assertEquals("0.25", j48.findOption("C").orElseThrow().defaultValue());
        assertEquals(OptionKind.INT, j48.findOption("M").orElseThrow().kind());
        assertEquals("2", j48.findOption("M").orElseThrow().defaultValue());
        assertEquals(OptionKind.BOOLEAN, j48.findOption("U").orElseThrow().kind());
        assertEquals("false", j48.findOption("U").orElseThrow().defaultValue());
        assertFalse(j48.basicOptions().isEmpty());
        assertFalse(j48.advancedOptions().isEmpty());

        SchemeDescriptor rf = OptionCatalog.describe("weka.classifiers.trees.RandomForest");
        assertEquals(OptionKind.INT, rf.findOption("I").orElseThrow().kind());
        assertEquals(OptionKind.INT, rf.findOption("K").orElseThrow().kind());
        assertEquals(OptionKind.INT, rf.findOption("depth").orElseThrow().kind());
        assertEquals(OptionKind.INT, rf.findOption("S").orElseThrow().kind());

        SchemeDescriptor smo = OptionCatalog.describe("weka.classifiers.functions.SMO");
        assertEquals(OptionKind.DOUBLE, smo.findOption("C").orElseThrow().kind());
        OptionSpec filterType = smo.findOption("N").orElseThrow();
        assertEquals(OptionKind.CHOICE, filterType.kind());
        assertEquals(3, filterType.choices().size());

        OptionSpec kernel = smo.findOption("K").orElseThrow();
        assertEquals(OptionKind.NESTED_SCHEME, kernel.kind());
        assertTrue(kernel.defaultValue().contains("PolyKernel"));
        assertEquals("weka.classifiers.functions.supportVector.Kernel", kernel.nestedBaseClassName());

        OptionSpec calibrator = smo.findOption("calibrator").orElseThrow();
        assertEquals(OptionKind.NESTED_SCHEME, calibrator.kind());
        assertTrue(calibrator.defaultValue().contains("Logistic"));
        assertEquals("weka.classifiers.Classifier", calibrator.nestedBaseClassName());

        SchemeDescriptor ru = OptionCatalog.describe("weka.filters.unsupervised.attribute.RemoveUseless");
        assertEquals(OptionKind.DOUBLE, ru.findOption("M").orElseThrow().kind());
        assertEquals("99.0", ru.findOption("M").orElseThrow().defaultValue());
    }

    @Test
    void infersKindsChoicesAndDefaultsForFlagOnlyOptionHandlerWithoutMetadataOrGetters() {
        SchemeDescriptor descriptor = OptionCatalog.describe(FlagOnlyOptionHandler.class.getName());
        assertEquals(5, descriptor.options().size());

        OptionSpec verbose = descriptor.findOption("V").orElseThrow();
        assertEquals(OptionKind.BOOLEAN, verbose.kind());
        assertEquals("false", verbose.defaultValue());

        OptionSpec folds = descriptor.findOption("F").orElseThrow();
        assertEquals(OptionKind.INT, folds.kind());
        assertEquals("5", folds.defaultValue());

        OptionSpec threshold = descriptor.findOption("L").orElseThrow();
        assertEquals(OptionKind.DOUBLE, threshold.kind());
        assertEquals("0.25", threshold.defaultValue());

        OptionSpec mode = descriptor.findOption("M").orElseThrow();
        assertEquals(OptionKind.CHOICE, mode.kind());
        assertEquals("1", mode.defaultValue());
        assertEquals(
                List.of(
                        new OptionChoice("0", "first"),
                        new OptionChoice("1", "last"),
                        new OptionChoice("2", "median")),
                mode.choices());

        OptionSpec label = descriptor.findOption("T").orElseThrow();
        assertEquals(OptionKind.STRING, label.kind());
        assertEquals("alpha", label.defaultValue());

        OptionsModel model = new OptionsModel(descriptor);
        model.setValue("V", "true");
        model.setValue("F", "10");
        model.setValue("M", "2");
        assertTrue(model.validate().isEmpty());
        assertEquals("-V -F 10 -L 0.25 -M 2 -T alpha", model.toOptionString());
    }

    @Test
    void rejectsBlankOrUnknownSchemeClasses() {
        assertThrows(IllegalArgumentException.class, () -> OptionCatalog.describe(""));
        assertThrows(IllegalArgumentException.class, () -> OptionCatalog.describe("no.such.WekaScheme"));
    }
}
