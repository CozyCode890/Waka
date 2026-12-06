package waka.core.data;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

import weka.core.Attribute;
import weka.core.Instance;
import weka.core.Instances;

/**
 * Computes deterministic SHA-256 content fingerprints for Weka {@link Instances}.
 *
 * <p>Hashing the parsed schema and instance values (rather than raw file bytes) guarantees that
 * identical datasets loaded from {@code .arff}, {@code .arff.gz}, and {@code .arff.bz2} share the
 * same fingerprint, while any structural or data mutation changes it.
 */
public final class DatasetFingerprint {

    private DatasetFingerprint() {
    }

    /**
     * Returns the lowercase 64-character SHA-256 hex digest of {@code instances}.
     *
     * @throws NullPointerException if {@code instances} is null
     */
    public static String sha256(Instances instances) {
        Objects.requireNonNull(instances, "instances");
        MessageDigest digest = newSha256Digest();
        ByteBuffer scratch = ByteBuffer.allocate(8);

        updateString(digest, scratch, instances.relationName());
        updateInt(digest, scratch, instances.classIndex());
        int numAttributes = instances.numAttributes();
        updateInt(digest, scratch, numAttributes);

        for (int a = 0; a < numAttributes; a++) {
            Attribute attr = instances.attribute(a);
            updateString(digest, scratch, attr.name());
            updateInt(digest, scratch, attr.type());
            if (attr.isNominal()) {
                int numValues = attr.numValues();
                updateInt(digest, scratch, numValues);
                for (int v = 0; v < numValues; v++) {
                    updateString(digest, scratch, attr.value(v));
                }
            } else if (attr.isDate()) {
                updateString(digest, scratch, attr.getDateFormat());
            }
        }

        int numInstances = instances.numInstances();
        updateInt(digest, scratch, numInstances);

        for (int r = 0; r < numInstances; r++) {
            Instance inst = instances.instance(r);
            updateDouble(digest, scratch, inst.weight());
            for (int a = 0; a < numAttributes; a++) {
                if (inst.isMissing(a)) {
                    digest.update((byte) 0);
                    continue;
                }
                digest.update((byte) 1);
                Attribute attr = instances.attribute(a);
                if (attr.isNominal() || attr.isString() || attr.isRelationValued()) {
                    updateString(digest, scratch, inst.stringValue(a));
                } else {
                    updateDouble(digest, scratch, inst.value(a));
                }
            }
        }

        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest newSha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable in this JVM", ex);
        }
    }

    private static void updateInt(MessageDigest digest, ByteBuffer scratch, int value) {
        scratch.clear();
        scratch.putInt(value);
        digest.update(scratch.array(), 0, Integer.BYTES);
    }

    private static void updateDouble(MessageDigest digest, ByteBuffer scratch, double value) {
        double normalized = value == 0.0 ? 0.0 : value;
        scratch.clear();
        scratch.putLong(Double.doubleToLongBits(normalized));
        digest.update(scratch.array(), 0, Long.BYTES);
    }

    private static void updateString(MessageDigest digest, ByteBuffer scratch, String text) {
        if (text == null) {
            updateInt(digest, scratch, -1);
            return;
        }
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        updateInt(digest, scratch, utf8.length);
        digest.update(utf8);
    }
}
