package app.relentless.privacy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** One entry in the append-only audit trail. The app role can insert and read, never change. */
@Entity
@Immutable
@Table(name = "audit_event")
public class AuditEvent implements Persistable<UUID> {

    @Id
    private UUID id;

    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AuditActor actor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AuditAction action;

    private String resourceType;

    private String resourceId;

    @Column(nullable = false)
    private Instant at;

    @Transient
    private boolean isNew = true;

    protected AuditEvent() {}

    AuditEvent(UUID userId, AuditActor actor, AuditAction action, String resourceType, String resourceId, Instant at) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.actor = actor;
        this.action = action;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.at = at;
    }

    @Override
    public UUID getId() {
        return id;
    }

    /** Events are only ever inserted, so saving one never needs to check whether it exists. */
    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    void markNotNew() {
        isNew = false;
    }

    public UUID getUserId() {
        return userId;
    }

    public AuditActor getActor() {
        return actor;
    }

    public AuditAction getAction() {
        return action;
    }

    public String getResourceType() {
        return resourceType;
    }

    public String getResourceId() {
        return resourceId;
    }

    public Instant getAt() {
        return at;
    }
}
