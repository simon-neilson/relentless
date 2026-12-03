package app.relentless.auth;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import app.relentless.user.UserNotFoundException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** How an account signs in (D59), so the app asks for the right one and never nags to link Google. */
@Service
class SignInMethodsLookup {

    /**
     * @param google whether the account signs in with Google
     * @param apple whether it signs in with Apple
     * @param microsoft whether it signs in with Microsoft
     * @param password whether it still has a password: an account made before Google sign-in
     */
    record SignInMethods(boolean google, boolean apple, boolean microsoft, boolean password) {}

    private final AppUserRepository users;
    private final RowLevelSecurity rowLevelSecurity;

    SignInMethodsLookup(AppUserRepository users, RowLevelSecurity rowLevelSecurity) {
        this.users = users;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    @Transactional(readOnly = true)
    public SignInMethods of(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        AppUser account = users.findById(userId).orElseThrow(UserNotFoundException::new);
        return new SignInMethods(
                account.getGoogleSubject() != null,
                account.getAppleSubject() != null,
                account.getMicrosoftSubject() != null,
                account.getPasswordHash() != null);
    }
}
