package app.relentless.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The copies of an account's data key, and its custody (SPEC §4.23, FR-KEY-02, FR-KEY-03). Every
 * method runs in the caller's transaction, already bound to the user for row-level security.
 * Auditing and the rules about when each change is allowed belong to the caller.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class UserKeys {

    /** 160 random bits, written as 32 letters and digits in 8 groups of 4. */
    private static final int RECOVERY_BYTES = 20;

    private static final char[] BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();

    private final DataKeyCopyRepository copies;
    private final DataKeys dataKeys;
    private final SealedValues values;
    private final SealingBackfill sealing;
    private final KeyInbox inbox;
    private final SecureRandom random = new SecureRandom();

    UserKeys(
            DataKeyCopyRepository copies,
            DataKeys dataKeys,
            SealedValues values,
            SealingBackfill sealing,
            KeyInbox inbox) {
        this.copies = copies;
        this.dataKeys = dataKeys;
        this.values = values;
        this.sealing = sealing;
        this.inbox = inbox;
    }

    /** One copy, as Settings lists it. */
    public record CopyView(
            UUID id, KeyCopyKind kind, String label, String credentialId, Instant createdAt, Instant lastUsedAt) {}

    /** Standard while the account has a KMS copy (or no key yet); Private otherwise. */
    public enum Custody {
        STANDARD,
        PRIVATE
    }

    public Custody custody(UUID userId) {
        return custodyOf(copies, userId);
    }

    static Custody custodyOf(DataKeyCopyRepository copies, UUID userId) {
        if (copies.findByUserIdAndKind(userId, KeyCopyKind.KMS).isPresent() || !copies.existsByUserId(userId)) {
            return Custody.STANDARD;
        }
        return Custody.PRIVATE;
    }

    public List<CopyView> copies(UUID userId) {
        return copies.findByUserIdOrderByCreatedAt(userId).stream()
                .map(c -> new CopyView(
                        c.getId(), c.getKind(), c.getLabel(), c.getCredentialId(), c.getCreatedAt(), c.getLastUsedAt()))
                .toList();
    }

    /**
     * Adds a device's or a passkey's copy. A device's copy opens only for {@code sessionId}, and
     * replaces any copy that session already had.
     *
     * @throws KeyLockedException when the key can't be unlocked for this request
     */
    public CopyView addCopy(
            UUID userId, KeyCopyKind kind, String label, byte[] secret, String credentialId, UUID sessionId) {
        if (kind != KeyCopyKind.DEVICE && kind != KeyCopyKind.PASSKEY) {
            throw new IllegalArgumentException("Only a device's or a passkey's copy can be added this way");
        }
        CopySecrets.checkSecret(secret);
        SecretKey key = dataKeys.forUser(userId);
        if (kind == KeyCopyKind.DEVICE) {
            copies.deleteAll(copies.findByUserIdAndSessionId(userId, sessionId));
        }
        UUID id = UUID.randomUUID();
        DataKeyCopy copy = copies.save(new DataKeyCopy(
                id,
                userId,
                kind,
                label,
                CopySecrets.wrap(key.getEncoded(), secret, userId, id),
                CopySecrets.SCHEME,
                kind == KeyCopyKind.PASSKEY ? credentialId : null,
                kind == KeyCopyKind.DEVICE ? sessionId : null));
        copies.flush();
        return new CopyView(copy.getId(), kind, label, copy.getCredentialId(), copy.getCreatedAt(), null);
    }

    /**
     * A new device's own copy, made for it by an unlocked device (FR-KEY-05): a random secret, tied
     * to the new device's session. Returns what its {@code X-Relentless-Key} header carries, {@code
     * <copy id>.<secret>}, for sealing to the new device only.
     *
     * @throws KeyLockedException when the approving request can't unlock the key
     */
    public String approvedDeviceCopy(UUID userId, String label, UUID sessionId) {
        byte[] secret = new byte[32];
        random.nextBytes(secret);
        CopyView copy = addCopy(userId, KeyCopyKind.DEVICE, label, secret, null, sessionId);
        String header = copy.id() + "."
                + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        java.util.Arrays.fill(secret, (byte) 0);
        return header;
    }

    /**
     * A new recovery code, replacing the old one, which stops working. Shown once: only its copy of
     * the key is kept.
     */
    public String newRecoveryCode(UUID userId) {
        SecretKey key = dataKeys.forUser(userId);
        byte[] bits = new byte[RECOVERY_BYTES];
        random.nextBytes(bits);
        String code = base32(bits);
        copies.findByUserIdAndKind(userId, KeyCopyKind.RECOVERY).ifPresent(copies::delete);
        copies.flush();
        UUID id = UUID.randomUUID();
        copies.save(new DataKeyCopy(
                id,
                userId,
                KeyCopyKind.RECOVERY,
                null,
                CopySecrets.wrap(key.getEncoded(), recoverySecret(code), userId, id),
                CopySecrets.SCHEME,
                null,
                null));
        copies.flush();
        return group(code);
    }

    /**
     * The secret a recovery code stands for: its 32 letters and digits, upper case, without the
     * dashes or spaces it's written with. The app and the web send this as the copy's secret.
     */
    public static byte[] recoverySecret(String code) {
        return code.replaceAll("[^A-Za-z0-9]", "")
                .toUpperCase(java.util.Locale.ROOT)
                .getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * Removes a device's, passkey's or the recovery copy. False when there's no such copy.
     *
     * @throws IllegalStateException for the KMS copy (going Private removes it), or when it's the
     *     last copy a Private account has
     */
    public boolean removeCopy(UUID userId, UUID copyId) {
        DataKeyCopy copy = copies.findByIdAndUserId(copyId, userId).orElse(null);
        if (copy == null) {
            return false;
        }
        if (copy.getKind() == KeyCopyKind.KMS) {
            throw new IllegalStateException("The KMS copy goes only when the account goes Private");
        }
        if (custody(userId) == Custody.PRIVATE
                && copies.findByUserIdOrderByCreatedAt(userId).size() <= 1) {
            throw new IllegalStateException("A Private account must keep at least one copy of its key");
        }
        copies.delete(copy);
        copies.flush();
        return true;
    }

    /**
     * Private custody: erases the KMS copy. The account must have a recovery copy and at least one
     * device or passkey copy first, and a key the request can unlock.
     */
    public void goPrivate(UUID userId) {
        List<DataKeyCopy> all = copies.findByUserIdOrderByCreatedAt(userId);
        boolean recovery = all.stream().anyMatch(c -> c.getKind() == KeyCopyKind.RECOVERY);
        boolean held =
                all.stream().anyMatch(c -> c.getKind() == KeyCopyKind.DEVICE || c.getKind() == KeyCopyKind.PASSKEY);
        if (!recovery || !held) {
            throw new IllegalStateException("Add a recovery code and a device or passkey before going Private");
        }
        if (!values.sealing()) {
            // Private means nothing is readable without the person's key, so every value must be encrypted.
            throw new IllegalStateException("Private needs every value encrypted, and that is switched off");
        }
        // Encrypted while the KMS copy can still open the key, then the copy goes (FR-KEY-02).
        sealing.sealAll(userId);
        // So what arrives while no one's there can wait, sealed, for the next unlock (FR-KEY-07).
        inbox.ensureKeyPair(userId);
        all.stream().filter(c -> c.getKind() == KeyCopyKind.KMS).forEach(copies::delete);
        copies.flush();
        dataKeys.forget(userId);
    }

    /** Standard custody: adds a KMS copy of the key the request has unlocked. */
    public void goStandard(UUID userId) {
        if (custody(userId) == Custody.STANDARD) {
            return;
        }
        SecretKey key = dataKeys.forUser(userId);
        copies.save(dataKeys.kmsCopy(userId, UUID.randomUUID(), key));
        copies.flush();
        // A Standard account's records never wait.
        inbox.foldWaiting(userId);
    }

    /** Removes the device copies tied to a session that has ended (FR-KEY-03). */
    public void sessionEnded(UUID userId, UUID sessionId) {
        copies.deleteAll(copies.findByUserIdAndSessionId(userId, sessionId));
    }

    /** Erases every copy of the account's key, first of all when the account is deleted (FR-KEY-08). */
    public void eraseAll(UUID userId) {
        copies.deleteAllOfUser(userId);
        dataKeys.forget(userId);
    }

    private static String base32(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (byte b : bytes) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                out.append(BASE32[(buffer >> (bits - 5)) & 31]);
                bits -= 5;
            }
        }
        if (bits > 0) {
            out.append(BASE32[(buffer << (5 - bits)) & 31]);
        }
        return out.toString();
    }

    private static String group(String code) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < code.length(); i += 4) {
            if (i > 0) {
                out.append('-');
            }
            out.append(code, i, Math.min(i + 4, code.length()));
        }
        return out.toString();
    }
}
