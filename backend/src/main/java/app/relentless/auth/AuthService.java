package app.relentless.auth;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import app.relentless.user.Emails;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Email and password sign-in, kept only for accounts made before Google sign-in until they're
 * linked (FR-ACC-01, SPEC §9.3). Linking clears the password, so a linked account can't sign in this
 * way. New accounts are made with Google ({@link GoogleSignInService}).
 */
@Service
public class AuthService {

    private final AppUserRepository users;
    private final SessionService sessions;
    private final AuthLookup lookup;
    private final FailedAttemptLimiter limiter;
    private final PasswordEncoder passwordEncoder;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    /** Checked against for unknown emails, so a missing account takes as long as a wrong password. */
    private final String unknownUserHash;

    AuthService(
            AppUserRepository users,
            SessionService sessions,
            AuthLookup lookup,
            FailedAttemptLimiter limiter,
            PasswordEncoder passwordEncoder,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit) {
        this.users = users;
        this.sessions = sessions;
        this.lookup = lookup;
        this.limiter = limiter;
        this.passwordEncoder = passwordEncoder;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.unknownUserHash = passwordEncoder.encode(OpaqueTokens.newRefreshToken());
    }

    /** Failed attempts are audited and counted, so bad credentials don't roll the transaction back. */
    @Transactional(noRollbackFor = InvalidCredentialsException.class)
    public TokenResponse login(AuthRequests.LoginRequest request, String clientAddress) {
        String email = Emails.normalize(request.email());
        limiter.checkAllowed(email, clientAddress);

        Optional<UUID> userId = lookup.userIdByEmail(email);
        Optional<AppUser> user = userId.flatMap(id -> {
            rowLevelSecurity.bindUser(id);
            return users.findById(id);
        });
        boolean passwordMatches = passwordEncoder.matches(
                request.password(), user.map(AppUser::getPasswordHash).orElse(unknownUserHash));
        if (user.isEmpty() || !passwordMatches || !user.get().isActive()) {
            limiter.recordFailure(email, clientAddress);
            UUID knownUserId = user.isPresent() ? userId.get() : null;
            audit.record(knownUserId, AuditActor.USER, AuditAction.AUTH_LOGIN_FAILED, "app_user", knownUserId);
            throw new InvalidCredentialsException();
        }

        limiter.recordSuccess(email);
        AppUser signedIn = user.get();
        if (passwordEncoder.upgradeEncoding(signedIn.getPasswordHash())) {
            signedIn.changePasswordHash(passwordEncoder.encode(request.password()));
        }
        audit.record(userId.get(), AuditActor.USER, AuditAction.AUTH_LOGGED_IN, "app_user", userId.get());
        return sessions.start(userId.get());
    }
}
