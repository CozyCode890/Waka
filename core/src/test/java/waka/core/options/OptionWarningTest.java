package waka.core.options;

import java.awt.GraphicsEnvironment;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OptionWarningTest {

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @Test
    void warnsWhenJ48DropsConfidenceFactorUnderUnprunedOrReducedErrorPruning() {
        assertTrue(GraphicsEnvironment.isHeadless());

        OptionsModel unpruned = new OptionsModel(OptionCatalog.describe("weka.classifiers.trees.J48"));
        OptionApplyResult unprunedResult = unpruned.applyOptionStringDetailed("-U -C 0.1");
        assertTrue(unprunedResult.error().isEmpty());
        assertFalse(unprunedResult.effectiveOptionString().contains("-C"));
        assertEquals(unprunedResult.warnings(), unpruned.lastWarnings());

        OptionWarning unprunedWarning = unprunedResult.warnings().stream()
                .filter(w -> "C".equals(w.flag()))
                .findFirst()
                .orElseThrow();
        assertEquals("0.1", unprunedWarning.requestedValue());
        assertEquals("(dropped)", unprunedWarning.effectiveValue());
        assertTrue(unprunedWarning.message().contains("-C"));
        assertTrue(unprunedWarning.message().toLowerCase(Locale.ROOT).contains("drop"));

        OptionsModel reducedError = new OptionsModel(OptionCatalog.describe("weka.classifiers.trees.J48"));
        OptionApplyResult repResult = reducedError.applyOptionStringDetailed("-R -C 0.1");
        assertTrue(repResult.error().isEmpty());
        assertFalse(repResult.effectiveOptionString().contains("-C"));

        OptionWarning repWarning = repResult.warnings().stream()
                .filter(w -> "C".equals(w.flag()))
                .findFirst()
                .orElseThrow();
        assertEquals("0.1", repWarning.requestedValue());
        assertEquals("(dropped)", repWarning.effectiveValue());
        assertTrue(repWarning.message().contains("-C"));
        assertTrue(repWarning.message().toLowerCase(Locale.ROOT).contains("drop"));

        OptionsModel formEdited = new OptionsModel(OptionCatalog.describe("weka.classifiers.trees.J48"));
        formEdited.setValue("C", "0.15");
        formEdited.setValue("U", "true");
        List<OptionWarning> modelWarnings = formEdited.refreshWarnings();
        assertEquals(1, modelWarnings.size());
        assertEquals("C", modelWarnings.getFirst().flag());
        assertEquals("0.15", modelWarnings.getFirst().requestedValue());
        assertEquals("(dropped)", modelWarnings.getFirst().effectiveValue());
    }

    @Test
    void warnsWhenRemoveUselessTruncatesMaximumVariancePercentage() {
        OptionsModel ru = new OptionsModel(
                OptionCatalog.describe("weka.filters.unsupervised.attribute.RemoveUseless"));
        OptionApplyResult result = ru.applyOptionStringDetailed("-M 50.5");

        assertTrue(result.error().isEmpty());
        assertEquals("-M 50.0", result.effectiveOptionString());
        assertEquals(1, result.warnings().size());

        OptionWarning warning = result.warnings().getFirst();
        assertEquals("M", warning.flag());
        assertEquals("50.5", warning.requestedValue());
        assertEquals("50.0", warning.effectiveValue());
        assertTrue(warning.message().contains("-M"));
        assertTrue(warning.message().contains("50.5"));
        assertTrue(warning.message().contains("50.0"));

        OptionsModel formRu = new OptionsModel(
                OptionCatalog.describe("weka.filters.unsupervised.attribute.RemoveUseless"));
        formRu.setValue("M", "50.5");
        List<OptionWarning> formWarnings = OptionCodec.detectModelWarnings(formRu);
        assertEquals(1, formWarnings.size());
        assertEquals("M", formWarnings.getFirst().flag());
        assertEquals("50.5", formWarnings.getFirst().requestedValue());
        assertEquals("50.0", formWarnings.getFirst().effectiveValue());
    }

    @Test
    void doesNotEmitFalseWarningsForEquivalentNumericFormattingOrNestedDefaults() {
        OptionsModel j48 = new OptionsModel(OptionCatalog.describe("weka.classifiers.trees.J48"));
        OptionApplyResult result = j48.applyOptionStringDetailed("-C 0.30 -M 4");

        assertTrue(result.error().isEmpty());
        assertTrue(result.warnings().isEmpty(), () -> "Unexpected warnings: " + result.warnings());
        assertEquals("-C 0.3 -M 4", result.effectiveOptionString());

        OptionsModel smo = new OptionsModel(OptionCatalog.describe("weka.classifiers.functions.SMO"));
        OptionApplyResult smoResult = smo.applyOptionStringDetailed(
                "-K \"weka.classifiers.functions.supportVector.RBFKernel -G 0.5\"");
        assertTrue(smoResult.error().isEmpty());
        assertTrue(smoResult.warnings().isEmpty(),
                () -> "Unexpected nested warnings: " + smoResult.warnings());
    }

    @Test
    void catalogProvidesNonEmptyParsableSchemesForAllSixCategories() {
        for (SchemeCategory category : SchemeCategory.values()) {
            List<SchemeDescriptor> schemes = OptionCatalog.schemesFor(category);
            assertFalse(schemes.isEmpty(), "Expected schemes for category " + category);

            SchemeDescriptor defaultScheme = OptionCatalog.defaultSchemeFor(category);
            assertNotNull(defaultScheme);
            assertEquals(defaultScheme, schemes.getFirst());

            for (SchemeDescriptor scheme : schemes) {
                assertFalse(scheme.className().isBlank());
                assertFalse(scheme.category().isBlank());
                OptionsModel model = new OptionsModel(scheme);
                assertTrue(model.validate().isEmpty(),
                        () -> "Default options failed validation for " + scheme.className() + ": " + model.validate());
                assertNotNull(model.toOptionString());
            }
        }

        assertEquals("Attribute Evaluator",
                OptionCatalog.defaultSchemeFor(SchemeCategory.ATTRIBUTE_EVALUATOR).category());
        assertEquals("Attribute Search",
                OptionCatalog.defaultSchemeFor(SchemeCategory.ATTRIBUTE_SEARCH).category());
    }
}
