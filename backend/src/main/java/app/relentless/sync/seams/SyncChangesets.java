package app.relentless.sync.seams;

import java.util.UUID;

/** Changesets with origin sync (M4 owns history, FR-HIST-01). */
public interface SyncChangesets {

    /**
     * Opens a changeset for one sync's changes, inside the caller's transaction.
     *
     * @param description a plain description, such as "Health Connect sync"; never health data
     * @return its id
     */
    UUID open(UUID userId, String description);

    /**
     * Records the state of a row of a table device sync owns (such as a sleep session) before and
     * after a change, as JSON; null before for a new row, null after for a deleted one.
     */
    void recordRevision(UUID changesetId, String entityType, UUID entityId, String before, String after);
}
