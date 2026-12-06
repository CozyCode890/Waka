package waka.core.options;

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Vector;

import weka.core.Option;
import weka.core.OptionHandler;
import weka.core.Utils;

/**
 * Test {@link OptionHandler} exposing only {@code listOptions()}, {@code setOptions()}, and
 * {@code getOptions()}, with zero {@code @OptionMetadata} annotations and zero JavaBeans
 * getters/setters.
 */
public class FlagOnlyOptionHandler implements OptionHandler {

    private boolean verbose;
    private int folds = 5;
    private double threshold = 0.25;
    private int mode = 1;
    private String label = "alpha";

    public FlagOnlyOptionHandler() {
    }

    @Override
    public Enumeration<Option> listOptions() {
        Vector<Option> options = new Vector<>();
        options.add(new Option("\tEnable verbose logging.", "V", 0, "-V"));
        options.add(new Option("\tNumber of folds (default 5).", "F", 1, "-F <num>"));
        options.add(new Option("\tThreshold value (default 0.25).", "L", 1, "-L <double>"));
        options.add(new Option(
                "\tSelection mode (0=first, 1=last, 2=median).",
                "M",
                1,
                "-M <0|1|2>"));
        options.add(new Option("\tTag label text.", "T", 1, "-T <string>"));
        return options.elements();
    }

    @Override
    public void setOptions(String[] options) throws Exception {
        verbose = Utils.getFlag('V', options);

        String foldsValue = Utils.getOption('F', options);
        folds = foldsValue.isEmpty() ? 5 : Integer.parseInt(foldsValue);

        String thresholdValue = Utils.getOption('L', options);
        threshold = thresholdValue.isEmpty() ? 0.25 : Double.parseDouble(thresholdValue);

        String modeValue = Utils.getOption('M', options);
        mode = modeValue.isEmpty() ? 1 : Integer.parseInt(modeValue);
        if (mode < 0 || mode > 2) {
            throw new IllegalArgumentException("Mode must be 0, 1, or 2: " + mode);
        }

        String labelValue = Utils.getOption('T', options);
        label = labelValue.isEmpty() ? "alpha" : labelValue;

        Utils.checkForRemainingOptions(options);
    }

    @Override
    public String[] getOptions() {
        List<String> result = new ArrayList<>();
        if (verbose) {
            result.add("-V");
        }
        result.add("-F");
        result.add(Integer.toString(folds));
        result.add("-L");
        result.add(Double.toString(threshold));
        result.add("-M");
        result.add(Integer.toString(mode));
        result.add("-T");
        result.add(label);
        return result.toArray(String[]::new);
    }

    // Deliberately avoid get*/is* naming so java.beans.Introspector finds zero properties.
    boolean readVerbose() {
        return verbose;
    }

    int readFolds() {
        return folds;
    }

    double readThreshold() {
        return threshold;
    }

    int readMode() {
        return mode;
    }

    String readLabel() {
        return label;
    }

    void writeValues(boolean verbose, int folds, double threshold, int mode, String label) {
        this.verbose = verbose;
        this.folds = folds;
        this.threshold = threshold;
        this.mode = mode;
        this.label = label;
    }
}
