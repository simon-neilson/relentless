package app.relentless.sync.seams;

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
     * @return the id of each created entry, by the key given with it
     */
    Map<String, UUID> apply(UUID userId, EntryChanges changes);
}
