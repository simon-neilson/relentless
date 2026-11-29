package app.relentless.sync.seams;

import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Stands in for M4's changesets: hands out an id and records nothing, so sync works but can't be
 * undone yet. Delete this class when M4's implementation of {@link SyncChangesets} lands.
 */
@Component
class NoChangesets implements SyncChangesets {

    @Override
    public UUID open(UUID userId, String description) {
        return UUID.randomUUID();
    }

    @Override
    public void recordRevision(UUID changesetId, String entityType, UUID entityId, String before, String after) {}
}
