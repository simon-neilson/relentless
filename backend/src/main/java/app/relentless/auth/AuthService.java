package app.relentless.auth;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import app.relentless.user.Emails;
import app.relentless.user.ProfileDefaults;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Invite-only registration and email/password sign-in (FR-ACC-01, SPEC §9.3). */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final AppUserRepository users;
    private final InviteService invites;
    private final SessionService sessions;
    private final AuthLookup lookup;
    private final FailedAttemptLimiter limiter;
    private final PasswordEncoder passwordEncoder;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final ProfileDefaults profileDefaults;
    private final Clock clock;
    /** Checked against for unknown emails, so a missing account takes as long as a wrong password. */
    private final String unknownUserHash;

    AuthService(
            AppUserRepository users,
            InviteService invites,
            SessionService sessions,
            AuthLookup lookup,
            FailedAttemptLimiter limiter,
            PasswordEncoder passwordEncoder,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            ProfileDefaults profileDefaults,
            Clock clock) {
        this.users = users;
        this.invites = invites;
        this.sessions = sessions;
        this.lookup = lookup;
        this.limiter = limiter;
        this.passwordEncoder = passwordEncoder;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.profileDefaults = profileDefaults;
        this.clock = clock;
        this.unknownUserHash = passwordEncoder.encode(OpaqueTokens.newRefreshToken());
    }

    @Transactional
    public TokenResponse register(AuthRequests.RegisterRequest request, String clientAddress) {
        limiter.checkAllowed(null, clientAddress);
        Invite invite = invites.findRedeemable(request.inviteCode()).orElseThrow(() -> {
            limiter.recordFailure(null, clientAddress);
            return new InvalidInviteException();
        });
        String email = Emails.normalize(request.email());
        if (lookup.userIdByEmail(email).isPresent()) {
            throw new EmailAlreadyRegisteredException();
        }

        UUID userId = UUID.randomUUID();
        rowLevelSecurity.bindUser(userId);
        AppUser user = new AppUser(
                userId,
                email,
                passwordEncoder.encode(request.password()),
                request.timezone(),
                profileDefaults.units(),
                profileDefaults.weekStart());
        if (request.preferredName() != null) {
            user.setPreferredName(request.preferredName().strip());
        }
        users.save(user);
        invite.redeem(userId, clock.instant());
        audit.record(userId, AuditActor.USER, AuditAction.AUTH_REGISTERED, "app_user", userId);
        log.info("Registered user {}", userId);
        return sessions.start(userId);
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
