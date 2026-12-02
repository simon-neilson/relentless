package app.relentless.training;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
    private BigDecimal loadEntered;

    private BigDecimal loadCounted;

    private BigDecimal bodyweightUsed;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WeightRule weightRule;

    /** Null for a set of an exercise that records no reps. */
    private Integer reps;

    @Column(name = "duration_s")
    private Integer durationSeconds;

    @Column(name = "distance_m")
    private BigDecimal distanceMeters;

    private Integer count;

    /** A number with the exercise's own unit, such as a score or a level. */
    private BigDecimal value;

    private BigDecimal rpe;

    private BigDecimal suggestedLoad;

    private Integer suggestedReps;

    @Column(nullable = false)
    private Instant completedAt;

    @Column(name = "rest_s_actual")
    private Integer restSecondsActual;

    @Column(nullable = false)
    private String notes = "";

    protected SetEntry() {}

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
        this.loadEntered = loadEntered;
        this.loadCounted = loadCounted;
        this.bodyweightUsed = bodyweightUsed;
        this.weightRule = weightRule;
        this.reps = reps;
        this.rpe = rpe;
        this.completedAt = completedAt;
        this.restSecondsActual = restSecondsActual;
        this.notes = notes;
    }

    /** What the set recorded besides weight and reps (FR-TRN-40); each null when not recorded. */
    void quantities(Integer durationSeconds, BigDecimal distanceMeters, Integer count, BigDecimal value) {
        this.durationSeconds = durationSeconds;
        this.distanceMeters = distanceMeters;
        this.count = count;
        this.value = value;
    }

    void suggested(BigDecimal load, Integer reps) {
        this.suggestedLoad = load;
        this.suggestedReps = reps;
    }

    void recount(WeightRule rule, BigDecimal counted) {
        this.weightRule = rule;
        if (loadEntered != null) {
            this.loadCounted = counted;
        }
    }

    void moveTo(UUID exerciseId) {
        this.exerciseId = exerciseId;
    }
}
