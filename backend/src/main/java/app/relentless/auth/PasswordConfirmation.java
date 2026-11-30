package app.relentless.auth;

import app.relentless.user.AppUser;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Checks the password a signed-in user types again to confirm something drastic, such as deleting
 * their account (FR-DATA-03).
 *
 * <p>Failures count towards the same limits as failed sign-ins (SPEC §9.3), so a stolen access
 * token can't be used to guess the password without limit.
 */
@Service
public class PasswordConfirmation {

    private final FailedAttemptLimiter limiter;
    private final PasswordEncoder passwordEncoder;

    PasswordConfirmation(FailedAttemptLimiter limiter, PasswordEncoder passwordEncoder) {
        this.limiter = limiter;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * @return whether the password is the user's
     * @throws TooManyAttemptsException if the account or the address has too many recent failures,
     *     without checking the password
     */
    public boolean matches(AppUser user, String password, String clientAddress) {
        limiter.checkAllowed(user.getEmail(), clientAddress);
        if (passwordEncoder.matches(password, user.getPasswordHash())) {
            limiter.recordSuccess(user.getEmail());
            return true;
        }
        limiter.recordFailure(user.getEmail(), clientAddress);
        return false;
    }
}
