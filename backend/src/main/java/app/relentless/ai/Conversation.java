package app.relentless.ai;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

    @JdbcTypeCode(SqlTypes.JSON)
    private String pending;

    private UUID continues;

    /** When the person removed this conversation's last turn, which got no reply. */
    private Instant failureDismissedAt;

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
}
