package app.relentless.auth;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import app.relentless.user.Emails;
import app.relentless.user.ProfileDefaults;
import app.relentless.user.UserNotFoundException;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Sign in with Google, the only way to sign in (FR-ACC-01, SPEC §9.3).
 *
 * <p>A Google account is matched to a Relentless account by its stable subject id. An account made
 * before Google sign-in is linked once: while signed in ({@link #link}), or at its first Google
 * sign-in when Google has verified that the user owns the account's email. Linking clears the
 * account's password. A Google account with no Relentless account needs an invite to make one.
 */
@Service
public class GoogleSignInService {

    private static final Logger log = LoggerFactory.getLogger(GoogleSignInService.class);

    private final GoogleIdTokenVerifier verifier;
    private final AppUserRepository users;
    private final InviteService invites;
    private final SessionService sessions;
    private final AuthLookup lookup;
    private final FailedAttemptLimiter limiter;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final ProfileDefaults profileDefaults;
    private final Clock clock;

    GoogleSignInService(
            GoogleIdTokenVerifier verifier,
            AppUserRepository users,
            InviteService invites,
            SessionService sessions,
            AuthLookup lookup,
            FailedAttemptLimiter limiter,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            ProfileDefaults profileDefaults,
            Clock clock) {
        this.verifier = verifier;
        this.users = users;
        this.invites = invites;
        this.sessions = sessions;
        this.lookup = lookup;
        this.limiter = limiter;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.profileDefaults = profileDefaults;
        this.clock = clock;
    }

    /**
     * Signs in, linking or creating the account as needed. Bad tokens and invites count towards the
     * per-address limit, so the transaction mustn't roll that back.
     */
    @Transactional(noRollbackFor = {InvalidGoogleTokenException.class, InvalidInviteException.class})
    public TokenResponse signIn(AuthRequests.GoogleSignInRequest request, String clientAddress) {
        return signIn(request, clientAddress, SessionKind.APP, null);
    }

    /**
     * Signs in to the web client (FR-WEB-02). Only an existing account can: with no invite, a Google
     * account with no Relentless account gets 403, and the web tells the person to start in the app.
     */
    @Transactional(noRollbackFor = {InvalidGoogleTokenException.class, InvalidInviteException.class})
    public TokenResponse signInToWeb(
            String idToken, String timezone, boolean sharedComputer, String clientAddress, String device) {
        return signIn(
                new AuthRequests.GoogleSignInRequest(idToken, null, timezone, null),
                clientAddress,
                SessionKind.web(sharedComputer),
                device);
    }

    private TokenResponse signIn(
            AuthRequests.GoogleSignInRequest request, String clientAddress, SessionKind kind, String device) {
        limiter.checkAllowed(null, clientAddress);
        GoogleIdentity google = verified(request.idToken(), clientAddress);

        Optional<UUID> linked = lookup.userIdByGoogleSubject(google.subject());
        if (linked.isPresent()) {
            return signInExisting(linked.get(), kind, device);
        }

        String email = google.email() == null ? null : Emails.normalize(google.email());
        Optional<UUID> byEmail =
                google.emailVerified() && email != null ? lookup.userIdByEmail(email) : Optional.empty();
        if (byEmail.isPresent()) {
            AppUser user = boundUser(byEmail.get());
            if (user.getGoogleSubject() != null) {
                throw new GoogleAccountConflictException(GoogleAccountConflictException.ACCOUNT_LINKED_ELSEWHERE);
            }
            linkAndAudit(user, google);
            return signInExisting(user.getId(), kind, device);
        }

        if (!StringUtils.hasText(request.inviteCode())) {
            throw new InviteRequiredException();
        }
        if (!google.emailVerified() || email == null) {
            // Every account has an email, and only one Google has checked is trusted.
            throw new InvalidGoogleTokenException();
        }
        return register(request, google, email, clientAddress);
    }

    /** Links the signed-in user's account to a Google account (the one-time step, FR-ACC-01). */
    @Transactional(noRollbackFor = InvalidGoogleTokenException.class)
    public void link(UUID userId, String idToken, String clientAddress) {
        limiter.checkAllowed(null, clientAddress);
        GoogleIdentity google = verified(idToken, clientAddress);
        AppUser user = boundUser(userId);

        Optional<UUID> owner = lookup.userIdByGoogleSubject(google.subject());
        if (owner.isPresent() && !owner.get().equals(userId)) {
            throw new GoogleAccountConflictException(GoogleAccountConflictException.GOOGLE_ACCOUNT_TAKEN);
        }
        if (google.subject().equals(user.getGoogleSubject())) {
            return;
        }
        if (user.getGoogleSubject() != null) {
            throw new GoogleAccountConflictException(GoogleAccountConflictException.ACCOUNT_LINKED_ELSEWHERE);
        }
        linkAndAudit(user, google);
    }

    @Transactional(readOnly = true)
    public boolean isLinked(UUID userId) {
        return boundUser(userId).getGoogleSubject() != null;
    }

    /**
     * Whether a fresh Google ID token is for the user's own linked Google account, to confirm
     * something drastic such as deleting the account (FR-DATA-03).
     */
    public boolean confirms(AppUser user, String idToken) {
        if (user.getGoogleSubject() == null) {
            return false;
        }
        try {
            return user.getGoogleSubject().equals(verifier.verify(idToken).subject());
        } catch (InvalidGoogleTokenException e) {
            return false;
        }
    }

    private GoogleIdentity verified(String idToken, String clientAddress) {
        try {
            return verifier.verify(idToken);
        } catch (InvalidGoogleTokenException e) {
            limiter.recordFailure(null, clientAddress);
            audit.record(null, AuditActor.USER, AuditAction.AUTH_LOGIN_FAILED, "app_user", null);
            throw e;
        }
    }

    private TokenResponse signInExisting(UUID userId, SessionKind kind, String device) {
        AppUser user = boundUser(userId);
        if (!user.isActive()) {
            throw new InvalidGoogleTokenException();
        }
        audit.record(userId, AuditActor.USER, AuditAction.AUTH_LOGGED_IN, "app_user", userId);
        return sessions.start(userId, kind, device);
    }

    private TokenResponse register(
            AuthRequests.GoogleSignInRequest request, GoogleIdentity google, String email, String clientAddress) {
        InviteService.Admission invite = invites.admission(request.inviteCode()).orElseThrow(() -> {
            limiter.recordFailure(null, clientAddress);
            return new InvalidInviteException();
        });
        UUID userId = UUID.randomUUID();
        rowLevelSecurity.bindUser(userId);
        AppUser user = new AppUser(
                userId,
                email,
                google.subject(),
                request.timezone(),
                profileDefaults.units(),
                profileDefaults.weekStart());
        if (StringUtils.hasText(request.preferredName())) {
            user.setPreferredName(request.preferredName().strip());
        }
        users.save(user);
        invite.complete(userId, user.getPreferredName());
        audit.record(userId, AuditActor.USER, AuditAction.AUTH_REGISTERED, "app_user", userId);
        log.info("Registered user {} with Google", userId);
        return sessions.start(userId);
    }

    private void linkAndAudit(AppUser user, GoogleIdentity google) {
        user.linkGoogle(google.subject());
        users.flush();
        audit.record(user.getId(), AuditActor.USER, AuditAction.AUTH_GOOGLE_LINKED, "app_user", user.getId());
        log.info("Linked user {} to a Google account", user.getId());
    }

    private AppUser boundUser(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return users.findById(userId).orElseThrow(UserNotFoundException::new);
    }
}
