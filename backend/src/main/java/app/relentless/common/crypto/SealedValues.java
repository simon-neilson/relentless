package app.relentless.common.crypto;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Seals and opens health values stored in {@code bytea} columns (SPEC FR-KEY-01).
 *
 * <p>A stored value starts with a format byte. {@code 1} is a value encrypted with the person's
 * data key ({@link FieldCipher#encryptText}), and {@code 2} the same with a long value compressed
 * before it was encrypted (D68). {@code 0} is the same text not yet encrypted: what a
 * column holds after it moved to {@code bytea} and before the sealing backfill reached it, and what
 * is written while the operator's switch {@code relentless.privacy.user-keys.seal-values} is off
 * (FR-KEY-14). Both are read, so the switch can be turned on, and off again, at any time.
 */
@Component
public class SealedValues {

    static final byte PLAIN = 0;
    static final byte SEALED = 1;

    private final FieldCipher cipher;
    private final boolean sealing;

    SealedValues(FieldCipher cipher, @Value("${relentless.privacy.user-keys.seal-values:false}") boolean sealing) {
        this.cipher = cipher;
        this.sealing = sealing;
    }

    /** Whether new values are encrypted, rather than stored marked as not yet encrypted. */
    public boolean sealing() {
        return sealing;
    }

    /** The bytes to store for a value, encrypted when sealing is on. */
    public byte[] seal(UUID userId, String field, String plaintext) {
        return sealing
                ? cipher.encryptText(userId, field, plaintext)
                : plain(plaintext.getBytes(StandardCharsets.UTF_8));
    }

    /** Encrypts a value whatever the switch says: the backfill, and going Private. */
    byte[] sealNow(UUID userId, String field, String plaintext) {
        return cipher.encryptText(userId, field, plaintext);
    }

    /** The text a stored value holds. */
    public String open(UUID userId, String field, byte[] stored) {
        if (stored.length > 0 && stored[0] == PLAIN) {
            return new String(stored, 1, stored.length - 1, StandardCharsets.UTF_8);
        }
        return new String(cipher.decryptBytes(userId, field, stored), StandardCharsets.UTF_8);
    }

    /** Whether a stored value is still waiting to be encrypted. */
    static boolean isPlain(byte[] stored) {
        return stored.length > 0 && stored[0] == PLAIN;
    }

    // Reading columns that a native query returned. Null stays null.

    public String text(UUID userId, String field, Object stored) {
        return stored == null ? null : open(userId, field, (byte[]) stored);
    }

    public BigDecimal decimal(UUID userId, String field, Object stored) {
        return stored == null ? null : new BigDecimal(open(userId, field, (byte[]) stored));
    }

    public Integer integer(UUID userId, String field, Object stored) {
        return stored == null ? null : Integer.valueOf(open(userId, field, (byte[]) stored));
    }

    public LocalDate date(UUID userId, String field, Object stored) {
        return stored == null ? null : LocalDate.parse(open(userId, field, (byte[]) stored));
    }

    public List<String> strings(UUID userId, String field, Object stored) {
        return stored == null ? null : StringLists.strings(open(userId, field, (byte[]) stored));
    }

    private static byte[] plain(byte[] bytes) {
        byte[] stored = new byte[bytes.length + 1];
        stored[0] = PLAIN;
        System.arraycopy(bytes, 0, stored, 1, bytes.length);
        return stored;
    }
}
