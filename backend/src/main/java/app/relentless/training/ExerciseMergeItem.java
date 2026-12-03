package app.relentless.training;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/** A template entry, session entry or set a merge moved (FR-TRN-02). */
@Entity
@Table(name = "exercise_merge_item")
class ExerciseMergeItem extends AbstractEntity {

    enum Kind {
        TEMPLATE,
        WORKOUT,
        SET
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID mergeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(nullable = false)
    private UUID itemId;

    protected ExerciseMergeItem() {}

    ExerciseMergeItem(UUID userId, UUID mergeId, Kind kind, UUID itemId) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.mergeId = mergeId;
        this.kind = kind;
        this.itemId = itemId;
    }

    Kind getKind() {
        return kind;
    }

    UUID getItemId() {
        return itemId;
    }
}
