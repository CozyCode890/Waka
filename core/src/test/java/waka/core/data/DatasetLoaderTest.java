package waka.core.data;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import weka.core.Attribute;
import weka.core.Instance;
import weka.core.Instances;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatasetLoaderTest {

    @BeforeAll
    static void forceHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    @Test
    void loadsArffCsvGzipAndBzip2AndReleasesWindowsFileHandles(@TempDir Path tempDir) throws IOException {
        Path arffFile = tempDir.resolve("iris.arff");
        copyIrisResource(arffFile);

        Instances fromArff = DatasetLoader.load(arffFile);
        assertEquals(150, fromArff.numInstances());
        assertEquals(5, fromArff.numAttributes());

        Path csvFile = tempDir.resolve("iris.csv");
        writeCsvFromInstances(fromArff, csvFile);

        Path gzFile = tempDir.resolve("iris.arff.gz");
        try (InputStream in = Files.newInputStream(arffFile);
             OutputStream out = new GZIPOutputStream(new BufferedOutputStream(Files.newOutputStream(gzFile)))) {
            in.transferTo(out);
        }

        Path bz2File = tempDir.resolve("iris.arff.bz2");
        try (InputStream in = Files.newInputStream(arffFile);
             OutputStream out = new BZip2CompressorOutputStream(
                     new BufferedOutputStream(Files.newOutputStream(bz2File)))) {
            in.transferTo(out);
        }

        Instances fromCsv = DatasetLoader.load(csvFile);
        Instances fromGz = DatasetLoader.load(gzFile);
        Instances fromBz2 = DatasetLoader.load(bz2File);

        assertEquals(150, fromCsv.numInstances());
        assertEquals(5, fromCsv.numAttributes());
        assertEquals(150, fromGz.numInstances());
        assertEquals(5, fromGz.numAttributes());
        assertEquals(150, fromBz2.numInstances());
        assertEquals(5, fromBz2.numAttributes());

        String arffHash = DatasetFingerprint.sha256(fromArff);
        String gzHash = DatasetFingerprint.sha256(fromGz);
        String bz2Hash = DatasetFingerprint.sha256(fromBz2);

        assertEquals(64, arffHash.length());
        assertEquals(arffHash, gzHash);
        assertEquals(arffHash, bz2Hash);

        // Immediately deleting loaded files verifies that no stream or file handle leaked on Windows.
        Files.delete(arffFile);
        Files.delete(csvFile);
        Files.delete(gzFile);
        Files.delete(bz2File);
        assertFalse(Files.exists(arffFile));
        assertFalse(Files.exists(csvFile));
        assertFalse(Files.exists(gzFile));
        assertFalse(Files.exists(bz2File));
    }

    @Test
    void rejectsMissingOrUnsupportedFilesAndClosesStreamOnCorruptArchive(@TempDir Path tempDir) throws IOException {
        Path missing = tempDir.resolve("missing.arff");
        assertThrows(IOException.class, () -> DatasetLoader.load(missing));

        Path unsupported = tempDir.resolve("notes.txt");
        Files.writeString(unsupported, "hello", StandardCharsets.UTF_8);
        assertThrows(IOException.class, () -> DatasetLoader.load(unsupported));

        Path corruptGz = tempDir.resolve("broken.arff.gz");
        Files.write(corruptGz, new byte[] { 1, 2, 3, 4 });
        assertThrows(IOException.class, () -> DatasetLoader.load(corruptGz));

        Files.delete(corruptGz);
        assertFalse(Files.exists(corruptGz));
        assertTrue(Files.exists(unsupported));
    }

    private static void copyIrisResource(Path target) throws IOException {
        try (InputStream in = DatasetLoaderTest.class.getResourceAsStream("/datasets/iris.arff")) {
            if (in == null) {
                throw new IOException("Missing test resource /datasets/iris.arff");
            }
            Files.copy(in, target);
        }
    }

    private static void writeCsvFromInstances(Instances instances, Path csvFile) throws IOException {
        StringBuilder sb = new StringBuilder(8192);
        for (int c = 0; c < instances.numAttributes(); c++) {
            if (c > 0) {
                sb.append(',');
            }
            sb.append(instances.attribute(c).name());
        }
        sb.append('\n');

        for (int r = 0; r < instances.numInstances(); r++) {
            Instance inst = instances.instance(r);
            for (int c = 0; c < instances.numAttributes(); c++) {
                if (c > 0) {
                    sb.append(',');
                }
                Attribute attr = instances.attribute(c);
                if (inst.isMissing(c)) {
                    sb.append('?');
                } else if (attr.isNumeric()) {
                    sb.append(inst.value(c));
                } else {
                    sb.append(inst.stringValue(c));
                }
            }
            sb.append('\n');
        }
        Files.writeString(csvFile, sb.toString(), StandardCharsets.UTF_8);
    }
}
