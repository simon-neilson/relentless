package app.relentless.common.crypto;

import app.relentless.common.db.RowLevelSecurity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The inbox (SPEC FR-KEY-07): what arrives for an account with no one there to unlock it, such as a
 * connected source synced on the server. A Standard account's record is folded in at once. A
 * Private account's is sealed to the account's public key, which the server can do but can't undo,
 * and is folded in on the next request that brings the key, by the same code and rules as if it had
 * arrived then (FR-SRC-04). Never logs what a record holds.
 */
@Component
public class KeyInbox {

    private static final Logger log = LoggerFactory.getLogger(KeyInbox.class);
    private static final String PRIVATE_KEY = "app_user.private_key";
    private static final int BATCH = 100;

    /** Folds in one kind of record, as if it had just arrived. Runs bound to the account. */
    public interface Handler {

        /** The kind it folds in, such as {@code source.sessions}: lower case, dots and underscores. */
        String kind();

        void fold(UUID userId, String record);
    }

    @PersistenceContext
    private EntityManager entityManager;

    private final DataKeyCopyRepository copies;
    private final FieldCipher cipher;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final Map<String, Handler> handlers;

    KeyInbox(
            DataKeyCopyRepository copies,
            FieldCipher cipher,
            RowLevelSecurity rowLevelSecurity,
            PlatformTransactionManager transactionManager,
            List<Handler> handlers) {
        this.copies = copies;
        this.cipher = cipher;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = new TransactionTemplate(transactionManager);
        this.handlers = handlers.stream().collect(Collectors.toUnmodifiableMap(Handler::kind, Function.identity()));
    }

    /**
     * Takes a record for the account the transaction is bound to: folded in now in Standard, or
     * sealed into the inbox in Private.
     *
     * @throws IllegalArgumentException for a kind nothing folds in
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deliver(UUID userId, String kind, String record) {
        Handler handler = handlers.get(kind);
        if (handler == null) {
            throw new IllegalArgumentException("Nothing folds in records of kind " + kind);
        }
        if (UserKeys.custodyOf(copies, userId) == UserKeys.Custody.STANDARD) {
            handler.fold(userId, record);
            return;
        }
        byte[] publicKey = publicKey(userId);
        if (publicKey == null) {
            throw new IllegalStateException("A Private account has no public key");
        }
        entityManager
                .createNativeQuery("insert into {h-schema}key_inbox (id, user_id, kind, sealed) values (:id, :user,"
                        + " :kind, :sealed)")
                .setParameter("id", UUID.randomUUID())
                .setParameter("user", userId)
                .setParameter("kind", kind)
                .setParameter(
                        "sealed",
                        ApprovalSeal.seal(publicKey, record.getBytes(StandardCharsets.UTF_8), ApprovalSeal.INBOX))
                .executeUpdate();
    }

    /**
     * Makes the account's key pair, if it has none, while the request can unlock its data key: the
     * private key is kept encrypted with it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void ensureKeyPair(UUID userId) {
        if (publicKey(userId) != null) {
            return;
        }
        ApprovalSeal.RawKeyPair pair = ApprovalSeal.newKeyPair();
        try {
            entityManager
                    .createNativeQuery("update {h-schema}app_user set public_key = :public, private_key = :private"
                            + " where id = :user")
                    .setParameter("public", pair.publicKey())
                    .setParameter("private", cipher.encryptBytes(userId, PRIVATE_KEY, pair.privateKey()))
                    .setParameter("user", userId)
                    .executeUpdate();
        } finally {
            Arrays.fill(pair.privateKey(), (byte) 0);
        }
    }

    /**
     * Folds in what waits for the account, oldest first, a batch per transaction, when this request
     * brought the key (FR-KEY-07). A record nothing folds in, or one that fails, stays for next time.
     * Returns how many were folded in.
     */
    public int foldWaiting(UUID userId) {
        int total = 0;
        int done;
        do {
            Integer folded = transactions.execute(tx -> {
                rowLevelSecurity.bindUser(userId);
                return foldBatch(userId);
            });
            done = folded == null ? 0 : folded;
            total += done;
        } while (done == BATCH);
        return total;
    }

    /** Folds in a waiting record only for a request that brought a key. Never fails the request. */
    public void foldIfUnlocking(UUID userId) {
        if (KeyUnlock.presented() == null) {
            return;
        }
        try {
            foldWaiting(userId);
        } catch (KeyLockedException e) {
            // The request's own work answers 423.
        } catch (RuntimeException e) {
            log.warn(
                    "Couldn't fold in the inbox of user {}: {}",
                    userId,
                    e.getClass().getSimpleName());
        }
    }

    private int foldBatch(UUID userId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager
                .createNativeQuery("select id, kind, sealed from {h-schema}key_inbox where user_id = :user"
                        + " order by arrived_at, id limit " + BATCH)
                .setParameter("user", userId)
                .getResultList();
        if (rows.isEmpty()) {
            return 0;
        }
        Object[] keys = (Object[]) entityManager
                .createNativeQuery("select public_key, private_key from {h-schema}app_user where id = :user")
                .setParameter("user", userId)
                .getSingleResult();
        byte[] publicKey = (byte[]) keys[0];
        byte[] privateKey = cipher.decryptBytes(userId, PRIVATE_KEY, (byte[]) keys[1]);
        int folded = 0;
        try {
            for (Object[] row : rows) {
                String kind = (String) row[1];
                Handler handler = handlers.get(kind);
                if (handler == null) {
                    log.warn("Nothing folds in inbox records of kind {}", kind);
                    continue;
                }
                byte[] record = ApprovalSeal.open(privateKey, publicKey, (byte[]) row[2], ApprovalSeal.INBOX);
                handler.fold(userId, new String(record, StandardCharsets.UTF_8));
                Arrays.fill(record, (byte) 0);
                entityManager
                        .createNativeQuery("delete from {h-schema}key_inbox where id = :id")
                        .setParameter("id", row[0])
                        .executeUpdate();
                folded++;
            }
        } catch (GeneralSecurityException e) {
            throw new FieldDecryptionException("key_inbox.sealed can't be opened", e);
        } finally {
            Arrays.fill(privateKey, (byte) 0);
        }
        return folded;
    }

    private byte[] publicKey(UUID userId) {
        List<?> found = entityManager
                .createNativeQuery("select public_key from {h-schema}app_user where id = :user")
                .setParameter("user", userId)
                .getResultList();
        return found.isEmpty() ? null : (byte[]) found.get(0);
    }
}
