package app.relentless.training;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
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

    @Column(nullable = false)
    private String name;

    /** Its session type (FR-TRN-39); a session started from it takes it. */
    private UUID sessionTypeId;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "session_template_id", nullable = false, updatable = false)
    @OrderBy("ord")
    private List<TemplateExercise> exercises = new ArrayList<>();

    protected SessionTemplate() {}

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

    void set(int ord, String name) {
        this.ord = ord;
        this.name = name;
    }
}
