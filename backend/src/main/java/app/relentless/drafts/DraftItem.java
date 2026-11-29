package app.relentless.drafts;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One proposed entry in a draft. */
@Entity
@Table(name = "draft_item")
class DraftItem extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID draftId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false)
    private LocalDate occurredOn;

    /** The entry as it would be logged ({@code EntriesApi.EntryInput}), as JSON. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String entry;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DraftItemStatus status;

    private String sourceRef;
    private String note;
    private UUID committedEntryId;

    protected DraftItem() {}

    DraftItem(
            UUID id,
            UUID userId,
            UUID draftId,
            int position,
            LocalDate occurredOn,
            String entry,
            String sourceRef,
            String note) {
        super(id);
        this.userId = userId;
        this.draftId = draftId;
        this.position = position;
        this.occurredOn = occurredOn;
        this.entry = entry;
        this.status = DraftItemStatus.INCLUDED;
        this.sourceRef = sourceRef;
        this.note = note;
    }

    UUID getDraftId() {
        return draftId;
    }

    int getPosition() {
        return position;
    }

    LocalDate getOccurredOn() {
        return occurredOn;
    }

    String getEntry() {
        return entry;
    }

    void setEntry(LocalDate occurredOn, String entry) {
        this.occurredOn = occurredOn;
        this.entry = entry;
    }

    DraftItemStatus getStatus() {
        return status;
    }

    void setStatus(DraftItemStatus status) {
        this.status = status;
    }

    String getSourceRef() {
        return sourceRef;
    }

    String getNote() {
        return note;
    }

    void setNote(String note) {
        this.note = note;
    }

    UUID getCommittedEntryId() {
        return committedEntryId;
    }

    void committed(UUID entryId) {
        this.status = DraftItemStatus.COMMITTED;
        this.committedEntryId = entryId;
    }
}
