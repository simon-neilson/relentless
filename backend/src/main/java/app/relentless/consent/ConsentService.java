package app.relentless.consent;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Consent records (FR-ACC-03, FR-DATA-04, SPEC §9.4). Every change is a timestamped, versioned row
 * plus an audit event.
 */
@Service
public class ConsentService {

    private final ConsentRepository consents;
    private final ConsentProperties properties;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final Clock clock;

    ConsentService(
            ConsentRepository consents,
            ConsentProperties properties,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            Clock clock) {
        this.consents = consents;
        this.properties = properties;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ConsentApi.ConsentsResponse get(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return response(userId);
    }

    @Transactional
    public ConsentApi.ConsentsResponse record(UUID userId, List<ConsentApi.ConsentDecision> decisions) {
        rowLevelSecurity.bindUser(userId);
        Instant now = clock.instant();
        for (ConsentApi.ConsentDecision decision : decisions) {
            switch (decision.action()) {
                case GRANT -> grant(userId, decision, now);
                case WITHDRAW -> withdraw(userId, decision.kind(), now);
            }
        }
        consents.flush();
        return response(userId);
    }

    /**
     * Whether the user currently holds this consent. For features that must check consent before
     * storing health data or calling Claude; the caller's transaction is already bound to the user.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public boolean isCurrent(UUID userId, ConsentKind kind) {
        return status(userId, kind).current();
    }

    private void grant(UUID userId, ConsentApi.ConsentDecision decision, Instant now) {
        int currentVersion = properties.currentVersion(decision.kind());
        if (decision.version() == null || decision.version() != currentVersion) {
            throw new ConsentVersionException(decision.kind(), currentVersion);
        }
        if (isCurrent(userId, decision.kind())) {
            return;
        }
        Consent consent = consents.save(new Consent(UUID.randomUUID(), userId, decision.kind(), currentVersion, now));
        audit.record(userId, AuditActor.USER, AuditAction.CONSENT_GRANTED, "consent", consent.getId());
    }

    private void withdraw(UUID userId, ConsentKind kind, Instant now) {
        if (!kind.isWithdrawable()) {
            throw new ErrorResponseException(
                    HttpStatus.BAD_REQUEST,
                    ProblemDetail.forStatusAndDetail(
                            HttpStatus.BAD_REQUEST, kind + " can't be withdrawn; delete the account instead."),
                    null);
        }
        Optional<Consent> latest = consents.findFirstByUserIdAndKindOrderByGrantedAtDesc(userId, kind);
        if (latest.isPresent() && latest.get().isActive()) {
            latest.get().withdraw(now);
            audit.record(
                    userId,
                    AuditActor.USER,
                    AuditAction.CONSENT_WITHDRAWN,
                    "consent",
                    latest.get().getId());
        }
    }

    private ConsentApi.ConsentsResponse response(UUID userId) {
        List<ConsentApi.ConsentStatus> statuses = Arrays.stream(ConsentKind.values())
                .map(kind -> status(userId, kind))
                .toList();
        return new ConsentApi.ConsentsResponse(statuses.stream().allMatch(ConsentApi.ConsentStatus::current), statuses);
    }

    private ConsentApi.ConsentStatus status(UUID userId, ConsentKind kind) {
        int currentVersion = properties.currentVersion(kind);
        return consents.findFirstByUserIdAndKindOrderByGrantedAtDesc(userId, kind)
                .map(c -> new ConsentApi.ConsentStatus(
                        kind,
                        currentVersion,
                        c.getVersion(),
                        c.getGrantedAt(),
                        c.getWithdrawnAt(),
                        c.isActive() && c.getVersion() == currentVersion))
                .orElseGet(() -> new ConsentApi.ConsentStatus(kind, currentVersion, null, null, null, false));
    }

    static class ConsentVersionException extends ErrorResponseException {
        ConsentVersionException(ConsentKind kind, int currentVersion) {
            super(
                    HttpStatus.CONFLICT,
                    ProblemDetail.forStatusAndDetail(
                            HttpStatus.CONFLICT,
                            "The current version of " + kind + " is " + currentVersion + "; show it and ask again."),
                    null);
            getBody().setProperty("currentVersion", currentVersion);
        }
    }
}
