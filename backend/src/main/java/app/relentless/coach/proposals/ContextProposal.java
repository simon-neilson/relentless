package app.relentless.coach.proposals;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A change the coach proposed to a context section (FR-CTX-08). Text and reason are encrypted. */
@Entity
@Table(name = "context_proposal")
class ContextProposal extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID sectionId;

    private int baseVersion;

    @Sealed("context_proposal.body_md")
    private String bodyMd;

    @Sealed("context_proposal.reason")
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProposalsApi.ContextEditStatus status;

    private UUID sourceOutputId;

    private Instant decidedAt;

    protected ContextProposal() {}

    ContextProposal(
            UUID userId, UUID sectionId, int baseVersion, String storedBody, String storedReason, UUID sourceOutputId) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.sectionId = sectionId;
        this.baseVersion = baseVersion;
        this.bodyMd = storedBody;
        this.reason = storedReason;
        this.status = ProposalsApi.ContextEditStatus.PENDING;
        this.sourceOutputId = sourceOutputId;
    }

    void decide(ProposalsApi.ContextEditStatus status, Instant at) {
        this.status = status;
        this.decidedAt = at;
    }

    UUID getUserId() {
        return userId;
    }

    UUID getSectionId() {
        return sectionId;
    }

    int getBaseVersion() {
        return baseVersion;
    }

    String getBodyMd() {
        return bodyMd;
    }

    String getReason() {
        return reason;
    }

    ProposalsApi.ContextEditStatus getStatus() {
        return status;
    }

    UUID getSourceOutputId() {
        return sourceOutputId;
    }

    Instant getDecidedAt() {
        return decidedAt;
    }
}
