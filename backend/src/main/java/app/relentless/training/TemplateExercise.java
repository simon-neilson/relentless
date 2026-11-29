package app.relentless.training;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

    @Column(nullable = false)
    private int sets;

    @Column(nullable = false)
    private int repMin;

    @Column(nullable = false)
    private int repMax;

    @Column(name = "rest_s")
    private Integer restSeconds;

    private BigDecimal startLoad;

    @Column(nullable = false)
    private boolean supersetWithNext;

    @Column(nullable = false)
    private String notes = "";

    protected TemplateExercise() {}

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

    public String getNotes() {
        return notes;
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
        this.startLoad = startLoad;
        this.supersetWithNext = supersetWithNext;
        this.notes = notes;
    }

    void moveTo(UUID exerciseId) {
        this.exerciseId = exerciseId;
    }
}
