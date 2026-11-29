package app.relentless.sync.seams;

import java.util.List;
import java.util.UUID;

/**
 * One sync batch's changes to entries, applied together so the batch is a few changesets with origin
 * sync rather than one for every record (FR-HIST-01).
 *
 * @param creates new entries, each with a key the caller chose, to find its id in the result
 * @param updates entries made from device data before, changed in place so their ids stay the same
 *     and overrides that point at them survive (FR-HIST-04)
 * @param deletes entries made from device data whose records were deleted
 */
public record EntryChanges(List<Create> creates, List<Update> updates, List<Delete> deletes) {

    public boolean isEmpty() {
        return creates.isEmpty() && updates.isEmpty() && deletes.isEmpty();
    }

    public record Create(String key, DeviceEntry entry) {}

    public record Update(UUID entryId, DeviceEntry entry) {}

    public record Delete(EntryKind kind, UUID entryId) {}
}
