package app.relentless.history;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * Reads and writes one kind of entity for the history (FR-HIST-01 to FR-HIST-03).
 *
 * <p>Each feature whose entities go into changesets provides one as a bean. A state is the entity
 * as stored, as JSON: encrypted fields stay encrypted, so revisions never hold sensitive values in
 * the clear. Calls happen inside a transaction already bound to the user.
 */
public interface RevisionStore {

    /** The {@code entity_type} recorded on revisions, such as {@code food_entry}. */
    String entityType();

    /** The entity as it is now, deleted or not; empty if the user has no such entity. */
    Optional<JsonNode> current(UUID userId, UUID entityId);

    /**
     * Puts the entity into a state taken from {@link #current}. A null state means the entity
     * shouldn't exist, so it's soft-deleted.
     */
    void apply(UUID userId, UUID entityId, JsonNode state);

    /** Whether this state is a deleted entity. */
    boolean isDeleted(JsonNode state);

    /** The day the entity belongs to, if it has one, for putting back a day or range. */
    Optional<LocalDate> occurredOn(JsonNode state);

    /**
     * A few plain words saying what the entity is, such as "Flat white", for the history screen. It
     * never holds sensitive values, which are encrypted in the state.
     */
    String describe(UUID userId, JsonNode state);
}
