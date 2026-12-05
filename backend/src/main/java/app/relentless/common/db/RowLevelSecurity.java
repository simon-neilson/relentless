package app.relentless.common.db;

import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Binds the current transaction to a user for Postgres row-level security (SPEC §9.3).
 *
 * <p>Every service method that touches user-owned tables starts its transaction with {@link
 * #bindUser(UUID)}. The policies in {@code V2__enable_row_level_security.sql} then only expose that
 * user's rows. The setting is transaction-local ({@code set_config(..., true)}), so it is cleared
 * at commit or rollback and never leaks to the next use of a pooled connection.
 *
 * <p>Forgetting to bind fails closed: the app role sees no user-owned rows at all.
 *
 * <p>A share, once bound, holds for the rest of the transaction (FR-SHR-07, D74): {@link
 * #bindUser(UUID)} refuses while one is bound, so nothing a manager's read calls can widen it to the
 * person's whole data, or switch it to anyone else's. Code a manager's read reuses reads through
 * its {@code ...Bound} methods, which take the binding they're given.
 */
@Component
public class RowLevelSecurity {

    private final EntityManager entityManager;

    public RowLevelSecurity(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /**
     * The persistence context property holding the bound user, read by values stored encrypted with
     * the user's key ({@link app.relentless.common.crypto.Sealed}).
     */
    public static final String BOUND_USER = "app.relentless.boundUser";

    private static final String BOUND_TO_SHARE = "app.relentless.boundToShare";

    /**
     * Binds the transaction to the user.
     *
     * @throws IllegalStateException when a share is bound to the transaction: the share holds until
     *     it ends (FR-SHR-07), and only the sharing feature may leave it, with {@link #leaveShare}
     */
    public void bindUser(UUID userId) {
        if (!bind(userId, null, true)) {
            throw new IllegalStateException(
                    "A share is bound to this transaction; read through the ...Bound methods instead of binding");
        }
    }

    /**
     * Binds the transaction to a person for a manager's read of what they share (FR-SHR-07, D74). On
     * top of the person's own policies, each table's {@code share_scope} policy then shows only what
     * the share allows, and nothing can be written but the share's look. Only the sharing feature may
     * call this, which {@code ShareBindingArchitectureTest} checks.
     */
    public void bindShare(UUID personId, UUID shareId) {
        bind(personId, shareId, false);
    }

    /**
     * Ends a share binding and binds the transaction to the user, where the sharing feature reads one
     * person after another for a manager and then returns to the manager's own rows. Only the sharing
     * feature may call this, which {@code ShareBindingArchitectureTest} checks.
     */
    public void leaveShare(UUID userId) {
        bind(userId, null, false);
    }

    /**
     * Whether the transaction is still bound to the person through the share, as the sharing feature
     * checks when a manager's read ends (FR-SHR-07).
     */
    public boolean boundTo(UUID personId, UUID shareId) {
        Object bound = entityManager
                .createNativeQuery("select coalesce(current_setting('app.user_id', true), '') = :personId"
                        + " and coalesce(current_setting('app.share_id', true), '') = :shareId")
                .setParameter("personId", personId.toString())
                .setParameter("shareId", shareId.toString())
                .getSingleResult();
        return Boolean.TRUE.equals(bound);
    }

    /**
     * Whether the transaction is bound to a share ({@link #bindShare}): a manager's read, which sees
     * only what's shared and may write nothing of the person's, not even a cache of what it read.
     */
    public boolean boundToShare() {
        return Boolean.TRUE.equals(entityManager.getProperties().get(BOUND_TO_SHARE));
    }

    /**
     * Whether a share bound with {@link #bindShare} covers sessions with no type, which are of the
     * type sessions start as (FR-TRN-39): the person's catalogue says which that is.
     */
    public void shareCoversUntyped(boolean covered) {
        entityManager
                .createNativeQuery("select set_config('app.share_untyped', :covered, true)")
                .setParameter("covered", Boolean.toString(covered))
                .getSingleResult();
    }

    /**
     * Sets the binding, in one statement. With {@code unlessShared}, it changes nothing when a share
     * is bound: the database says so, in the same statement, so nothing can slip between the check
     * and the change.
     *
     * @return whether it bound
     */
    private boolean bind(UUID userId, @Nullable UUID shareId, boolean unlessShared) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Row-level security can only be bound inside a transaction");
        }
        boolean bound = !entityManager
                .createNativeQuery("select set_config('app.user_id', :userId, true),"
                        + " set_config('app.share_id', :shareId, true),"
                        + " set_config('app.share_untyped', '', true)"
                        + (unlessShared ? " where coalesce(current_setting('app.share_id', true), '') = ''" : ""))
                .setParameter("userId", userId.toString())
                .setParameter("shareId", shareId == null ? "" : shareId.toString())
                .getResultList()
                .isEmpty();
        if (bound) {
            entityManager.setProperty(BOUND_USER, userId);
            entityManager.setProperty(BOUND_TO_SHARE, shareId != null);
        }
        return bound;
    }
}
