package waka.core.data;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.zip.GZIPInputStream;

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;
import weka.core.Instances;
import weka.core.converters.AbstractFileLoader;
import weka.core.converters.ArffLoader;
import weka.core.converters.CSVLoader;

/**
 * Loads ARFF, CSV, {@code .arff.gz}, and {@code .arff.bz2} datasets via caller-owned streams.
 *
 * <p>Opening files with {@link Files#newInputStream(Path, java.nio.file.OpenOption...)} inside a
 * {@code try-with-resources} block and calling {@link AbstractFileLoader#reset()} prevents Weka's
 * {@code DataSource} from holding open file handles on Windows after loading finishes.
 */
public final class DatasetLoader {

    private enum Format {
        ARFF,
        CSV
    }

    private enum Compression {
        NONE,
        GZIP,
        BZIP2
    }

    private DatasetLoader() {
    }

    /**
     * Reads {@code file} into Weka {@link Instances}, assigning the last attribute as the default
     * class when no class attribute is already designated.
     *
     * @throws NullPointerException if {@code file} is null
     * @throws IOException if the file does not exist, has an unsupported extension, or fails parsing
     */
    public static Instances load(Path file) throws IOException {
        Objects.requireNonNull(file, "file");
        if (!Files.exists(file)) {
            throw new NoSuchFileException(file.toString());
        }
        if (Files.isDirectory(file)) {
            throw new IOException("Cannot load dataset from directory: " + file);
        }

        Path fileNamePath = file.getFileName();
        String fileName = fileNamePath == null ? "" : fileNamePath.toString().toLowerCase(Locale.ROOT);
        Format format = detectFormat(fileName);
        Compression compression = detectCompression(fileName);

        AbstractFileLoader loader = format == Format.ARFF ? new ArffLoader() : new CSVLoader();
        Instances instances;
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file));
             InputStream decoded = wrapCompression(raw, compression)) {
            loader.setSource(decoded);
            instances = loader.getDataSet();
        } finally {
            resetSafely(loader);
        }

        if (instances == null) {
            throw new IOException("Loader produced no dataset for file: " + file);
        }
        if (instances.classIndex() < 0 && instances.numAttributes() > 0) {
            instances.setClassIndex(instances.numAttributes() - 1);
        }
        return instances;
    }

    private static Format detectFormat(String lowerFileName) throws IOException {
        if (lowerFileName.endsWith(".arff")
                || lowerFileName.endsWith(".arff.gz")
                || lowerFileName.endsWith(".arff.bz2")) {
            return Format.ARFF;
        }
        if (lowerFileName.endsWith(".csv")
                || lowerFileName.endsWith(".csv.gz")
                || lowerFileName.endsWith(".csv.bz2")) {
            return Format.CSV;
        }
        throw new IOException("Unsupported dataset extension: " + lowerFileName);
    }

    private static Compression detectCompression(String lowerFileName) {
        if (lowerFileName.endsWith(".gz")) {
            return Compression.GZIP;
        }
        if (lowerFileName.endsWith(".bz2")) {
            return Compression.BZIP2;
        }
        return Compression.NONE;
    }

    private static InputStream wrapCompression(InputStream raw, Compression compression)
            throws IOException {
        return switch (compression) {
            case NONE -> raw;
            case GZIP -> new GZIPInputStream(raw);
            case BZIP2 -> new BZip2CompressorInputStream(raw);
        };
    }

    private static void resetSafely(AbstractFileLoader loader) {
        try {
            loader.reset();
        } catch (IOException ignored) {
            // The backing InputStream has already been closed by try-with-resources.
        }
    }
}
