package app.relentless.common.crypto;

import app.relentless.common.demo.DemoUsers;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Field-level encryption for the sensitive health class (SPEC §9.2): Health & medical context,
 * medications, conditions, blood pressure.
 *
 * <p>Envelope encryption. A value is encrypted with the user's own data key (AES-256-GCM), and
 * that key is stored only in a form wrapped by Cloud KMS ({@link DataKeys}, {@link KeyWrapper}).
 * So the database, or a backup of it, can't read these fields by itself.
 *
 * <p>Each value is bound to its user and to a field name. Moved to another user's row, or to
 * another column, it no longer decrypts. Demo accounts are the exception: they share one key, and
 * their values are bound to "demo" rather than the account, so a demo account can be copied
 * ({@link DemoKeyring}).
 *
 * <p>Call both methods inside a transaction already bound to the user (see {@link
 * app.relentless.common.db.RowLevelSecurity}).
 */
@Service
public class FieldCipher {

    /** Marks the format, so it can change later without guessing what an old value is. */
    private static final String VERSION = "v1.";

    /** The same, with the text compressed before it was encrypted ({@link Compression}, D68). */
    private static final String VERSION_COMPRESSED = "v2.";

    /** The same, for binary values. */
    private static final byte BINARY_VERSION = 1;

    /** A binary value whose plaintext was compressed before it was encrypted. */
    private static final byte BINARY_COMPRESSED = 2;

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final DataKeys dataKeys;
    private final DemoKeyring demoKeyring;
    private final DemoUsers demoUsers;
    private final ObjectProvider<ColdReader> cold;
    private final SecureRandom random = new SecureRandom();

    FieldCipher(DataKeys dataKeys, DemoKeyring demoKeyring, DemoUsers demoUsers, ObjectProvider<ColdReader> cold) {
        this.dataKeys = dataKeys;
        this.demoKeyring = demoKeyring;
        this.demoUsers = demoUsers;
        this.cold = cold;
    }

    /**
     * @param field where the value is stored, for example {@code context_section.body_md}
     * @return text to store in place of the plaintext: {@code v1.} then Base64 of the nonce and
     *     the ciphertext; {@code v2.} when a long plaintext was compressed first
     */
    public String encrypt(UUID userId, String field, String plaintext) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        byte[] raw = plaintext.getBytes(StandardCharsets.UTF_8);
        byte[] packed = Compression.shrink(raw);
        try {
            Cipher cipher = cipher(Cipher.ENCRYPT_MODE, keyFor(userId), nonce, owner(userId), field);
            byte[] ciphertext = cipher.doFinal(packed == null ? raw : packed);
            ByteBuffer stored = ByteBuffer.allocate(nonce.length + ciphertext.length)
                    .put(nonce)
                    .put(ciphertext);
            return (packed == null ? VERSION : VERSION_COMPRESSED)
                    + Base64.getEncoder().encodeToString(stored.array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Can't encrypt " + field, e);
        }
    }

    /**
     * @param field the same name the value was encrypted under
     * @throws FieldDecryptionException if the value isn't one this user encrypted for this field
     */
    public String decrypt(UUID userId, String field, String stored) {
        boolean compressed = stored.startsWith(VERSION_COMPRESSED);
        if (!compressed && !stored.startsWith(VERSION)) {
            throw new FieldDecryptionException("The stored " + field + " isn't in a known encrypted format", null);
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(stored.substring(VERSION.length()));
            byte[] nonce = new byte[NONCE_BYTES];
            ByteBuffer buffer = ByteBuffer.wrap(bytes).get(nonce);
            byte[] ciphertext = new byte[buffer.remaining()];
            buffer.get(ciphertext);

            Cipher cipher = cipher(Cipher.DECRYPT_MODE, keyFor(userId), nonce, owner(userId), field);
            byte[] plain = cipher.doFinal(ciphertext);
            return new String(compressed ? Compression.expand(plain) : plain, StandardCharsets.UTF_8);
        } catch (KeyLockedException e) {
            // Not a bad value: the account is Private and this request didn't unlock it (FR-KEY-04).
            throw e;
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new FieldDecryptionException("The stored " + field + " can't be decrypted for this user", e);
        }
    }

    /**
     * Binary values, such as a processed body photo (SPEC §4.17), under the same key and binding.
     *
     * @return a format byte, the nonce, then the ciphertext
     */
    public byte[] encryptBytes(UUID userId, String field, byte[] plaintext) {
        return encryptBinary(userId, field, plaintext, BINARY_VERSION);
    }

    /**
     * Text as a binary value, compressed first when it's long ({@link Compression}, D68): what
     * sealed columns and coach outputs store. {@link #decryptBytes} opens both forms.
     *
     * @return format byte 1, or 2 when compressed, then the nonce and the ciphertext
     */
    public byte[] encryptText(UUID userId, String field, String plaintext) {
        byte[] raw = plaintext.getBytes(StandardCharsets.UTF_8);
        byte[] packed = Compression.shrink(raw);
        return packed == null
                ? encryptBinary(userId, field, raw, BINARY_VERSION)
                : encryptBinary(userId, field, packed, BINARY_COMPRESSED);
    }

    /** The text {@link #encryptText} stored. */
    public String decryptText(UUID userId, String field, byte[] stored) {
        return new String(decryptBytes(userId, field, stored), StandardCharsets.UTF_8);
    }

    private byte[] encryptBinary(UUID userId, String field, byte[] plaintext, byte format) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            Cipher cipher = cipher(Cipher.ENCRYPT_MODE, keyFor(userId), nonce, owner(userId), field);
            byte[] ciphertext = cipher.doFinal(plaintext);
            if (ciphertext.length > Integer.MAX_VALUE - 1 - NONCE_BYTES) {
                throw new IllegalArgumentException("Too large to encrypt: " + field);
            }
            return ByteBuffer.allocate(1 + NONCE_BYTES + ciphertext.length)
                    .put(format)
                    .put(nonce)
                    .put(ciphertext)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Can't encrypt " + field, e);
        }
    }

    /**
     * @param field the same name the value was encrypted under
     * @throws FieldDecryptionException if the value isn't one this user encrypted for this field
     */
    public byte[] decryptBytes(UUID userId, String field, byte[] stored) {
        if (ColdReader.isPointer(stored)) {
            // Moved, still sealed, to cold storage (D68).
            stored = cold.getObject().fetch(userId, stored);
        }
        if (stored.length < 1 + NONCE_BYTES || (stored[0] != BINARY_VERSION && stored[0] != BINARY_COMPRESSED)) {
            throw new FieldDecryptionException("The stored " + field + " isn't in a known encrypted format", null);
        }
        try {
            ByteBuffer buffer = ByteBuffer.wrap(stored, 1, stored.length - 1);
            byte[] nonce = new byte[NONCE_BYTES];
            buffer.get(nonce);
            byte[] ciphertext = new byte[buffer.remaining()];
            buffer.get(ciphertext);
            Cipher cipher = cipher(Cipher.DECRYPT_MODE, keyFor(userId), nonce, owner(userId), field);
            byte[] plain = cipher.doFinal(ciphertext);
            return stored[0] == BINARY_COMPRESSED ? Compression.expand(plain) : plain;
        } catch (KeyLockedException e) {
            // Not a bad value: the account is Private and this request didn't unlock it (FR-KEY-04).
            throw e;
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new FieldDecryptionException("The stored " + field + " can't be decrypted for this user", e);
        }
    }

    private SecretKey keyFor(UUID userId) {
        return demoUsers.isDemo(userId) ? demoKeyring.key() : dataKeys.forUser(userId);
    }

    private String owner(UUID userId) {
        return demoUsers.isDemo(userId) ? DemoKeyring.OWNER : userId.toString();
    }

    private static Cipher cipher(int mode, SecretKey key, byte[] nonce, String owner, String field)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        // Checked on decryption but not stored: ties the value to its user and field.
        cipher.updateAAD((owner + "|" + field).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
