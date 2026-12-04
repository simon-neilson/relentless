package app.relentless.sharing;

import app.relentless.common.db.RowLevelSecurity;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Whether an account holds the manager role (SPEC FR-SHR-01). Read from the database on every
 * call, never from a token, so taking the role away works at once.
 */
@Service
public class ManagerAccess {

    private final SharingStore store;
    private final RowLevelSecurity rowLevelSecurity;

    ManagerAccess(SharingStore store, RowLevelSecurity rowLevelSecurity) {
        this.store = store;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    @Transactional(readOnly = true)
    public boolean isManager(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return store.isManager(userId);
    }
}
