package app.relentless.privacy;

import app.relentless.auth.AppleSignInService;
import app.relentless.auth.BrowserSignInService;
import app.relentless.auth.GoogleSignInService;
import app.relentless.auth.PasswordConfirmation;
import app.relentless.common.cold.ColdValues;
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
 * 30-day retention (§9.5). What it had in cold storage (D68) is removed once the deletion is
 * committed.
 */
@Service
public class AccountDeletionService {

    private final AppUserRepository users;
    private final PasswordConfirmation passwordConfirmation;
    private final GoogleSignInService google;
    private final AppleSignInService apple;
    private final BrowserSignInService browser;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final UserKeys keys;
    private final ColdValues cold;

    public AccountDeletionService(
            AppUserRepository users,
            PasswordConfirmation passwordConfirmation,
            GoogleSignInService google,
            AppleSignInService apple,
            BrowserSignInService browser,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            UserKeys keys,
            ColdValues cold) {
        this.users = users;
        this.passwordConfirmation = passwordConfirmation;
        this.google = google;
        this.apple = apple;
        this.browser = browser;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.keys = keys;
        this.cold = cold;
    }

    /**
     * The user confirms who they are again: with a fresh sign-in to the Google or Apple account
     * linked to it, or, for an account with neither, with the password. Wrong passwords count
     * towards the sign-in limits, so this can't be used to guess the password.
     *
     * <p>An account with Apple linked has its Apple tokens revoked first, as Apple requires
     * (FR-IOS-02). A failed revocation doesn't stop the deletion.
     */
    @Transactional
    public void delete(UUID userId, Confirmation confirmation, String clientAddress) {
        rowLevelSecurity.bindUser(userId);
        AppUser user = users.findById(userId).orElseThrow(UserNotFoundException::new);
        boolean hasGoogle = user.getGoogleSubject() != null;
        boolean hasApple = user.getAppleSubject() != null;
        boolean hasMicrosoft = user.getMicrosoftSubject() != null;
        if (hasGoogle || hasApple || hasMicrosoft) {
            boolean confirmed = (hasGoogle
                            && StringUtils.hasText(confirmation.googleIdToken())
                            && google.confirms(user, confirmation.googleIdToken()))
                    || (hasApple && apple.confirms(user, confirmation.appleIdentityToken(), confirmation.appleNonce()))
                    || ((hasApple || hasMicrosoft)
                            && browser.confirms(
                                    user, confirmation.browserTicket(), confirmation.browserVerifier(), clientAddress));
            if (!confirmed) {
                throw new ConfirmationFailedException("Sign in again with "
                        + linkedNames(hasGoogle, hasApple, hasMicrosoft) + " linked to this account.");
            }
        } else if (!StringUtils.hasText(confirmation.password())
                || !passwordConfirmation.matches(user, confirmation.password(), clientAddress)) {
            throw new ConfirmationFailedException("The password is incorrect.");
        }
        if (hasApple) {
            apple.revokeForDeletion(user);
        }
        keys.eraseAll(userId);
        users.delete(user);
        users.flush();
        cold.forgetAfterCommit(userId);
        audit.record(null, AuditActor.USER, AuditAction.ACCOUNT_DELETED, "app_user", userId);
    }

    /** "the Google or Microsoft account", naming only those linked. */
    static String linkedNames(boolean google, boolean apple, boolean microsoft) {
        java.util.List<String> names = new java.util.ArrayList<>();
        if (google) {
            names.add("Google");
        }
        if (apple) {
            names.add("Apple");
        }
        if (microsoft) {
            names.add("Microsoft");
        }
        String joined = names.size() == 1
                ? names.getFirst()
                : String.join(", ", names.subList(0, names.size() - 1)) + " or " + names.getLast();
        return "the " + joined + " account";
    }

    /**
     * How the person confirmed: one of a fresh Google sign-in, a fresh Apple sign-in on the iPhone, a
     * ticket from a fresh Microsoft or Apple sign-in through the browser (D59), or the password.
     */
    public record Confirmation(
            String googleIdToken,
            String appleIdentityToken,
            String appleNonce,
            String browserTicket,
            String browserVerifier,
            String password) {

        @Override
        public String toString() {
            return "Confirmation[***]";
        }
    }

    static class ConfirmationFailedException extends ErrorResponseException {
        ConfirmationFailedException(String detail) {
            super(HttpStatus.FORBIDDEN, ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, detail), null);
        }
    }
}
