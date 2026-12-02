package app.relentless.admin;

import app.relentless.common.db.RowLevelSecurity;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Whether an account holds the admin role (FR-ADM-01). It's read from the database on every call,
 * never from a token, so taking the role away works at once.
 */
@Service
public class AdminAccess {

    private final EntityManager entityManager;
    private final RowLevelSecurity rowLevelSecurity;

    AdminAccess(EntityManager entityManager, RowLevelSecurity rowLevelSecurity) {
        this.entityManager = entityManager;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    @Transactional(readOnly = true)
    public boolean isAdmin(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Object found = entityManager
                .createNativeQuery("select exists (select 1 from admin_grant where user_id = :userId)")
                .setParameter("userId", userId)
                .getSingleResult();
        return Boolean.TRUE.equals(found);
    }
}
