package app.relentless.drafts;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.util.UUID;

/** Proposed entries awaiting review: from a back-fill, an import or a photo (SPEC §3). */
@Entity
@Table(name = "draft")
class Draft extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DraftOrigin origin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DraftStatus status;

    @Sealed("draft.title")
    private String title;

    private UUID conversationId;
    private UUID importJobId;

    @Sealed("draft.proposals")
    private String proposals;

    protected Draft() {}

    /** What the database checked before these values were encrypted (FR-KEY-01). */
    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("title", title, 1, 200);
        ValueChecks.required("proposals", proposals);
    }

    Draft(
            UUID id,
            UUID userId,
            DraftOrigin origin,
            String title,
            UUID conversationId,
            UUID importJobId,
            String proposals) {
        super(id);
        this.userId = userId;
        this.origin = origin;
        this.status = DraftStatus.OPEN;
        this.title = title;
        this.conversationId = conversationId;
        this.importJobId = importJobId;
        this.proposals = proposals;
    }

    UUID getUserId() {
        return userId;
    }

    DraftOrigin getOrigin() {
        return origin;
    }

    DraftStatus getStatus() {
        return status;
    }

    void setStatus(DraftStatus status) {
        this.status = status;
    }

    String getTitle() {
        return title;
    }

    void setTitle(String title) {
        this.title = title;
    }

    UUID getConversationId() {
        return conversationId;
    }

    UUID getImportJobId() {
        return importJobId;
    }

    String getProposals() {
        return proposals;
    }

    void setProposals(String proposals) {
        this.proposals = proposals;
    }
}
