package waka.core.packages;

/**
 * Consumer receiving line-by-line diagnostic and progress logs from Weka package operations.
 */
@FunctionalInterface
public interface PackageLogSink {

    /** Appends one complete log line emitted during package management. */
    void append(String line);
}
