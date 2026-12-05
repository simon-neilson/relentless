package app.relentless.auth;

import app.relentless.common.crypto.ServerSealer;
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
 * Sign in with Apple, beside Google (FR-IOS-02, D33).
 *
 * <p>An Apple account is matched to a Relentless account by its stable subject id, never by email.
 * A first Apple sign-in links to an existing account only when Apple has verified a real email that
 * matches it: Apple's private relay addresses never match, so such an account links from Settings
 * while signed in ({@link #link}). An Apple account with no Relentless account needs an invite.
 *
 * <p>The first time an account gets an Apple sign-in, the authorisation code is swapped for Apple's
 * refresh token, which is kept sealed so deleting the account can revoke it, as Apple requires. If
 * the swap fails, sign-in still works and a later sign-in tries again.
 */
@Service
public class AppleSignInService {

    static final String REFRESH_TOKEN_FIELD = "app_user.apple_refresh_token";

    private static final Logger log = LoggerFactory.getLogger(AppleSignInService.class);

    private final AppleIdTokenVerifier verifier;
    private final AppleTokens appleTokens;
    private final ServerSealer sealer;
    private final AppUserRepository users;
    private final InviteService invites;
    private final SessionService sessions;
    private final AuthLookup lookup;
    private final FailedAttemptLimiter limiter;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final ProfileDefaults profileDefaults;
    private final Clock clock;

    AppleSignInService(
            AppleIdTokenVerifier verifier,
            AppleTokens appleTokens,
            ServerSealer sealer,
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
        this.appleTokens = appleTokens;
        this.sealer = sealer;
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
    @Transactional(noRollbackFor = {InvalidAppleTokenException.class, InvalidInviteException.class})
    public TokenResponse signIn(AuthRequests.AppleSignInRequest request, String clientAddress) {
        checkAvailable();
        limiter.checkAllowed(null, clientAddress);
        AppleIdentity apple = verified(request.identityToken(), request.nonce(), clientAddress);
        return signIn(
                apple,
                new AppleCode(request.authorizationCode(), null),
                new NewAccount(request.inviteCode(), request.timezone(), request.preferredName()),
                clientAddress,
                SessionKind.APP,
                null);
    }

    /**
     * Signs in with an Apple identity that Apple's web sign-in has already verified, for Android and
     * the web (D59). The web passes no invite, so only an existing account can sign in there.
     */
    @Transactional(noRollbackFor = {InvalidAppleTokenException.class, InvalidInviteException.class})
    public TokenResponse signInVerified(
            AppleIdentity apple,
            AppleCode code,
            NewAccount newAccount,
            String clientAddress,
            SessionKind kind,
            String device) {
        if (!appleTokens.available()) {
            throw new AppleSignInUnavailableException();
        }
        return signIn(apple, code, newAccount, clientAddress, kind, device);
    }

    private TokenResponse signIn(
            AppleIdentity apple,
            AppleCode code,
            NewAccount newAccount,
            String clientAddress,
            SessionKind kind,
            String device) {
        Optional<UUID> linked = lookup.userIdByAppleSubject(apple.subject());
        if (linked.isPresent()) {
            AppUser user = boundUser(linked.get());
            keepRefreshToken(user, apple, code);
            return signInExisting(linked.get(), user, kind, device);
        }

        String email = apple.email() == null ? null : Emails.normalize(apple.email());
        Optional<UUID> byEmail = apple.emailVerified() && !apple.privateRelay() && email != null
                ? lookup.userIdByEmail(email)
                : Optional.empty();
        if (byEmail.isPresent()) {
            AppUser user = boundUser(byEmail.get());
            if (user.getAppleSubject() != null) {
                throw new AppleAccountConflictException(AppleAccountConflictException.ACCOUNT_LINKED_ELSEWHERE);
            }
            linkAndAudit(user, apple, code);
            return signInExisting(byEmail.get(), user, kind, device);
        }

        if (!StringUtils.hasText(newAccount.inviteCode())) {
            throw new InviteRequiredException();
        }
        if (!apple.emailVerified() || email == null) {
            // Every account has an email. A relay address is fine: it's the person's own, for us.
            throw new InvalidAppleTokenException();
        }
        return register(newAccount, apple, code, email, clientAddress);
    }

    /**
     * Links the signed-in user's account to an Apple account, from Settings → Sign-in methods. This
     * is how an account whose Apple email is a private relay address joins its Apple account.
     */
    @Transactional(noRollbackFor = InvalidAppleTokenException.class)
    public void link(UUID userId, AuthRequests.AppleLinkRequest request, String clientAddress) {
        checkAvailable();
        limiter.checkAllowed(null, clientAddress);
        AppleIdentity apple = verified(request.identityToken(), request.nonce(), clientAddress);
        link(userId, apple, new AppleCode(request.authorizationCode(), null));
    }

    /** Links to an Apple identity that Apple's web sign-in has already verified (D59). */
    @Transactional
    public void linkVerified(UUID userId, AppleIdentity apple, AppleCode code) {
        checkAvailable();
        link(userId, apple, code);
    }

    private void link(UUID userId, AppleIdentity apple, AppleCode code) {
        AppUser user = boundUser(userId);

        Optional<UUID> owner = lookup.userIdByAppleSubject(apple.subject());
        if (owner.isPresent() && !owner.get().equals(userId)) {
            throw new AppleAccountConflictException(AppleAccountConflictException.APPLE_ACCOUNT_TAKEN);
        }
        if (apple.subject().equals(user.getAppleSubject())) {
            keepRefreshToken(user, apple, code);
            return;
        }
        if (user.getAppleSubject() != null) {
            throw new AppleAccountConflictException(AppleAccountConflictException.ACCOUNT_LINKED_ELSEWHERE);
        }
        linkAndAudit(user, apple, code);
    }

    @Transactional(readOnly = true)
    public boolean isLinked(UUID userId) {
        return boundUser(userId).getAppleSubject() != null;
    }

    /**
     * Whether a fresh Apple ID token is for the user's own linked Apple account, to confirm something
     * drastic such as deleting the account (FR-DATA-03).
     */
    public boolean confirms(AppUser user, String identityToken, String nonce) {
        if (user.getAppleSubject() == null || !StringUtils.hasText(identityToken)) {
            return false;
        }
        try {
            return user.getAppleSubject()
                    .equals(verifier.verify(identityToken, nonce).subject());
        } catch (InvalidAppleTokenException | AppleSignInUnavailableException e) {
            return false;
        }
    }

    /**
     * Revokes the account's Apple tokens with Apple, as Apple requires when an account is deleted.
     * A failure is logged and doesn't stop the deletion: the person's data still goes.
     */
    public void revokeForDeletion(AppUser user) {
        byte[] sealed = user.getAppleRefreshToken();
        if (sealed == null || !appleTokens.available()) {
            return;
        }
        try {
            String refreshToken = sealer.open(user.getId(), REFRESH_TOKEN_FIELD, sealed);
            if (!appleTokens.revoke(refreshToken)) {
                log.warn("Apple didn't revoke the tokens of a deleted account");
            }
        } catch (RuntimeException e) {
            log.warn(
                    "Couldn't revoke the Apple tokens of a deleted account: {}",
                    e.getClass().getSimpleName());
        }
    }

    private void checkAvailable() {
        if (!appleTokens.available()) {
            throw new AppleSignInUnavailableException();
        }
    }

    private AppleIdentity verified(String identityToken, String nonce, String clientAddress) {
        try {
            return verifier.verify(identityToken, nonce);
        } catch (InvalidAppleTokenException e) {
            limiter.recordFailure(null, clientAddress);
            audit.record(null, AuditActor.USER, AuditAction.AUTH_LOGIN_FAILED, "app_user", null);
            throw e;
        }
    }

    private TokenResponse signInExisting(UUID userId, AppUser user, SessionKind kind, String device) {
        if (!user.isActive()) {
            throw new InvalidAppleTokenException();
        }
        audit.record(userId, AuditActor.USER, AuditAction.AUTH_LOGGED_IN, "app_user", userId);
        return sessions.start(userId, kind, device);
    }

    private TokenResponse register(
            NewAccount request, AppleIdentity apple, AppleCode code, String email, String clientAddress) {
        InviteService.Admission invite = invites.admission(request.inviteCode()).orElseThrow(() -> {
            limiter.recordFailure(null, clientAddress);
            return new InvalidInviteException();
        });
        UUID userId = UUID.randomUUID();
        rowLevelSecurity.bindUser(userId);
        AppUser user = AppUser.withApple(
                userId,
                email,
                apple.subject(),
                request.timezone(),
                profileDefaults.units(),
                profileDefaults.weekStart());
        if (StringUtils.hasText(request.preferredName())) {
            user.setPreferredName(request.preferredName().strip());
        }
        users.save(user);
        invite.complete(userId, user.getPreferredName());
        keepRefreshToken(user, apple, code);
        audit.record(userId, AuditActor.USER, AuditAction.AUTH_REGISTERED, "app_user", userId);
        log.info("Registered user {} with Apple", userId);
        return sessions.start(userId);
    }

    private void linkAndAudit(AppUser user, AppleIdentity apple, AppleCode code) {
        user.linkApple(apple.subject());
        keepRefreshToken(user, apple, code);
        users.flush();
        audit.record(user.getId(), AuditActor.USER, AuditAction.AUTH_APPLE_LINKED, "app_user", user.getId());
        log.info("Linked user {} to an Apple account", user.getId());
    }

    /** Swaps the authorisation code for Apple's refresh token, once per account. */
    private void keepRefreshToken(AppUser user, AppleIdentity apple, AppleCode code) {
        if (user.getAppleRefreshToken() != null || !StringUtils.hasText(code.authorizationCode())) {
            return;
        }
        appleTokens
                .refreshToken(apple.audience(), code.authorizationCode(), code.redirectUri())
                .ifPresent(token -> user.setAppleRefreshToken(sealer.seal(user.getId(), REFRESH_TOKEN_FIELD, token)));
    }

    /**
     * Apple's authorisation code, swapped once for the refresh token that's revoked on deletion.
     *
     * @param redirectUri the return URL, for a code from Apple's web sign-in; null otherwise
     */
    public record AppleCode(String authorizationCode, String redirectUri) {

        @Override
        public String toString() {
            return "AppleCode[***]";
        }
    }

    private AppUser boundUser(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return users.findById(userId).orElseThrow(UserNotFoundException::new);
    }
}
