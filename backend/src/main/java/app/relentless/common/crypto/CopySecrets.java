package app.relentless.common.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Wraps and unwraps a data key with the secret a person holds for one copy (ADR 0011, decision
 * 3): a device's random secret, a passkey's PRF output or the recovery code.
 *
 * <p>The secret is stretched with HKDF-SHA256 into an AES-256 key, salted with the copy's id, and
 * the data key is wrapped with AES-256-GCM, bound to the account and the copy. Every secret has at
 * least 128 random bits, so a slow hash would add nothing.
 */
final class CopySecrets {

    /** Stored in {@code wrapped_by}, so the scheme can change without guessing what an old copy is. */
    static final String SCHEME = "hkdf-sha256+aes-256-gcm/v1";

    static final int MIN_SECRET_BYTES = 16;
    static final int MAX_SECRET_BYTES = 128;

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final byte[] INFO = "relentless data key copy v1".getBytes(StandardCharsets.UTF_8);
    private static final SecureRandom RANDOM = new SecureRandom();

    private CopySecrets() {}

    static byte[] wrap(byte[] dataKey, byte[] secret, UUID userId, UUID copyId) {
        checkSecret(secret);
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        byte[] kek = kek(secret, copyId);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(kek, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(context(userId, copyId));
            byte[] wrapped = cipher.doFinal(dataKey);
            return ByteBuffer.allocate(NONCE_BYTES + wrapped.length)
                    .put(nonce)
                    .put(wrapped)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Can't wrap a data key copy", e);
        } finally {
            Arrays.fill(kek, (byte) 0);
        }
    }

    /** @throws KeyLockedException when the secret doesn't open this copy */
    static byte[] unwrap(byte[] wrappedKey, byte[] secret, UUID userId, UUID copyId) {
        if (secret.length < MIN_SECRET_BYTES || secret.length > MAX_SECRET_BYTES || wrappedKey.length <= NONCE_BYTES) {
            throw new KeyLockedException();
        }
        byte[] kek = kek(secret, copyId);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(
                    Cipher.DECRYPT_MODE,
                    new SecretKeySpec(kek, "AES"),
                    new GCMParameterSpec(TAG_BITS, wrappedKey, 0, NONCE_BYTES));
            cipher.updateAAD(context(userId, copyId));
            return cipher.doFinal(wrappedKey, NONCE_BYTES, wrappedKey.length - NONCE_BYTES);
        } catch (GeneralSecurityException e) {
            throw new KeyLockedException();
        } finally {
            Arrays.fill(kek, (byte) 0);
        }
    }

    static void checkSecret(byte[] secret) {
        if (secret == null || secret.length < MIN_SECRET_BYTES || secret.length > MAX_SECRET_BYTES) {
            throw new IllegalArgumentException(
                    "A key copy's secret must be " + MIN_SECRET_BYTES + " to " + MAX_SECRET_BYTES + " bytes");
        }
    }

    /** HKDF-SHA256 (RFC 5869) with one block of output: the 32-byte key-encryption key. */
    static byte[] kek(byte[] secret, UUID copyId) {
        try {
            Mac extract = Mac.getInstance("HmacSHA256");
            extract.init(new SecretKeySpec(copyId.toString().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] prk = extract.doFinal(secret);
            Mac expand = Mac.getInstance("HmacSHA256");
            expand.init(new SecretKeySpec(prk, "HmacSHA256"));
            expand.update(INFO);
            expand.update((byte) 1);
            byte[] okm = expand.doFinal();
            Arrays.fill(prk, (byte) 0);
            return okm;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is missing from this Java runtime", e);
        }
    }

    private static byte[] context(UUID userId, UUID copyId) {
        return (userId + "|" + copyId).getBytes(StandardCharsets.UTF_8);
    }
}
