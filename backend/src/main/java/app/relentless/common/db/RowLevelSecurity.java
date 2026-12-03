package app.relentless.common.db;

import jakarta.persistence.EntityManager;
import java.util.UUID;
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

    public void bindUser(UUID userId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Row-level security can only be bound inside a transaction");
        }
        entityManager.setProperty(BOUND_USER, userId);
        entityManager
                .createNativeQuery("select set_config('app.user_id', :userId, true)")
                .setParameter("userId", userId.toString())
                .getSingleResult();
    }
}
