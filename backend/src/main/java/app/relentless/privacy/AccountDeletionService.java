package app.relentless.privacy;

import app.relentless.auth.PasswordConfirmation;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import app.relentless.user.UserNotFoundException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Deletes an account and all its personal data from the live database (FR-DATA-03).
 *
 * <p>Deleting the {@code app_user} row cascades to every user-owned table. Audit events are kept
 * but unlinked ({@code user_id} set to null), so the record of the deletion survives. Backups age
 * out within their 30-day retention (§9.5). Stored files (exports, photos) are added here when
 * those features arrive.
 */
@Service
public class AccountDeletionService {

    private final AppUserRepository users;
    private final PasswordConfirmation passwordConfirmation;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;

    public AccountDeletionService(
            AppUserRepository users,
            PasswordConfirmation passwordConfirmation,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit) {
        this.users = users;
        this.passwordConfirmation = passwordConfirmation;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
    }

    /**
     * The password is asked for again to confirm the deletion. Wrong passwords count towards the
     * sign-in limits, so this can't be used to guess the password.
     */
    @Transactional
    public void delete(UUID userId, String password, String clientAddress) {
        rowLevelSecurity.bindUser(userId);
        AppUser user = users.findById(userId).orElseThrow(UserNotFoundException::new);
        if (!passwordConfirmation.matches(user, password, clientAddress)) {
            throw new PasswordMismatchException();
        }
        users.delete(user);
        users.flush();
        audit.record(null, AuditActor.USER, AuditAction.ACCOUNT_DELETED, "app_user", userId);
    }

    static class PasswordMismatchException extends ErrorResponseException {
        PasswordMismatchException() {
            super(
                    HttpStatus.FORBIDDEN,
                    ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "The password is incorrect."),
                    null);
        }
    }
}
