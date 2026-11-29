package app.relentless.privacy;

import java.time.Clock;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records audit events (SPEC §9.3).
 *
 * <p>An event is written in the caller's transaction, so it commits or rolls back with the change it
 * describes, under the same row-level security binding.
 */
@Service
public class AuditService {

    private final AuditEventRepository events;
    private final Clock clock;

    public AuditService(AuditEventRepository events, Clock clock) {
        this.events = events;
        this.clock = clock;
    }

    /**
     * @param userId the user the event belongs to, or null for system and admin events
     * @param resourceId the affected resource's id, if any; never personal data
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(
            @Nullable UUID userId,
            AuditActor actor,
            AuditAction action,
            @Nullable String resourceType,
            @Nullable Object resourceId) {
        String id = resourceId == null ? null : resourceId.toString();
        events.save(new AuditEvent(userId, actor, action, resourceType, id, clock.instant()));
    }
}
