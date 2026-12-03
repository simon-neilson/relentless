package app.relentless.training;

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
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * One logged set (FR-TRN-08, FR-TRN-22). It keeps both the entered and the counted load, with the
 * rule and bodyweight used, so history stays right if either changes later.
 */
@Entity
@Table(name = "set_entry")
public class SetEntry extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID sessionId;

    @Column(nullable = false)
    private UUID workoutExerciseId;

    @Column(nullable = false)
    private UUID exerciseId;

    private UUID templateExerciseId;

    @Column(nullable = false)
    private int setNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SetKind kind;

    /** Null for a set of an exercise that records no weight (FR-TRN-40). */
    @Sealed("set_entry.load_entered")
    private BigDecimal loadEntered;

    @Sealed("set_entry.load_counted")
    private BigDecimal loadCounted;

    @Sealed("set_entry.bodyweight_used")
    private BigDecimal bodyweightUsed;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WeightRule weightRule;

    /** Null for a set of an exercise that records no reps. */
    @Sealed("set_entry.reps")
    private Integer reps;

    @Column(name = "duration_s")
    @Sealed("set_entry.duration_s")
    private Integer durationSeconds;

    @Column(name = "distance_m")
    @Sealed("set_entry.distance_m")
    private BigDecimal distanceMeters;

    @Sealed("set_entry.count")
    private Integer count;

    /** A number with the exercise's own unit, such as a score or a level. */
    @Sealed("set_entry.value")
    private BigDecimal value;

    @Sealed("set_entry.rpe")
    private BigDecimal rpe;

    @Sealed("set_entry.suggested_load")
    private BigDecimal suggestedLoad;

    @Sealed("set_entry.suggested_reps")
    private Integer suggestedReps;

    @Column(nullable = false)
    private Instant completedAt;

    @Column(name = "rest_s_actual")
    @Sealed("set_entry.rest_s_actual")
    private Integer restSecondsActual;

    @Sealed("set_entry.notes")
    private String notes = "";

    protected SetEntry() {}

    /** What the database checked before these values were encrypted (FR-KEY-01). */
    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.atLeast("entered load", loadEntered, 0);
        ValueChecks.atLeast("counted load", loadCounted, 0);
        ValueChecks.between("reps", reps, 0, 200);
        ValueChecks.between("rpe", rpe, 1, 10);
        ValueChecks.atLeast("rest", restSecondsActual, 0);
        ValueChecks.text("notes", notes, 0, 300);
        ValueChecks.between("time", durationSeconds, 0, 86400);
        ValueChecks.between("distance", distanceMeters, 0, 1000000);
        ValueChecks.between("count", count, 0, 100000);
    }

    SetEntry(UUID id, UUID userId, UUID sessionId) {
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

    public UUID getWorkoutExerciseId() {
        return workoutExerciseId;
    }

    public UUID getExerciseId() {
        return exerciseId;
    }

    public UUID getTemplateExerciseId() {
        return templateExerciseId;
    }

    public int getSetNo() {
        return setNo;
    }

    public SetKind getKind() {
        return kind;
    }

    /** The entered load, or zero for a set that records no weight. */
    public BigDecimal getLoadEntered() {
        return loadEntered == null ? BigDecimal.ZERO : loadEntered;
    }

    /** The counted load, or zero for a set that records no weight. */
    public BigDecimal getLoadCounted() {
        return loadCounted == null ? BigDecimal.ZERO : loadCounted;
    }

    /** The entered load as recorded: null when the set records no weight. */
    public BigDecimal loadEnteredOrNull() {
        return loadEntered;
    }

    public BigDecimal loadCountedOrNull() {
        return loadCounted;
    }

    /**
     * Whether it's a set of weight and reps: only these count in volume, records, progression, the
     * block grid, the reports and the muscle map (FR-TRN-40).
     */
    public boolean isWeightAndReps() {
        return reps != null && loadCounted != null;
    }

    public BigDecimal getBodyweightUsed() {
        return bodyweightUsed;
    }

    public WeightRule getWeightRule() {
        return weightRule;
    }

    /** The reps, or zero for a set that records none. */
    public int getReps() {
        return reps == null ? 0 : reps;
    }

    public Integer repsOrNull() {
        return reps;
    }

    public Integer getDurationSeconds() {
        return durationSeconds;
    }

    public BigDecimal getDistanceMeters() {
        return distanceMeters;
    }

    public Integer getCount() {
        return count;
    }

    public BigDecimal getValue() {
        return value;
    }

    public BigDecimal getRpe() {
        return rpe;
    }

    public BigDecimal getSuggestedLoad() {
        return suggestedLoad;
    }

    public Integer getSuggestedReps() {
        return suggestedReps;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Integer getRestSecondsActual() {
        return restSecondsActual;
    }

    public String getNotes() {
        return notes;
    }

    /** Its weight and reps, for volume and records; zero for a set that records neither. */
    TrainingMaths.Figures figures() {
        return new TrainingMaths.Figures(getLoadCounted(), getReps(), kind);
    }

    /** Moves the set in time with its session. */
    void shift(Duration by) {
        this.completedAt = completedAt.plus(by);
    }

    void placeIn(WorkoutExercise exercise, int setNo) {
        this.workoutExerciseId = exercise.getId();
        this.exerciseId = exercise.getExerciseId();
        this.templateExerciseId = exercise.getTemplateExerciseId();
        this.setNo = setNo;
    }

    void record(
            SetKind kind,
            BigDecimal loadEntered,
            BigDecimal loadCounted,
            BigDecimal bodyweightUsed,
            WeightRule weightRule,
            Integer reps,
            BigDecimal rpe,
            Instant completedAt,
            Integer restSecondsActual,
            String notes) {
        this.kind = kind;
        this.loadEntered = ValueChecks.scaled(loadEntered, 2);
        this.loadCounted = ValueChecks.scaled(loadCounted, 2);
        this.bodyweightUsed = ValueChecks.scaled(bodyweightUsed, 2);
        this.weightRule = weightRule;
        this.reps = reps;
        this.rpe = ValueChecks.scaled(rpe, 1);
        this.completedAt = completedAt;
        this.restSecondsActual = restSecondsActual;
        this.notes = notes;
    }

    /** What the set recorded besides weight and reps (FR-TRN-40); each null when not recorded. */
    void quantities(Integer durationSeconds, BigDecimal distanceMeters, Integer count, BigDecimal value) {
        this.durationSeconds = durationSeconds;
        this.distanceMeters = ValueChecks.scaled(distanceMeters, 1);
        this.count = count;
        this.value = ValueChecks.scaled(value, 2);
    }

    void suggested(BigDecimal load, Integer reps) {
        this.suggestedLoad = ValueChecks.scaled(load, 2);
        this.suggestedReps = reps;
    }

    void recount(WeightRule rule, BigDecimal counted) {
        this.weightRule = rule;
        if (loadEntered != null) {
            this.loadCounted = ValueChecks.scaled(counted, 2);
        }
    }

    void moveTo(UUID exerciseId) {
        this.exerciseId = exerciseId;
    }
}
