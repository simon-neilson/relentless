package app.relentless.training;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** A muscle group such as Shoulders (FR-TRN-03). The system's groups have no user. */
@Entity
@Table(name = "muscle_group")
public class MuscleGroup extends AbstractEntity {

    private UUID userId;

    @Column(nullable = false)
    private String key;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private int ord;

    protected MuscleGroup() {}

    MuscleGroup(UUID id, UUID userId, String key, String name, int ord) {
        super(id);
        this.userId = userId;
        this.key = key;
        this.name = name;
        this.ord = ord;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getKey() {
        return key;
    }

    public String getName() {
        return name;
    }

    public int getOrd() {
        return ord;
    }
}
