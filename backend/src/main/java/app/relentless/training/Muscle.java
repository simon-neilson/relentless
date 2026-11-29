package app.relentless.training;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** A muscle within a group, such as side delts (FR-TRN-03). The system's muscles have no user. */
@Entity
@Table(name = "muscle")
public class Muscle extends AbstractEntity {

    private UUID userId;

    @Column(nullable = false)
    private UUID groupId;

    @Column(nullable = false)
    private String key;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private int ord;

    protected Muscle() {}

    Muscle(UUID id, UUID userId, UUID groupId, String key, String name, int ord) {
        super(id);
        this.userId = userId;
        this.groupId = groupId;
        this.key = key;
        this.name = name;
        this.ord = ord;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getGroupId() {
        return groupId;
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
