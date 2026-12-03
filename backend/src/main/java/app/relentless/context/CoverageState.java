package app.relentless.context;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Where one checklist item of one section stands (FR-INT-05). An item with no row is not yet
 * covered, so {@link CoverageStatus#NOT_COVERED} is never stored.
 */
@Entity
@Table(name = "coverage_state")
public class CoverageState extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID sectionId;

    @Column(nullable = false)
    private String itemKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CoverageStatus status;

    /** Encrypted with the person's key (SPEC FR-KEY-01); the item's key is its id and stays readable. */
    @Sealed("coverage_state.note")
    @Column(nullable = false)
    private String note;

    /** True when {@link #note} holds ciphertext from the field cipher. */
    @Column(nullable = false)
    private boolean noteEncrypted;

    protected CoverageState() {}

    CoverageState(UUID id, UUID userId, UUID sectionId, String itemKey) {
        super(id);
        this.userId = userId;
        this.sectionId = sectionId;
        this.itemKey = itemKey;
        this.note = "";
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getSectionId() {
        return sectionId;
    }

    public String getItemKey() {
        return itemKey;
    }

    public CoverageStatus getStatus() {
        return status;
    }

    public String getNote() {
        return note;
    }

    public boolean isNoteEncrypted() {
        return noteEncrypted;
    }

    /** @param storedNote the note as it is stored: ciphertext when {@code encrypted} */
    void set(CoverageStatus status, String storedNote, boolean encrypted) {
        this.status = status;
        this.note = storedNote;
        this.noteEncrypted = encrypted;
    }
}
