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
 * Sign in with Microsoft, beside Google and Apple (D59): personal Microsoft accounts (Outlook,
 * Hotmail, Live) and work or school accounts. The identity comes from {@link BrowserSignInService},
 * which has already checked Microsoft's ID token.
 *
 * <p>A Microsoft account is matched to a Relentless account by its stable id, never by email. A first
 * Microsoft sign-in links to an existing account only when Microsoft vouches for the email (see
 * {@link MicrosoftIdentity#emailVerified()}); otherwise that account links while signed in ({@link
 * #link}). A Microsoft account with no Relentless account needs an invite and a vouched-for email.
 */
@Service
public class MicrosoftSignInService {

    private static final Logger log = LoggerFactory.getLogger(MicrosoftSignInService.class);

    private final AppUserRepository users;
    private final InviteService invites;
    private final SessionService sessions;
    private final AuthLookup lookup;
    private final FailedAttemptLimiter limiter;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final ProfileDefaults profileDefaults;
    private final Clock clock;

    MicrosoftSignInService(
            AppUserRepository users,
            InviteService invites,
            SessionService sessions,
            AuthLookup lookup,
            FailedAttemptLimiter limiter,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            ProfileDefaults profileDefaults,
            Clock clock) {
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
     * Signs in, linking or creating the account as needed. A bad invite counts towards the
     * per-address limit, so the transaction mustn't roll that back.
     */
    @Transactional(noRollbackFor = {InvalidMicrosoftTokenException.class, InvalidInviteException.class})
    public TokenResponse signIn(
            MicrosoftIdentity microsoft, NewAccount newAccount, String clientAddress, SessionKind kind, String device) {
        Optional<UUID> linked = lookup.userIdByMicrosoftSubject(microsoft.subject());
        if (linked.isPresent()) {
            return signInExisting(linked.get(), kind, device);
        }

        String email = microsoft.email() == null ? null : Emails.normalize(microsoft.email());
        Optional<UUID> byEmail =
                microsoft.emailVerified() && email != null ? lookup.userIdByEmail(email) : Optional.empty();
        if (byEmail.isPresent()) {
            AppUser user = boundUser(byEmail.get());
            if (user.getMicrosoftSubject() != null) {
                throw new MicrosoftAccountConflictException(MicrosoftAccountConflictException.ACCOUNT_LINKED_ELSEWHERE);
            }
            linkAndAudit(user, microsoft);
            return signInExisting(user.getId(), kind, device);
        }

        if (!StringUtils.hasText(newAccount.inviteCode())) {
            throw new InviteRequiredException();
        }
        if (!microsoft.emailVerified() || email == null) {
            // Every account has an email, and only one Microsoft vouches for is trusted.
            throw new InvalidMicrosoftTokenException();
        }
        return register(newAccount, microsoft, email, clientAddress);
    }

    /** Links the signed-in user's account to a Microsoft account, whatever its email. */
    @Transactional
    public void link(UUID userId, MicrosoftIdentity microsoft) {
        AppUser user = boundUser(userId);
        Optional<UUID> owner = lookup.userIdByMicrosoftSubject(microsoft.subject());
        if (owner.isPresent() && !owner.get().equals(userId)) {
            throw new MicrosoftAccountConflictException(MicrosoftAccountConflictException.MICROSOFT_ACCOUNT_TAKEN);
        }
        if (microsoft.subject().equals(user.getMicrosoftSubject())) {
            return;
        }
        if (user.getMicrosoftSubject() != null) {
            throw new MicrosoftAccountConflictException(MicrosoftAccountConflictException.ACCOUNT_LINKED_ELSEWHERE);
        }
        linkAndAudit(user, microsoft);
    }

    /** Whether a fresh Microsoft sign-in is the user's own linked account, to confirm a deletion. */
    public boolean confirms(AppUser user, MicrosoftIdentity microsoft) {
        return user.getMicrosoftSubject() != null && user.getMicrosoftSubject().equals(microsoft.subject());
    }

    private TokenResponse signInExisting(UUID userId, SessionKind kind, String device) {
        AppUser user = boundUser(userId);
        if (!user.isActive()) {
            throw new InvalidMicrosoftTokenException();
        }
        audit.record(userId, AuditActor.USER, AuditAction.AUTH_LOGGED_IN, "app_user", userId);
        return sessions.start(userId, kind, device);
    }

    private TokenResponse register(
            NewAccount request, MicrosoftIdentity microsoft, String email, String clientAddress) {
        InviteService.Admission invite = invites.admission(request.inviteCode()).orElseThrow(() -> {
            limiter.recordFailure(null, clientAddress);
            return new InvalidInviteException();
        });
        UUID userId = UUID.randomUUID();
        rowLevelSecurity.bindUser(userId);
        AppUser user = AppUser.withMicrosoft(
                userId,
                email,
                microsoft.subject(),
                request.timezone(),
                profileDefaults.units(),
                profileDefaults.weekStart());
        if (StringUtils.hasText(request.preferredName())) {
            user.setPreferredName(request.preferredName().strip());
        }
        users.save(user);
        invite.complete(userId, user.getPreferredName());
        audit.record(userId, AuditActor.USER, AuditAction.AUTH_REGISTERED, "app_user", userId);
        log.info("Registered user {} with Microsoft", userId);
        return sessions.start(userId);
    }

    private void linkAndAudit(AppUser user, MicrosoftIdentity microsoft) {
        user.linkMicrosoft(microsoft.subject());
        users.flush();
        audit.record(user.getId(), AuditActor.USER, AuditAction.AUTH_MICROSOFT_LINKED, "app_user", user.getId());
        log.info("Linked user {} to a Microsoft account", user.getId());
    }

    private AppUser boundUser(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return users.findById(userId).orElseThrow(UserNotFoundException::new);
    }
}
