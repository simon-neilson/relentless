package app.relentless.ai;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A user's changes to one task's settings, as JSON. Keys left out keep the default. */
@Entity
@Table(name = "ai_task_setting")
class AiTaskSetting extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String task;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String overrides;

    protected AiTaskSetting() {}

    AiTaskSetting(UUID id, UUID userId, String task, String overrides) {
        super(id);
        this.userId = userId;
        this.task = task;
        this.overrides = overrides;
    }

    String getTask() {
        return task;
    }

    String getOverrides() {
        return overrides;
    }

    void setOverrides(String overrides) {
        this.overrides = overrides;
    }
}
