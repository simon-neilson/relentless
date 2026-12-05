package app.relentless.auth;

import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Creates and redeems invite codes. Registration is invite-only (FR-ACC-01, R1). */
@Service
public class InviteService {

    private final InviteRepository invites;
    private final AuditService audit;
    private final Clock clock;
    private final ObjectProvider<SignupCodes> signupCodes;
    private final EntityManager entityManager;

    InviteService(
            InviteRepository invites,
            AuditService audit,
            Clock clock,
            ObjectProvider<SignupCodes> signupCodes,
            EntityManager entityManager) {
        this.invites = invites;
        this.audit = audit;
        this.clock = clock;
        this.signupCodes = signupCodes;
        this.entityManager = entityManager;
    }

    /** Creates an invite. The returned code is shown once; only its hash is stored. */
    @Transactional
    public MintedInvite mint(Duration validFor) {
        return mint(validFor, false);
    }

    /**
     * Creates an invite; a manager invite also makes the account that uses it a manager (SPEC
     * FR-SHR-01). The returned code is shown once; only its hash is stored.
     */
    @Transactional
    public MintedInvite mint(Duration validFor, boolean manager) {
        String code = OpaqueTokens.newInviteCode();
        Instant expiresAt = clock.instant().plus(validFor);
        Invite invite = invites.save(new Invite(
                UUID.randomUUID(),
                OpaqueTokens.sha256(OpaqueTokens.normalizeInviteCode(code)),
                null,
                expiresAt,
                manager));
        audit.record(null, AuditActor.ADMIN, AuditAction.INVITE_CREATED, "invite", invite.getId());
        return new MintedInvite(code, expiresAt);
    }

    /** Finds an unused, unexpired invite and locks it for the rest of the transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    Optional<Invite> findRedeemable(String code) {
        Instant now = clock.instant();
        return invites.findByCodeHash(OpaqueTokens.sha256(OpaqueTokens.normalizeInviteCode(code)))
                .filter(invite -> invite.isRedeemable(now));
    }

    /**
     * What lets a new account in: an invite, or a manager's code (FR-SHR-02). Found and locked
     * before the account exists; completed once it's saved.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    Optional<Admission> admission(String code) {
        Optional<Invite> invite = findRedeemable(code);
        if (invite.isPresent()) {
            return Optional.of(new Admission(invite.get(), null));
        }
        SignupCodes codes = signupCodes.getIfAvailable();
        if (codes != null && code != null && codes.canAdmit(code)) {
            return Optional.of(new Admission(null, code));
        }
        return Optional.empty();
    }

    /** One way in, completed once the new account is saved. */
    final class Admission {

        private final Invite invite;
        private final String signupCode;

        private Admission(Invite invite, String signupCode) {
            this.invite = invite;
            this.signupCode = signupCode;
        }

        /** Redeems it for the new account, bound to it; the account must be saved already. */
        void complete(UUID userId, String preferredName) {
            entityManager.flush();
            SignupCodes codes = signupCodes.getIfAvailable();
            if (invite != null) {
                invite.redeem(userId, clock.instant());
                entityManager.flush();
                if (codes != null) {
                    codes.afterInvite(userId, preferredName);
                }
                return;
            }
            if (codes == null || !codes.admit(signupCode, userId)) {
                throw new InvalidInviteException();
            }
        }
    }

    public record MintedInvite(String code, Instant expiresAt) {

        @Override
        public String toString() {
            return "MintedInvite[code=***, expiresAt=" + expiresAt + "]";
        }
    }
}
