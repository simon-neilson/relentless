package app.relentless.ai;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One task instance's conversation (SPEC §6.5). */
@Entity
@Table(name = "conversation")
class Conversation extends AbstractEntity {

    enum Status {
        ACTIVE,
        /** Paused on a question or a confirmation. */
        WAITING,
        CLOSED
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String task;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    private LocalDate day;

    @Sealed("conversation.pending")
    private String pending;

    private UUID continues;

    /** When the person removed this conversation's last turn, which got no reply. */
    private Instant failureDismissedAt;

    /**
     * The conversation as the person read it, kept once it's past the retention period; the nightly
     * sweep then deletes its messages (D68).
     */
    @Sealed("conversation.archive")
    private String archive;

    private Instant archivedAt;

    protected Conversation() {}

    Conversation(UUID id, UUID userId, String task, LocalDate day, UUID continues) {
        super(id);
        this.userId = userId;
        this.task = task;
        this.status = Status.ACTIVE;
        this.day = day;
        this.continues = continues;
    }

    UUID getUserId() {
        return userId;
    }

    String getTask() {
        return task;
    }

    Status getStatus() {
        return status;
    }

    void setStatus(Status status) {
        this.status = status;
    }

    LocalDate getDay() {
        return day;
    }

    String getPending() {
        return pending;
    }

    void setPending(String pending) {
        this.pending = pending;
    }

    UUID getContinues() {
        return continues;
    }

    Instant getFailureDismissedAt() {
        return failureDismissedAt;
    }

    void setFailureDismissedAt(Instant failureDismissedAt) {
        this.failureDismissedAt = failureDismissedAt;
    }

    String getArchive() {
        return archive;
    }

    Instant getArchivedAt() {
        return archivedAt;
    }

    void archive(String transcript, Instant at) {
        this.archive = transcript;
        this.archivedAt = at;
    }
}
