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
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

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
    @Sealed("draft_item.entry")
    private String entry;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DraftItemStatus status;

    private String sourceRef;

    @Sealed("draft_item.note")
    private String note;

    private UUID committedEntryId;

    /** Readings this item replaces, excluded when it's saved; entry ids, comma-separated. */
    private String replaces;

    protected DraftItem() {}

    /** What the database checked before these values were encrypted (FR-KEY-01). */
    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.required("entry", entry);
        ValueChecks.text("note", note, 0, 500);
    }

    DraftItem(
            UUID id,
            UUID userId,
            UUID draftId,
            int position,
            LocalDate occurredOn,
            String entry,
            String sourceRef,
            String note,
            List<UUID> replaces) {
        super(id);
        this.userId = userId;
        this.draftId = draftId;
        this.position = position;
        this.occurredOn = occurredOn;
        this.entry = entry;
        this.status = DraftItemStatus.INCLUDED;
        this.sourceRef = sourceRef;
        this.note = note;
        this.replaces = replaces == null || replaces.isEmpty()
                ? null
                : replaces.stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    List<UUID> getReplaces() {
        return replaces == null || replaces.isBlank()
                ? List.of()
                : Arrays.stream(replaces.split(",")).map(UUID::fromString).toList();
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
