package app.relentless.training;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A merge of one exercise into another, kept so it can be undone (FR-TRN-02, D61). */
@Entity
@Table(name = "exercise_merge")
class ExerciseMerge extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID fromExerciseId;

    @Column(nullable = false)
    private UUID intoExerciseId;

    @Column(nullable = false)
    private Instant mergedAt;

    private Instant undoneAt;

    protected ExerciseMerge() {}

    ExerciseMerge(UUID id, UUID userId, UUID fromExerciseId, UUID intoExerciseId, Instant mergedAt) {
        super(id);
        this.userId = userId;
        this.fromExerciseId = fromExerciseId;
        this.intoExerciseId = intoExerciseId;
        this.mergedAt = mergedAt;
    }

    UUID getUserId() {
        return userId;
    }

    UUID getFromExerciseId() {
        return fromExerciseId;
    }

    UUID getIntoExerciseId() {
        return intoExerciseId;
    }

    boolean isUndone() {
        return undoneAt != null;
    }

    void undone(Instant at) {
        undoneAt = at;
    }
}
