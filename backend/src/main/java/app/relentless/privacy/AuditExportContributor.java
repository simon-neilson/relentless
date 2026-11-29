package app.relentless.privacy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports the user's own audit trail. */
@Component
@Order(100)
class AuditExportContributor implements ExportContributor {

    private final AuditEventRepository events;

    AuditExportContributor(AuditEventRepository events) {
        this.events = events;
    }

    @Override
    public String section() {
        return "auditEvents";
    }

    @Override
    public List<ExportedAuditEvent> export(UUID userId) {
        return events.findByUserIdOrderByAtAsc(userId).stream()
                .map(e -> new ExportedAuditEvent(
                        e.getAt(), e.getActor(), e.getAction(), e.getResourceType(), e.getResourceId()))
                .toList();
    }

    record ExportedAuditEvent(
            Instant at, AuditActor actor, AuditAction action, String resourceType, String resourceId) {}
}
