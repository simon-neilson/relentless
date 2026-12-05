package app.relentless.common.crypto;

import app.relentless.common.db.RowLevelSecurity;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Each account's data key: 256 random bits, made on first use and stored only as wrapped copies
 * (SPEC §4.23, ADR 0011).
 *
 * <p>In Standard custody the account has a KMS copy, which the server unwraps itself. Unwrapping
 * means a call to Cloud KMS, so a key unwrapped that way is kept in memory for a few minutes
 * ({@code relentless.encryption.data-key-cache}). The cache saves only that call: every use still
 * reads the wrapped key from the database first, so row-level security decides who gets a key,
 * cached or not.
 *
 * <p>In Private custody there's no KMS copy. The request must bring one of the person's copies and
 * its secret ({@link KeyUnlock}); the key is unwrapped for that request alone and never cached.
 * Without one, {@link KeyLockedException}.
 */
@Component
class DataKeys {

    private static final int KEY_BYTES = 32;
    private static final int MAX_CACHED_KEYS = 1_000;

    private final DataKeyCopyRepository copies;
    private final ObjectProvider<KeyWrapper> wrapper;
    private final Cache<UUID, Unwrapped> unwrapped;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate separately;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    /**
     * Reads and the first insert go through plain JDBC on the transaction's own connection, not
     * JPA: a sealed value asks for its key while Hibernate is flushing (FR-KEY-01), and a JPA query
     * then would start another flush of the same changes.
     */
    private final JdbcTemplate jdbc;

    DataKeys(
            DataKeyCopyRepository copies,
            ObjectProvider<KeyWrapper> wrapper,
            EncryptionProperties properties,
            RowLevelSecurity rowLevelSecurity,
            PlatformTransactionManager transactions,
            Clock clock,
            JdbcTemplate jdbc) {
        this.copies = copies;
        this.jdbc = jdbc;
        this.wrapper = wrapper;
        this.rowLevelSecurity = rowLevelSecurity;
        this.clock = clock;
        this.unwrapped = Caffeine.newBuilder()
                .expireAfterWrite(properties.dataKeyCache())
                .maximumSize(MAX_CACHED_KEYS)
                .build();
        this.separately = new TransactionTemplate(transactions);
        this.separately.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * The account's data key, made now if it has none. The caller's transaction is already bound to
     * the user; otherwise row-level security hides and refuses the rows.
     *
     * @throws KeyLockedException when the account is in Private custody and the request brought no
     *     copy that opens it
     */
    SecretKey forUser(UUID userId) {
        SecretKey already = KeyUnlock.unlocked(userId);
        if (already != null) {
            return already;
        }
        Optional<CopyRow> kms = kmsRow(userId);
        if (kms.isPresent()) {
            return unwrapKms(userId, kms.get().wrappedKey());
        }
        KeyUnlock.Presented presented = KeyUnlock.presented();
        if (presented != null) {
            Optional<CopyRow> copy = first(jdbc.query(
                    "select id, kind, wrapped_key, session_id from app.data_key_copy where id = ? and user_id = ?",
                    DataKeys::copyRow,
                    presented.copyId(),
                    userId));
            if (copy.isPresent()) {
                return unlockWith(userId, copy.get(), presented);
            }
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from app.data_key_copy where user_id = ?)", Boolean.class, userId))) {
            // Another request may have stored the first key, a KMS copy, between the two reads.
            Optional<CopyRow> storedMeanwhile = kmsRow(userId);
            if (storedMeanwhile.isPresent()) {
                return unwrapKms(userId, storedMeanwhile.get().wrappedKey());
            }
            throw new KeyLockedException();
        }
        return makeFirst(userId);
    }

    /** The KMS copy of a key the caller already has unlocked, to store (going back to Standard). */
    DataKeyCopy kmsCopy(UUID userId, UUID copyId, SecretKey key) {
        KeyWrapper keyWrapper = wrapper.getObject();
        return new DataKeyCopy(
                copyId,
                userId,
                KeyCopyKind.KMS,
                null,
                keyWrapper.wrap(key.getEncoded(), context(userId)),
                keyWrapper.id(),
                null,
                null);
    }

    /** Drops any cached key of the account, after its KMS copy was removed. */
    void forget(UUID userId) {
        unwrapped.invalidate(userId);
    }

    private SecretKey unwrapKms(UUID userId, byte[] wrapped) {
        Unwrapped cached = unwrapped.getIfPresent(userId);
        if (cached != null && Arrays.equals(cached.wrappedKey(), wrapped)) {
            return cached.key();
        }
        SecretKey key = new SecretKeySpec(wrapper.getObject().unwrap(wrapped, context(userId)), "AES");
        unwrapped.put(userId, new Unwrapped(wrapped, key));
        return key;
    }

    private SecretKey unlockWith(UUID userId, CopyRow copy, KeyUnlock.Presented presented) {
        if (copy.kind() == KeyCopyKind.KMS
                || (copy.kind() == KeyCopyKind.DEVICE
                        && !java.util.Objects.equals(copy.sessionId(), presented.sessionId()))) {
            throw new KeyLockedException();
        }
        byte[] raw = CopySecrets.unwrap(copy.wrappedKey(), presented.secret(), userId, copy.id());
        SecretKey key = new SecretKeySpec(raw, "AES");
        Arrays.fill(raw, (byte) 0);
        KeyUnlock.remember(userId, key);
        markUsed(userId, copy.id());
        return key;
    }

    /** In its own transaction, since the caller's may be read-only. At most hourly, so it's cheap. */
    private void markUsed(UUID userId, UUID copyId) {
        separately.executeWithoutResult(status -> {
            rowLevelSecurity.bindUser(userId);
            Instant now = clock.instant();
            copies.markUsed(copyId, now, now.minus(Duration.ofHours(1)));
        });
    }

    private SecretKey makeFirst(UUID userId) {
        KeyWrapper keyWrapper = wrapper.getObject();
        byte[] fresh = new byte[KEY_BYTES];
        random.nextBytes(fresh);
        // Run as a query that returns what it stored: making the key on first use is part of reading,
        // not a change the person asked for.
        jdbc.query(
                """
                        insert into app.data_key_copy (id, user_id, kind, wrapped_key, wrapped_by)
                        select ?, ?, 'KMS', ?, ?
                        where not exists (select 1 from app.data_key_copy where user_id = ?)
                        on conflict do nothing
                        returning id
                        """,
                (rs, n) -> rs.getObject(1, UUID.class),
                UUID.randomUUID(),
                userId,
                keyWrapper.wrap(fresh, context(userId)),
                keyWrapper.id(),
                userId);
        Arrays.fill(fresh, (byte) 0);
        // Ours, or the one another request stored a moment earlier.
        CopyRow stored =
                kmsRow(userId).orElseThrow(() -> new IllegalStateException("No data key could be stored for the user"));
        return unwrapKms(userId, stored.wrappedKey());
    }

    private Optional<CopyRow> kmsRow(UUID userId) {
        return first(jdbc.query(
                "select id, kind, wrapped_key, session_id from app.data_key_copy where user_id = ? and kind = 'KMS'",
                DataKeys::copyRow,
                userId));
    }

    private static CopyRow copyRow(ResultSet rs, int row) throws SQLException {
        return new CopyRow(
                rs.getObject(1, UUID.class),
                KeyCopyKind.valueOf(rs.getString(2)),
                rs.getBytes(3),
                rs.getObject(4, UUID.class));
    }

    private static Optional<CopyRow> first(List<CopyRow> rows) {
        return rows.stream().findFirst();
    }

    /** Bound into a KMS copy, so it only unwraps for this user. */
    private static byte[] context(UUID userId) {
        return userId.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** A stored copy, as much of it as unlocking needs. */
    private record CopyRow(UUID id, KeyCopyKind kind, byte[] wrappedKey, UUID sessionId) {}

    /** An unwrapped key, with the wrapped form it came from so a replaced key is never served. */
    private record Unwrapped(byte[] wrappedKey, SecretKey key) {}
}
