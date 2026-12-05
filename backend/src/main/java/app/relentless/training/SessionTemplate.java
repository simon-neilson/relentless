package app.relentless.training;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One session of a block, such as Push: an ordered list of exercises (FR-TRN-05). */
@Entity
@Table(name = "session_template")
public class SessionTemplate extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(name = "block_id", nullable = false, insertable = false, updatable = false)
    private UUID blockId;

    @Column(nullable = false)
    private int ord;

    @Sealed("session_template.name")
    @Column(nullable = false)
    private String name;

    /** Its session type (FR-TRN-39); a session started from it takes it. */
    private UUID sessionTypeId;

    /** Who set it, when it's a clinician's plan (FR-TRN-43); null when it isn't. */
    private String setBy;

    private LocalDate setOn;

    /** When the clinician next reviews it. */
    private LocalDate reviewOn;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "session_template_id", nullable = false, updatable = false)
    @OrderBy("ord")
    private List<TemplateExercise> exercises = new ArrayList<>();

    protected SessionTemplate() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("name", name, 1, 40);
    }

    SessionTemplate(UUID id, UUID userId) {
        super(id);
        this.userId = userId;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getBlockId() {
        return blockId;
    }

    public int getOrd() {
        return ord;
    }

    public String getName() {
        return name;
    }

    public UUID getSessionTypeId() {
        return sessionTypeId;
    }

    void setSessionTypeId(UUID sessionTypeId) {
        this.sessionTypeId = sessionTypeId;
    }

    public List<TemplateExercise> getExercises() {
        return exercises;
    }

    public String getSetBy() {
        return setBy;
    }

    public LocalDate getSetOn() {
        return setOn;
    }

    public LocalDate getReviewOn() {
        return reviewOn;
    }

    /** Whether it's a clinician's plan (FR-TRN-43). */
    public boolean isClinicianPlan() {
        return setBy != null;
    }

    /** Marks it as a clinician's plan, or not, with [plan] null. */
    void clinician(BlockApi.ClinicianPlan plan) {
        this.setBy = plan == null ? null : plan.setBy().strip();
        this.setOn = plan == null ? null : plan.setOn();
        this.reviewOn = plan == null ? null : plan.reviewOn();
    }

    /** Its clinician's plan, or null. */
    BlockApi.ClinicianPlan clinicianPlan() {
        return setBy == null ? null : new BlockApi.ClinicianPlan(setBy, setOn, reviewOn);
    }

    void set(int ord, String name) {
        this.ord = ord;
        this.name = name;
    }
}
