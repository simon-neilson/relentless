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

    @Column(nullable = false)
    private BigDecimal loadEntered;

    @Column(nullable = false)
    private BigDecimal loadCounted;

    private BigDecimal bodyweightUsed;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WeightRule weightRule;

    @Column(nullable = false)
    private int reps;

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

    public BigDecimal getLoadEntered() {
        return loadEntered;
    }

    public BigDecimal getLoadCounted() {
        return loadCounted;
    }

    public BigDecimal getBodyweightUsed() {
        return bodyweightUsed;
    }

    public WeightRule getWeightRule() {
        return weightRule;
    }

    public int getReps() {
        return reps;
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

    TrainingMaths.Figures figures() {
        return new TrainingMaths.Figures(loadCounted, reps, kind);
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
            int reps,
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

    void suggested(BigDecimal load, Integer reps) {
        this.suggestedLoad = load;
        this.suggestedReps = reps;
    }

    void recount(WeightRule rule, BigDecimal counted) {
        this.weightRule = rule;
        this.loadCounted = counted;
    }

    void moveTo(UUID exerciseId) {
        this.exerciseId = exerciseId;
    }
}
