package app.relentless.training;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * One exercise in a session, in order: copied from the template at the start, then swapped,
 * added or changed during the session without touching the template (FR-TRN-12).
 */
@Entity
@Table(name = "workout_exercise")
public class WorkoutExercise extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID sessionId;

    @Column(nullable = false)
    private int ord;

    @Column(nullable = false)
    private UUID exerciseId;

    private UUID templateExerciseId;

    @Column(nullable = false)
    private int plannedSets;

    @Column(nullable = false)
    private int repMin;

    @Column(nullable = false)
    private int repMax;

    @Column(name = "rest_s", nullable = false)
    private int restSeconds;

    @Column(nullable = false)
    private boolean supersetWithNext;

    protected WorkoutExercise() {}

    WorkoutExercise(UUID id, UUID userId, UUID sessionId) {
        super(id);
        this.userId = userId;
        this.sessionId = sessionId;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public int getOrd() {
        return ord;
    }

    public UUID getExerciseId() {
        return exerciseId;
    }

    public UUID getTemplateExerciseId() {
        return templateExerciseId;
    }

    public int getPlannedSets() {
        return plannedSets;
    }

    public int getRepMin() {
        return repMin;
    }

    public int getRepMax() {
        return repMax;
    }

    public int getRestSeconds() {
        return restSeconds;
    }

    public boolean isSupersetWithNext() {
        return supersetWithNext;
    }

    void set(
            int ord,
            UUID exerciseId,
            UUID templateExerciseId,
            int plannedSets,
            int repMin,
            int repMax,
            int restSeconds,
            boolean supersetWithNext) {
        this.ord = ord;
        this.exerciseId = exerciseId;
        this.templateExerciseId = templateExerciseId;
        this.plannedSets = plannedSets;
        this.repMin = repMin;
        this.repMax = repMax;
        this.restSeconds = restSeconds;
        this.supersetWithNext = supersetWithNext;
    }

    void setOrd(int ord) {
        this.ord = ord;
    }

    void setPlannedSets(int plannedSets) {
        this.plannedSets = plannedSets;
    }

    void setRepRange(int repMin, int repMax) {
        this.repMin = repMin;
        this.repMax = repMax;
    }

    void setRestSeconds(int restSeconds) {
        this.restSeconds = restSeconds;
    }

    /** Swaps in another exercise for this session only; the template stays as it is. */
    void swapTo(UUID exerciseId) {
        this.exerciseId = exerciseId;
    }
}
