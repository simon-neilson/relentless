package app.relentless.logging;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A day's stored status. Only open and closed are stored; see {@link DayStatus}. */
@Entity
@Table(name = "day")
class Day extends AbstractEntity {

    /** The two statuses that are stored. */
    enum Stored {
        OPEN,
        CLOSED
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private LocalDate date;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Stored status;

    private Instant closedAt;

    protected Day() {}

    Day(UUID id, UUID userId, LocalDate date) {
        super(id);
        this.userId = userId;
        this.date = date;
        this.status = Stored.OPEN;
    }

    LocalDate getDate() {
        return date;
    }

    boolean isClosed() {
        return status == Stored.CLOSED;
    }

    Instant getClosedAt() {
        return closedAt;
    }

    void close(Instant at) {
        status = Stored.CLOSED;
        closedAt = at;
    }

    void reopen() {
        status = Stored.OPEN;
        closedAt = null;
    }
}
