package app.relentless.common.crypto;

import java.io.ByteArrayOutputStream;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Shrinks a large value before it's encrypted (D68). Encrypted bytes look random, so Postgres can't
 * compress them once they're stored: transcripts, chat messages and revisions stayed full size.
 * Compressing first keeps them about a third of that.
 *
 * <p>Only values of {@link #FROM} bytes or more are tried, and only kept when they shrink by a tenth,
 * so short values and pictures are stored as before. Raw deflate, no header: the format byte or prefix
 * of the stored value says it is compressed.
 */
final class Compression {

    /** Below this, compressing costs more than it saves. */
    static final int FROM = 512;

    /** An inflated value is never larger than this. Values are ours and authenticated, so it's a backstop. */
    private static final int MAX_INFLATED = 64 * 1024 * 1024;

    private Compression() {}

    /** The compressed bytes, or null when the value is too short or doesn't shrink enough. */
    static byte[] shrink(byte[] raw) {
        if (raw.length < FROM) {
            return null;
        }
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        try {
            deflater.setInput(raw);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length / 3 + 64);
            byte[] buffer = new byte[8192];
            while (!deflater.finished()) {
                out.write(buffer, 0, deflater.deflate(buffer));
                if (out.size() > raw.length * 9 / 10) {
                    return null;
                }
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    static byte[] expand(byte[] packed) {
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(packed);
            ByteArrayOutputStream out = new ByteArrayOutputStream(packed.length * 3 + 64);
            byte[] buffer = new byte[8192];
            while (!inflater.finished()) {
                int n = inflater.inflate(buffer);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    throw new IllegalStateException("A compressed value is cut short");
                }
                out.write(buffer, 0, n);
                if (out.size() > MAX_INFLATED) {
                    throw new IllegalStateException("A compressed value is too large");
                }
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            throw new IllegalStateException("A compressed value is damaged", e);
        } finally {
            inflater.end();
        }
    }
}
