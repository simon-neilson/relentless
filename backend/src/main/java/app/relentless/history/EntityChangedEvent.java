package app.relentless.history;

import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * One entity changed through a changeset: logged, edited, deleted, restored, undone or put back.
 * Published inside the change's transaction, so a listener's own writes commit or roll back with
 * it. The states are as the history keeps them ({@link RevisionStore#current}); a null before means
 * it was just created.
 */
public record EntityChangedEvent(
        UUID userId, ChangeOrigin origin, String entityType, UUID entityId, JsonNode before, JsonNode after) {}
