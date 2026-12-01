package app.relentless.training;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;

/**
 * One block interview (FR-TRN-31): its brief, choices, answers and drafts are kept as one JSON
 * document, {@link BlockInterviewState}, always encrypted.
 */
@Entity
@Table(name = "block_interview")
public class BlockInterview extends AbstractEntity {

    public enum Status {
        OPEN,
        /** The block was opened in the builder. */
        USED,
        DISCARDED
    }

    @Column(nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private String state;

    @Version
    @Column(nullable = false)
    private int version;

    protected BlockInterview() {}

    BlockInterview(UUID id, UUID userId) {
        super(id);
        this.userId = userId;
        this.status = Status.OPEN;
        this.state = "";
    }

    public UUID getUserId() {
        return userId;
    }

    public Status getStatus() {
        return status;
    }

    int getVersion() {
        return version;
    }

    void setStatus(Status status) {
        this.status = status;
    }

    /** The state as stored: ciphertext. */
    String getState() {
        return state;
    }

    void setState(String stored) {
        this.state = stored;
    }
}
