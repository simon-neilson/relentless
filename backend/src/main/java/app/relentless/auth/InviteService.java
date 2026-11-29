package app.relentless.auth;

import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Creates and redeems invite codes. Registration is invite-only (FR-ACC-01, R1). */
@Service
public class InviteService {

    private final InviteRepository invites;
    private final AuditService audit;
    private final Clock clock;

    InviteService(InviteRepository invites, AuditService audit, Clock clock) {
        this.invites = invites;
        this.audit = audit;
        this.clock = clock;
    }

    /** Creates an invite. The returned code is shown once; only its hash is stored. */
    @Transactional
    public MintedInvite mint(Duration validFor) {
        String code = OpaqueTokens.newInviteCode();
        Instant expiresAt = clock.instant().plus(validFor);
        Invite invite = invites.save(new Invite(
                UUID.randomUUID(), OpaqueTokens.sha256(OpaqueTokens.normalizeInviteCode(code)), null, expiresAt));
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

    public record MintedInvite(String code, Instant expiresAt) {

        @Override
        public String toString() {
            return "MintedInvite[code=***, expiresAt=" + expiresAt + "]";
        }
    }
}
