package app.relentless.common.crypto;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.interfaces.XECPrivateKey;
import java.security.interfaces.XECPublicKey;
import java.security.spec.NamedParameterSpec;
import java.security.spec.XECPrivateKeySpec;
import java.security.spec.XECPublicKeySpec;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Seals a few bytes to a device's X25519 public key, so only that device can open them (ADR 0011,
 * decision 5): an ephemeral X25519 key agreement, HKDF-SHA256 over the shared secret, salted with
 * both public keys, and AES-256-GCM. The result is the ephemeral public key (32 bytes), the nonce
 * (12) and the ciphertext with its tag. The app opens it the same way.
 */
public final class ApprovalSeal {

    public static final int KEY_BYTES = 32;

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final byte[] INFO = "relentless device approval v1".getBytes(StandardCharsets.UTF_8);

    /** What a key derived for the account's inbox is for (FR-KEY-07), kept apart from approvals. */
    static final byte[] INBOX = "relentless key inbox v1".getBytes(StandardCharsets.UTF_8);

    /** A raw X25519 key pair: the private scalar and the public u-coordinate, 32 bytes each. */
    public record RawKeyPair(byte[] privateKey, byte[] publicKey) {}

    private static final SecureRandom RANDOM = new SecureRandom();

    private ApprovalSeal() {}

    /** Seals {@code plaintext} to the raw 32-byte X25519 public key {@code recipient}. */
    public static byte[] seal(byte[] recipient, byte[] plaintext) {
        return seal(recipient, plaintext, INFO);
    }

    /** As {@link #seal(byte[], byte[])}, with the key derived for {@code info}. */
    public static byte[] seal(byte[] recipient, byte[] plaintext, byte[] info) {
        if (recipient.length != KEY_BYTES) {
            throw new IllegalArgumentException("An X25519 public key is 32 bytes");
        }
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("X25519");
            KeyPair ephemeral = generator.generateKeyPair();
            byte[] ephemeralPublic = raw((XECPublicKey) ephemeral.getPublic());
            KeyAgreement agreement = KeyAgreement.getInstance("X25519");
            agreement.init(ephemeral.getPrivate());
            agreement.doPhase(publicKey(recipient), true);
            byte[] key = key(agreement.generateSecret(), ephemeralPublic, recipient, info);
            byte[] nonce = new byte[NONCE_BYTES];
            RANDOM.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
            byte[] sealed = cipher.doFinal(plaintext);
            Arrays.fill(key, (byte) 0);
            return ByteBuffer.allocate(KEY_BYTES + NONCE_BYTES + sealed.length)
                    .put(ephemeralPublic)
                    .put(nonce)
                    .put(sealed)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Can't seal to that public key", e);
        }
    }

    /** Opens what {@link #seal} made, with the raw 32-byte X25519 private key: as the app does. */
    public static byte[] open(byte[] recipientPrivate, byte[] recipientPublic, byte[] sealed)
            throws GeneralSecurityException {
        return open(recipientPrivate, recipientPublic, sealed, INFO);
    }

    /** As {@link #open(byte[], byte[], byte[])}, with the key derived for {@code info}. */
    public static byte[] open(byte[] recipientPrivate, byte[] recipientPublic, byte[] sealed, byte[] info)
            throws GeneralSecurityException {
        byte[] ephemeralPublic = Arrays.copyOfRange(sealed, 0, KEY_BYTES);
        KeyAgreement agreement = KeyAgreement.getInstance("X25519");
        agreement.init(KeyFactory.getInstance("X25519")
                .generatePrivate(new XECPrivateKeySpec(NamedParameterSpec.X25519, recipientPrivate)));
        agreement.doPhase(publicKey(ephemeralPublic), true);
        byte[] key = key(agreement.generateSecret(), ephemeralPublic, recipientPublic, info);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                Cipher.DECRYPT_MODE,
                new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(TAG_BITS, sealed, KEY_BYTES, NONCE_BYTES));
        return cipher.doFinal(sealed, KEY_BYTES + NONCE_BYTES, sealed.length - KEY_BYTES - NONCE_BYTES);
    }

    /** HKDF-SHA256 (RFC 5869), one block: salted with both public keys. */
    private static byte[] key(byte[] shared, byte[] ephemeralPublic, byte[] recipientPublic, byte[] info)
            throws GeneralSecurityException {
        Mac extract = Mac.getInstance("HmacSHA256");
        byte[] salt = ByteBuffer.allocate(2 * KEY_BYTES)
                .put(ephemeralPublic)
                .put(recipientPublic)
                .array();
        extract.init(new SecretKeySpec(salt, "HmacSHA256"));
        byte[] prk = extract.doFinal(shared);
        Arrays.fill(shared, (byte) 0);
        Mac expand = Mac.getInstance("HmacSHA256");
        expand.init(new SecretKeySpec(prk, "HmacSHA256"));
        expand.update(info);
        expand.update((byte) 1);
        byte[] okm = expand.doFinal();
        Arrays.fill(prk, (byte) 0);
        return okm;
    }

    /** A new X25519 key pair, raw. */
    public static RawKeyPair newKeyPair() {
        try {
            KeyPair pair = KeyPairGenerator.getInstance("X25519").generateKeyPair();
            byte[] scalar = ((XECPrivateKey) pair.getPrivate())
                    .getScalar()
                    .orElseThrow(() -> new IllegalStateException("This Java runtime hides X25519 private keys"));
            return new RawKeyPair(scalar, raw((XECPublicKey) pair.getPublic()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("X25519 is missing from this Java runtime", e);
        }
    }

    /** A raw X25519 public key (the u-coordinate, little-endian) as Java's key. */
    static PublicKey publicKey(byte[] raw) throws GeneralSecurityException {
        byte[] bigEndian = new byte[KEY_BYTES];
        for (int i = 0; i < KEY_BYTES; i++) {
            bigEndian[i] = raw[KEY_BYTES - 1 - i];
        }
        // RFC 7748: the top bit of the last byte is ignored.
        bigEndian[0] &= 0x7f;
        return KeyFactory.getInstance("X25519")
                .generatePublic(new XECPublicKeySpec(NamedParameterSpec.X25519, new BigInteger(1, bigEndian)));
    }

    /** Java's X25519 public key as its raw 32 bytes. */
    public static byte[] raw(XECPublicKey key) {
        byte[] bigEndian = key.getU().toByteArray();
        byte[] raw = new byte[KEY_BYTES];
        for (int i = 0; i < KEY_BYTES && i < bigEndian.length; i++) {
            raw[i] = bigEndian[bigEndian.length - 1 - i];
        }
        return raw;
    }
}
