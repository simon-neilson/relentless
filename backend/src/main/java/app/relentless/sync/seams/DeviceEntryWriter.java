package app.relentless.sync.seams;

import app.relentless.sync.Hub;
import java.util.Map;
import java.util.UUID;

/**
 * Writes device data as entries, through the logging feature's {@code EntryService}, which owns
 * entries and their history. Called inside the sync's transaction, already bound to the user for
 * row-level security.
 */
public interface DeviceEntryWriter {

    /**
     * Applies a batch's changes. An update or delete of an entry the user has since deleted in the
     * app is skipped: their choice stands.
     *
     * @param hub the hub the changes came through, which new entries take as their source
     * @return the id of each created entry, by the key given with it
     */
    Map<String, UUID> apply(UUID userId, EntryChanges changes, Hub hub);
}
