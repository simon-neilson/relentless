package app.relentless.context.upload;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;

/** One upload into context and the proposals made from it (FR-INT-07). Both columns of text are ciphertext. */
@Entity
@Table(name = "context_upload")
public class ContextUpload extends AbstractEntity {

    /** Where an upload stands. */
    public enum Status {
        /** Proposals waiting for the user. */
        REVIEW,
        /** Every proposal applied or dismissed. */
        DONE,
        DISCARDED
    }

    @Column(nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private String sourceName;

    @Column(nullable = false)
    private String proposals;

    @Version
    @Column(nullable = false)
    private int version;

    protected ContextUpload() {}

    ContextUpload(UUID id, UUID userId, String storedName, String storedProposals) {
        super(id);
        this.userId = userId;
        this.status = Status.REVIEW;
        this.sourceName = storedName;
        this.proposals = storedProposals;
    }

    public UUID getUserId() {
        return userId;
    }

    public Status getStatus() {
        return status;
    }

    public String getSourceName() {
        return sourceName;
    }

    public String getProposals() {
        return proposals;
    }

    void setStatus(Status status) {
        this.status = status;
    }

    void setProposals(String storedProposals) {
        this.proposals = storedProposals;
    }
}
