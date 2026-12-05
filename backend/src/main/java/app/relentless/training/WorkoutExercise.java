package app.relentless.training;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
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
    @Sealed("workout_exercise.planned_sets")
    private Integer plannedSets;

    @Column(nullable = false)
    @Sealed("workout_exercise.rep_min")
    private Integer repMin;

    @Column(nullable = false)
    @Sealed("workout_exercise.rep_max")
    private Integer repMax;

    @Column(name = "rest_s", nullable = false)
    @Sealed("workout_exercise.rest_s")
    private Integer restSeconds;

    /** Warm-ups planned before the working sets (FR-TRN-20); null is none. */
    @Sealed("workout_exercise.warmup_sets")
    private Integer warmupSets;

    @Column(nullable = false)
    private boolean supersetWithNext;

    /** The block's "Rest after each set" for it, when it started (FR-TRN-05); on otherwise. */
    @Column(nullable = false)
    private boolean restAfter = true;

    protected WorkoutExercise() {}

    /** What the database checked before these values were encrypted (FR-KEY-01). */
    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.between("planned sets", ValueChecks.required("planned sets", plannedSets), 0, 12);
        ValueChecks.between("lowest reps", ValueChecks.required("lowest reps", repMin), 1, 100);
        ValueChecks.between("highest reps", ValueChecks.required("highest reps", repMax), 1, 100);
        ValueChecks.between("rest", ValueChecks.required("rest", restSeconds), 0, 900);
        if (warmupSets != null) {
            ValueChecks.between("warm-up sets", warmupSets, 0, plannedSets);
        }
        if (repMin > repMax) {
            throw new IllegalArgumentException("A record's lowest reps can't be above its highest");
        }
    }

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

    /** How many of its first sets are warm-ups planned before the working sets (FR-TRN-20). */
    public int getWarmupSets() {
        return warmupSets == null ? 0 : warmupSets;
    }

    void setWarmupSets(int warmupSets) {
        this.warmupSets = warmupSets == 0 ? null : warmupSets;
    }

    public boolean isSupersetWithNext() {
        return supersetWithNext;
    }

    public boolean isRestAfter() {
        return restAfter;
    }

    void setRestAfter(boolean restAfter) {
        this.restAfter = restAfter;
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
