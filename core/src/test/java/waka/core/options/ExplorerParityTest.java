package waka.core.options;

import java.awt.GraphicsEnvironment;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import weka.classifiers.functions.Logistic;
import weka.classifiers.functions.SMO;
import weka.classifiers.functions.supportVector.PolyKernel;
import weka.classifiers.functions.supportVector.RBFKernel;
import weka.classifiers.trees.J48;
import weka.classifiers.trees.RandomForest;
import weka.core.OptionHandler;
import weka.core.SelectedTag;
import weka.core.Utils;
import weka.filters.unsupervised.attribute.RemoveUseless;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless Explorer parity test comparing Waka's {@link OptionsModel} and {@link OptionCodec}
 * against Weka 3.8.7 JavaBeans setters and {@code Utils.joinOptions(oracle.getOptions())}, plus
 * round-trip getter verification after reloading into fresh Weka instances.
 */
class ExplorerParityTest {

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @Test
    void matchesWekaOracleAndGettersForJ48AcrossFourParameterSets() throws Exception {
        assertTrue(GraphicsEnvironment.isHeadless());

        // Set 1: defaults
        verifyJ48Parity(new J48(), model -> {
        });

        // Set 2: confidence factor + min leaf instances + binary splits
        J48 prunedTuned = new J48();
        prunedTuned.setConfidenceFactor(0.15f);
        prunedTuned.setMinNumObj(5);
        prunedTuned.setBinarySplits(true);
        verifyJ48Parity(prunedTuned, model -> {
            model.setValue("C", "0.15");
            model.setValue("M", "5");
            model.setValue("B", "true");
        });

        // Set 3: unpruned + subtree raising disabled
        J48 unpruned = new J48();
        unpruned.setUnpruned(true);
        unpruned.setMinNumObj(4);
        unpruned.setSubtreeRaising(false);
        verifyJ48Parity(unpruned, model -> {
            model.setValue("U", "true");
            model.setValue("M", "4");
            model.setValue("S", "true");
        });

        // Set 4: reduced-error pruning + folds + seed
        J48 rep = new J48();
        rep.setReducedErrorPruning(true);
        rep.setNumFolds(5);
        rep.setSeed(42);
        verifyJ48Parity(rep, model -> {
            model.setValue("R", "true");
            model.setValue("N", "5");
            model.setValue("Q", "42");
        });
    }

    @Test
    void matchesWekaOracleAndGettersForRandomForestAcrossThreeParameterSets() throws Exception {
        // Set 1: defaults
        verifyRandomForestParity(new RandomForest(), model -> {
        });

        // Set 2: iterations + features per split + max depth + seed
        RandomForest tuned = new RandomForest();
        tuned.setNumIterations(50);
        tuned.setNumFeatures(4);
        tuned.setMaxDepth(8);
        tuned.setSeed(7);
        verifyRandomForestParity(tuned, model -> {
            model.setValue("I", "50");
            model.setValue("K", "4");
            model.setValue("depth", "8");
            model.setValue("S", "7");
        });

        // Set 3: bag size + slots + OOB + random tie-breaking
        RandomForest oob = new RandomForest();
        oob.setNumIterations(25);
        oob.setBagSizePercent(80);
        oob.setNumExecutionSlots(2);
        oob.setCalcOutOfBag(true);
        oob.setBreakTiesRandomly(true);
        verifyRandomForestParity(oob, model -> {
            model.setValue("I", "25");
            model.setValue("P", "80");
            model.setValue("num-slots", "2");
            model.setValue("O", "true");
            model.setValue("B", "true");
        });
    }

    @Test
    void matchesWekaOracleAndGettersForSmoAcrossFourParameterSets() throws Exception {
        // Set 1: defaults
        verifySmoParity(new SMO(), model -> {
        });

        // Set 2: C + standardize filter + calibration models + folds + seed
        SMO calibrated = new SMO();
        calibrated.setC(2.5);
        calibrated.setFilterType(new SelectedTag(SMO.FILTER_STANDARDIZE, SMO.TAGS_FILTER));
        calibrated.setBuildCalibrationModels(true);
        calibrated.setNumFolds(5);
        calibrated.setRandomSeed(13);
        verifySmoParity(calibrated, model -> {
            model.setValue("C", "2.5");
            model.setValue("N", Integer.toString(SMO.FILTER_STANDARDIZE));
            model.setValue("M", "true");
            model.setValue("V", "5");
            model.setValue("W", "13");
        });

        // Set 3: nested RBFKernel + no filter + custom Logistic calibrator
        SMO rbfSmo = new SMO();
        rbfSmo.setC(0.5);
        rbfSmo.setFilterType(new SelectedTag(SMO.FILTER_NONE, SMO.TAGS_FILTER));
        RBFKernel rbf = new RBFKernel();
        rbf.setGamma(0.5);
        rbfSmo.setKernel(rbf);
        Logistic logistic = new Logistic();
        logistic.setRidge(1.0E-5);
        rbfSmo.setCalibrator(logistic);
        verifySmoParity(rbfSmo, model -> {
            model.setValue("C", "0.5");
            model.setValue("N", Integer.toString(SMO.FILTER_NONE));
            model.setValue("K", "weka.classifiers.functions.supportVector.RBFKernel -G 0.5");
            model.setValue("calibrator", "weka.classifiers.functions.Logistic -R 1.0E-5");
        });

        // Set 4: nested PolyKernel exponent + lower-order terms, preserving default calibrator
        SMO polySmo = new SMO();
        PolyKernel poly = new PolyKernel();
        poly.setExponent(2.0);
        poly.setUseLowerOrder(true);
        polySmo.setKernel(poly);
        verifySmoParity(polySmo, model ->
                model.setValue("K", "weka.classifiers.functions.supportVector.PolyKernel -E 2.0 -L"));
    }

    @Test
    void matchesWekaOracleAndGettersForRemoveUselessAcrossThreeParameterSets() throws Exception {
        // Set 1: default 99.0
        verifyRemoveUselessParity(new RemoveUseless(), model -> {
        });

        // Set 2: 95.0
        RemoveUseless ninetyFive = new RemoveUseless();
        ninetyFive.setMaximumVariancePercentageAllowed(95.0);
        verifyRemoveUselessParity(ninetyFive, model -> model.setValue("M", "95.0"));

        // Set 3: 50.0. Not 50.5: Weka 3.8.7's own RemoveUseless.setOptions truncates -M to a
        // whole number ("-M 50.5" reads back as "-M 50.0"), so a fractional value cannot survive
        // any option-string round trip, in Waka or in Weka's command line.
        RemoveUseless fifty = new RemoveUseless();
        fifty.setMaximumVariancePercentageAllowed(50.0);
        verifyRemoveUselessParity(fifty, model -> model.setValue("M", "50.0"));
    }

    @Test
    void matchesOracleAndRoundTripForFlagOnlyOptionHandlerWithoutOverrides() throws Exception {
        SchemeDescriptor descriptor = OptionCatalog.describe(FlagOnlyOptionHandler.class.getName());

        // Set 1: defaults
        FlagOnlyOptionHandler def = new FlagOnlyOptionHandler();
        verifyFlagOnlyParity(descriptor, def, model -> {
        });

        // Set 2: verbose + custom folds + mode 0
        FlagOnlyOptionHandler custom1 = new FlagOnlyOptionHandler();
        custom1.writeValues(true, 10, 0.75, 0, "beta");
        verifyFlagOnlyParity(descriptor, custom1, model -> {
            model.setValue("V", "true");
            model.setValue("F", "10");
            model.setValue("L", "0.75");
            model.setValue("M", "0");
            model.setValue("T", "beta");
        });

        // Set 3: label with spaces + mode 2
        FlagOnlyOptionHandler custom2 = new FlagOnlyOptionHandler();
        custom2.writeValues(false, 3, 1.5, 2, "custom label");
        verifyFlagOnlyParity(descriptor, custom2, model -> {
            model.setValue("F", "3");
            model.setValue("L", "1.5");
            model.setValue("M", "2");
            model.setValue("T", "custom label");
        });
    }

    @FunctionalInterface
    private interface ModelMutator {
        void apply(OptionsModel model);
    }

    private static void verifyJ48Parity(J48 oracle, ModelMutator mutator) throws Exception {
        String oracleCli = Utils.joinOptions(oracle.getOptions());
        OptionsModel model = new OptionsModel(OptionCatalog.describe(J48.class.getName()));
        mutator.apply(model);

        assertTrue(model.validate().isEmpty());
        String wakaCli = model.toOptionString();
        assertEquals(oracleCli, wakaCli);

        J48 fresh = new J48();
        fresh.setOptions(Utils.splitOptions(wakaCli));
        assertEquals(oracle.getConfidenceFactor(), fresh.getConfidenceFactor(), 1e-6f);
        assertEquals(oracle.getMinNumObj(), fresh.getMinNumObj());
        assertEquals(oracle.getUnpruned(), fresh.getUnpruned());
        assertEquals(oracle.getBinarySplits(), fresh.getBinarySplits());
        assertEquals(oracle.getReducedErrorPruning(), fresh.getReducedErrorPruning());
        assertEquals(oracle.getNumFolds(), fresh.getNumFolds());
        assertEquals(oracle.getSeed(), fresh.getSeed());
        assertEquals(oracle.getSubtreeRaising(), fresh.getSubtreeRaising());
        assertEquals(oracleCli, Utils.joinOptions(fresh.getOptions()));

        OptionsModel reloaded = new OptionsModel(model.scheme());
        assertTrue(reloaded.applyOptionString(oracleCli).isEmpty());
        assertEquals(oracleCli, reloaded.toOptionString());
    }

    private static void verifyRandomForestParity(RandomForest oracle, ModelMutator mutator)
            throws Exception {
        String oracleCli = Utils.joinOptions(oracle.getOptions());
        OptionsModel model = new OptionsModel(OptionCatalog.describe(RandomForest.class.getName()));
        mutator.apply(model);

        assertTrue(model.validate().isEmpty());
        String wakaCli = model.toOptionString();
        assertEquals(oracleCli, wakaCli);

        RandomForest fresh = new RandomForest();
        fresh.setOptions(Utils.splitOptions(wakaCli));
        assertEquals(oracle.getNumIterations(), fresh.getNumIterations());
        assertEquals(oracle.getNumFeatures(), fresh.getNumFeatures());
        assertEquals(oracle.getMaxDepth(), fresh.getMaxDepth());
        assertEquals(oracle.getSeed(), fresh.getSeed());
        assertEquals(oracle.getBagSizePercent(), fresh.getBagSizePercent());
        assertEquals(oracle.getNumExecutionSlots(), fresh.getNumExecutionSlots());
        assertEquals(oracle.getCalcOutOfBag(), fresh.getCalcOutOfBag());
        assertEquals(oracle.getBreakTiesRandomly(), fresh.getBreakTiesRandomly());
        assertEquals(oracleCli, Utils.joinOptions(fresh.getOptions()));

        OptionsModel reloaded = new OptionsModel(model.scheme());
        assertTrue(reloaded.applyOptionString(oracleCli).isEmpty());
        assertEquals(oracleCli, reloaded.toOptionString());
    }

    private static void verifySmoParity(SMO oracle, ModelMutator mutator) throws Exception {
        String oracleCli = Utils.joinOptions(oracle.getOptions());
        OptionsModel model = new OptionsModel(OptionCatalog.describe(SMO.class.getName()));
        mutator.apply(model);

        assertTrue(model.validate().isEmpty());
        String wakaCli = model.toOptionString();
        assertEquals(oracleCli, wakaCli);

        SMO fresh = new SMO();
        fresh.setOptions(Utils.splitOptions(wakaCli));
        assertEquals(oracle.getC(), fresh.getC(), 1e-12);
        assertEquals(oracle.getToleranceParameter(), fresh.getToleranceParameter(), 1e-12);
        assertEquals(oracle.getEpsilon(), fresh.getEpsilon(), 1e-15);
        assertEquals(
                oracle.getFilterType().getSelectedTag().getID(),
                fresh.getFilterType().getSelectedTag().getID());
        assertEquals(oracle.getBuildCalibrationModels(), fresh.getBuildCalibrationModels());
        assertEquals(oracle.getNumFolds(), fresh.getNumFolds());
        assertEquals(oracle.getRandomSeed(), fresh.getRandomSeed());
        assertEquals(oracle.getKernel().getClass(), fresh.getKernel().getClass());
        assertEquals(
                Utils.joinOptions(oracle.getKernel().getOptions()),
                Utils.joinOptions(fresh.getKernel().getOptions()));
        assertEquals(oracle.getCalibrator().getClass(), fresh.getCalibrator().getClass());
        OptionHandler oracleCalibrator = assertInstanceOf(OptionHandler.class, oracle.getCalibrator());
        OptionHandler freshCalibrator = assertInstanceOf(OptionHandler.class, fresh.getCalibrator());
        assertEquals(
                Utils.joinOptions(oracleCalibrator.getOptions()),
                Utils.joinOptions(freshCalibrator.getOptions()));
        assertEquals(oracleCli, Utils.joinOptions(fresh.getOptions()));

        OptionsModel reloaded = new OptionsModel(model.scheme());
        assertTrue(reloaded.applyOptionString(oracleCli).isEmpty());
        assertEquals(oracleCli, reloaded.toOptionString());
    }

    private static void verifyRemoveUselessParity(RemoveUseless oracle, ModelMutator mutator)
            throws Exception {
        String oracleCli = Utils.joinOptions(oracle.getOptions());
        OptionsModel model = new OptionsModel(OptionCatalog.describe(RemoveUseless.class.getName()));
        mutator.apply(model);

        assertTrue(model.validate().isEmpty());
        String wakaCli = model.toOptionString();
        assertEquals(oracleCli, wakaCli);

        RemoveUseless fresh = new RemoveUseless();
        fresh.setOptions(Utils.splitOptions(wakaCli));
        assertEquals(
                oracle.getMaximumVariancePercentageAllowed(),
                fresh.getMaximumVariancePercentageAllowed(),
                1e-9);
        assertEquals(oracleCli, Utils.joinOptions(fresh.getOptions()));

        OptionsModel reloaded = new OptionsModel(model.scheme());
        assertTrue(reloaded.applyOptionString(oracleCli).isEmpty());
        assertEquals(oracleCli, reloaded.toOptionString());
    }

    private static void verifyFlagOnlyParity(
            SchemeDescriptor descriptor, FlagOnlyOptionHandler oracle, ModelMutator mutator)
            throws Exception {
        String oracleCli = Utils.joinOptions(oracle.getOptions());
        OptionsModel model = new OptionsModel(descriptor);
        mutator.apply(model);

        assertTrue(model.validate().isEmpty());
        String wakaCli = model.toOptionString();
        assertEquals(oracleCli, wakaCli);

        FlagOnlyOptionHandler fresh = new FlagOnlyOptionHandler();
        fresh.setOptions(Utils.splitOptions(wakaCli));
        assertEquals(oracle.readVerbose(), fresh.readVerbose());
        assertEquals(oracle.readFolds(), fresh.readFolds());
        assertEquals(oracle.readThreshold(), fresh.readThreshold(), 1e-12);
        assertEquals(oracle.readMode(), fresh.readMode());
        assertEquals(oracle.readLabel(), fresh.readLabel());
        assertEquals(oracleCli, Utils.joinOptions(fresh.getOptions()));

        OptionsModel reloaded = new OptionsModel(descriptor);
        assertTrue(reloaded.applyOptionString(oracleCli).isEmpty());
        assertEquals(oracleCli, reloaded.toOptionString());
    }
}
