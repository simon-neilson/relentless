package app.relentless.training;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A set of session templates repeated for a number of weeks (FR-TRN-04). */
@Entity
@Table(name = "block")
public class Block extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    // Encrypted with the person's key (SPEC FR-KEY-01); checkValues checks what the database did.

    @Sealed("block.name")
    @Column(nullable = false)
    private String name;

    @Sealed("block.weeks")
    @Column(nullable = false)
    private Integer weeks;

    private LocalDate startDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BlockStatus status;

    private UUID copiedFromBlockId;

    private Instant endedAt;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "block_id", nullable = false, updatable = false)
    @OrderBy("ord")
    private List<SessionTemplate> sessions = new ArrayList<>();

    protected Block() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("name", name, 1, 60);
        ValueChecks.required("weeks", weeks);
        ValueChecks.between("weeks", weeks, 1, 12);
    }

    Block(UUID id, UUID userId, BlockStatus status, UUID copiedFromBlockId) {
        super(id);
        this.userId = userId;
        this.status = status;
        this.copiedFromBlockId = copiedFromBlockId;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public int getWeeks() {
        return weeks;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public BlockStatus getStatus() {
        return status;
    }

    public UUID getCopiedFromBlockId() {
        return copiedFromBlockId;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public List<SessionTemplate> getSessions() {
        return sessions;
    }

    void setName(String name) {
        this.name = name;
    }

    void setWeeks(int weeks) {
        this.weeks = weeks;
    }

    void setStartDate(LocalDate startDate) {
        this.startDate = startDate;
    }

    void activate(LocalDate today) {
        status = BlockStatus.ACTIVE;
        endedAt = null;
        if (startDate == null) {
            startDate = today;
        }
    }

    void complete(Instant at) {
        status = BlockStatus.COMPLETED;
        endedAt = at;
    }
}
