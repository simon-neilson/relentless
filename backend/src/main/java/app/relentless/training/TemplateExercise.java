package app.relentless.training;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/** One exercise in a session template, with its sets, rep range and rest (FR-TRN-05). */
@Entity
@Table(name = "template_exercise")
public class TemplateExercise extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(name = "session_template_id", nullable = false, insertable = false, updatable = false)
    private UUID sessionTemplateId;

    @Column(nullable = false)
    private int ord;

    @Column(nullable = false)
    private UUID exerciseId;

    // Encrypted with the person's key (SPEC FR-KEY-01); checkValues checks what the database did.

    @Sealed("template_exercise.sets")
    @Column(nullable = false)
    private Integer sets;

    @Sealed("template_exercise.rep_min")
    @Column(nullable = false)
    private Integer repMin;

    @Sealed("template_exercise.rep_max")
    @Column(nullable = false)
    private Integer repMax;

    @Sealed("template_exercise.rest_s")
    @Column(name = "rest_s")
    private Integer restSeconds;

    @Sealed("template_exercise.start_load")
    private BigDecimal startLoad;

    @Column(nullable = false)
    private boolean supersetWithNext;

    /** The default for its sets' Rest tick (FR-TRN-05, FR-TRN-10). */
    @Column(nullable = false)
    private boolean restAfter = true;

    @Sealed("template_exercise.notes")
    @Column(nullable = false)
    private String notes = "";

    /** What each set aims for, where its exercise records a time, a distance or a count (FR-TRN-40). */
    @Sealed("template_exercise.duration_s")
    @Column(name = "duration_s")
    private Integer durationSeconds;

    @Sealed("template_exercise.distance_m")
    @Column(name = "distance_m")
    private BigDecimal distanceMeters;

    @Sealed("template_exercise.count")
    private Integer count;

    protected TemplateExercise() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.required("sets", sets);
        ValueChecks.between("sets", sets, 1, 30);
        ValueChecks.required("reps", repMin);
        ValueChecks.required("reps", repMax);
        ValueChecks.between("reps", repMin, 1, 100);
        ValueChecks.between("reps", repMax, repMin, 100);
        ValueChecks.between("rest", restSeconds, 0, 900);
        ValueChecks.atLeast("start load", startLoad, 0);
        ValueChecks.text("notes", notes, 0, 300);
        ValueChecks.between("duration", durationSeconds, 1, 86400);
        ValueChecks.above("distance", distanceMeters, 0);
        ValueChecks.between("distance", distanceMeters, 0, 1000000);
        ValueChecks.between("count", count, 1, 100000);
    }

    TemplateExercise(UUID id, UUID userId) {
        super(id);
        this.userId = userId;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getSessionTemplateId() {
        return sessionTemplateId;
    }

    public int getOrd() {
        return ord;
    }

    public UUID getExerciseId() {
        return exerciseId;
    }

    public int getSets() {
        return sets;
    }

    public int getRepMin() {
        return repMin;
    }

    public int getRepMax() {
        return repMax;
    }

    /** The rest set for this exercise in the template, or null for the exercise's default. */
    public Integer getRestSeconds() {
        return restSeconds;
    }

    public BigDecimal getStartLoad() {
        return startLoad;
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

    public String getNotes() {
        return notes;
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

    void target(Integer durationSeconds, BigDecimal distanceMeters, Integer count) {
        this.durationSeconds = durationSeconds;
        this.distanceMeters = ValueChecks.scaled(distanceMeters, 1);
        this.count = count;
    }

    void set(
            int ord,
            UUID exerciseId,
            int sets,
            int repMin,
            int repMax,
            Integer restSeconds,
            BigDecimal startLoad,
            boolean supersetWithNext,
            String notes) {
        this.ord = ord;
        this.exerciseId = exerciseId;
        this.sets = sets;
        this.repMin = repMin;
        this.repMax = repMax;
        this.restSeconds = restSeconds;
        this.startLoad = TrainingMaths.exactKg(startLoad);
        this.supersetWithNext = supersetWithNext;
        this.notes = notes;
    }

    void moveTo(UUID exerciseId) {
        this.exerciseId = exerciseId;
    }
}
