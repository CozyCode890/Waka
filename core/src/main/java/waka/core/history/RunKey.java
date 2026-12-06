package waka.core.history;

/**
 * Lookup key pairing a canonical CLI option string with a dataset SHA-256 fingerprint.
 */
public record RunKey(String optionString, String datasetFingerprint) {

    public RunKey {
        optionString = optionString == null ? "" : optionString;
        datasetFingerprint = datasetFingerprint == null ? "" : datasetFingerprint;
    }
}
