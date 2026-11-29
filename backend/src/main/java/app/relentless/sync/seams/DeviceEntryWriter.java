package app.relentless.sync.seams;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Writes device data as entries (M4 owns entries). Every write belongs to a changeset with origin
 * sync, so a sync can be undone like any other change (FR-HIST-01).
 *
 * <p>Writes keep an entry's id when it's updated: a re-sync changes the entry in place, so overrides
 * that point at it survive (FR-HIST-04). Called inside the sync's transaction, already bound to the
 * user for row-level security.
 */
public interface DeviceEntryWriter {

    /** False until entries exist (M4). Sync then leaves the types that become entries for later. */
    boolean available();

    /**
     * Creates the day's device activity entry, or updates it.
     *
     * @param existingId the entry made from this day before, or null
     * @return the entry's id
     */
    UUID saveDay(UUID userId, UUID changesetId, DeviceDay day, @Nullable UUID existingId);

    /** Creates or updates an activity entry for an exercise session. */
    UUID saveExercise(UUID userId, UUID changesetId, DeviceExercise exercise, @Nullable UUID existingId);

    /** Creates or updates a measurement. */
    UUID saveMeasurement(UUID userId, UUID changesetId, DeviceMeasurement measurement, @Nullable UUID existingId);

    /** Deletes an entry made from device data, because the record was deleted or the data is being removed. */
    void delete(UUID userId, UUID changesetId, EntryKind kind, UUID entryId);
}
