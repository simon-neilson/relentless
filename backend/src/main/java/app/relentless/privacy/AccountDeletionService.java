package app.relentless.privacy;

import app.relentless.auth.GoogleSignInService;
import app.relentless.auth.PasswordConfirmation;
import app.relentless.common.crypto.UserKeys;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import app.relentless.user.UserNotFoundException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.ErrorResponseException;

/**
 * Deletes an account and all its personal data from the live database (FR-DATA-03).
 *
 * <p>Every copy of the account's data key is erased first (FR-KEY-08). Then deleting the {@code
 * app_user} row cascades to every user-owned table. Audit events are kept but unlinked ({@code
 * user_id} set to null), so the record of the deletion survives. Backups age out within their
 * 30-day retention (§9.5). Stored files (exports, photos) are added here when those features
 * arrive.
 */
@Service
public class AccountDeletionService {

    private final AppUserRepository users;
    private final PasswordConfirmation passwordConfirmation;
    private final GoogleSignInService google;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final UserKeys keys;

    public AccountDeletionService(
            AppUserRepository users,
            PasswordConfirmation passwordConfirmation,
            GoogleSignInService google,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            UserKeys keys) {
        this.users = users;
        this.passwordConfirmation = passwordConfirmation;
        this.google = google;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.keys = keys;
    }

    /**
     * The user confirms who they are again: with a fresh Google sign-in for a linked account, or
     * otherwise with the password. Wrong passwords count towards the sign-in limits, so this can't
     * be used to guess the password.
     */
    @Transactional
    public void delete(UUID userId, String googleIdToken, String password, String clientAddress) {
        rowLevelSecurity.bindUser(userId);
        AppUser user = users.findById(userId).orElseThrow(UserNotFoundException::new);
        if (user.getGoogleSubject() != null) {
            if (!StringUtils.hasText(googleIdToken) || !google.confirms(user, googleIdToken)) {
                throw new ConfirmationFailedException("Sign in with the Google account linked to this account.");
            }
        } else if (!StringUtils.hasText(password) || !passwordConfirmation.matches(user, password, clientAddress)) {
            throw new ConfirmationFailedException("The password is incorrect.");
        }
        keys.eraseAll(userId);
        users.delete(user);
        users.flush();
        audit.record(null, AuditActor.USER, AuditAction.ACCOUNT_DELETED, "app_user", userId);
    }

    static class ConfirmationFailedException extends ErrorResponseException {
        ConfirmationFailedException(String detail) {
            super(HttpStatus.FORBIDDEN, ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, detail), null);
        }
    }
}
