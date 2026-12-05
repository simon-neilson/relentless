package app.relentless.common.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Seals a credential the server keeps for an account but isn't health data, such as Apple's refresh
 * token (FR-IOS-02), with the server's own key: Cloud KMS in production ({@link KeyWrapper}).
 *
 * <p>Unlike {@link FieldCipher}, it doesn't use the person's data key, so it works whether or not
 * their key is unlocked (FR-KEY-01): deleting an account must be able to revoke the credential.
 * Each value is bound to its account and its purpose, so moved to another row or column it no
 * longer opens.
 */
@Service
public class ServerSealer {

    /** Marks {@link #sealBytes}'s format: this byte, the wrapped key's length, the key, the nonce, the text. */
    private static final byte BYTES_VERSION = 1;

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    /** Far more than any wrapped key: a KMS one is a few hundred bytes. */
    private static final int MAX_WRAPPED_KEY = 4096;

    private final ObjectProvider<KeyWrapper> wrapper;
    private final SecureRandom random = new SecureRandom();

    ServerSealer(ObjectProvider<KeyWrapper> wrapper) {
        this.wrapper = wrapper;
    }

    /** @param purpose where the value is kept, for example {@code app_user.apple_refresh_token} */
    public byte[] seal(UUID userId, String purpose, String plaintext) {
        return wrapper.getObject().wrap(plaintext.getBytes(StandardCharsets.UTF_8), context(userId, purpose));
    }

    /** @throws RuntimeException if the value was changed, or belongs to another account or purpose */
    public String open(UUID userId, String purpose, byte[] sealed) {
        return new String(wrapper.getObject().unwrap(sealed, context(userId, purpose)), StandardCharsets.UTF_8);
    }

    /**
     * Seals something too big to wrap directly, such as a screenshot (FR-ADM-16): a new AES-256-GCM
     * key for each value encrypts it, and the server's key wraps that key. Bound to the account and
     * purpose like {@link #seal}.
     */
    public byte[] sealBytes(UUID userId, String purpose, byte[] plaintext) {
        byte[] context = context(userId, purpose);
        try {
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256, random);
            SecretKey key = generator.generateKey();
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(context);
            byte[] ciphertext = cipher.doFinal(plaintext);
            byte[] wrapped = wrapper.getObject().wrap(key.getEncoded(), context);
            if (wrapped.length > MAX_WRAPPED_KEY
                    || ciphertext.length > Integer.MAX_VALUE - 5 - MAX_WRAPPED_KEY - NONCE_BYTES) {
                throw new IllegalArgumentException("Too large to seal: " + purpose);
            }
            return ByteBuffer.allocate(1 + 4 + wrapped.length + NONCE_BYTES + ciphertext.length)
                    .put(BYTES_VERSION)
                    .putInt(wrapped.length)
                    .put(wrapped)
                    .put(nonce)
                    .put(ciphertext)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Can't seal " + purpose, e);
        }
    }

    /** @throws RuntimeException if the value was changed, or belongs to another account or purpose */
    public byte[] openBytes(UUID userId, String purpose, byte[] sealed) {
        ByteBuffer buffer = ByteBuffer.wrap(sealed);
        if (sealed.length < 1 + 4 || buffer.get() != BYTES_VERSION) {
            throw new IllegalArgumentException("Not a sealed value");
        }
        int keyLength = buffer.getInt();
        if (keyLength <= 0 || keyLength > MAX_WRAPPED_KEY || keyLength > buffer.remaining() - NONCE_BYTES) {
            throw new IllegalArgumentException("Not a sealed value");
        }
        byte[] context = context(userId, purpose);
        byte[] wrapped = new byte[keyLength];
        buffer.get(wrapped);
        byte[] nonce = new byte[NONCE_BYTES];
        buffer.get(nonce);
        byte[] ciphertext = new byte[buffer.remaining()];
        buffer.get(ciphertext);
        try {
            SecretKey key = new SecretKeySpec(wrapper.getObject().unwrap(wrapped, context), "AES");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(context);
            return cipher.doFinal(ciphertext);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Can't open " + purpose, e);
        }
    }

    private static byte[] context(UUID userId, String purpose) {
        return ("server-sealed:" + purpose + ":" + userId).getBytes(StandardCharsets.UTF_8);
    }
}
