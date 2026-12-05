package app.relentless.sync;

import app.relentless.sync.seams.DeviceEntry;
import app.relentless.sync.seams.DeviceEntryWriter;
import app.relentless.sync.seams.DeviceMeasurement;
import app.relentless.sync.seams.EntryChanges;
import app.relentless.sync.seams.EntryKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Entry changes waiting to be written together, so a sync is a few changesets rather than one for
 * every record (FR-HIST-01). New entries take their source from the hub they came through, which
 * for a reading that wins again after another app's was deleted (D74) can be the other hub.
 */
final class PendingEntries implements ReadingContest.Entries {

    private final Map<Hub, List<EntryChanges.Create>> creates = new LinkedHashMap<>();
    private final Map<String, Consumer<UUID>> afterCreate = new LinkedHashMap<>();
    private final List<EntryChanges.Update> updates = new ArrayList<>();
    private final List<EntryChanges.Delete> deletes = new ArrayList<>();

    /** Creates an entry when the changes are written, then hands its id on. */
    void create(Hub hub, DeviceEntry entry, Consumer<UUID> then) {
        String key = Integer.toString(afterCreate.size());
        creates.computeIfAbsent(hub, h -> new ArrayList<>()).add(new EntryChanges.Create(key, entry));
        afterCreate.put(key, then);
    }

    void update(UUID entryId, DeviceEntry entry) {
        updates.add(new EntryChanges.Update(entryId, entry));
    }

    void delete(EntryKind kind, UUID entryId) {
        deletes.add(new EntryChanges.Delete(kind, entryId));
    }

    @Override
    public void createReading(Hub hub, DeviceMeasurement reading, Consumer<UUID> then) {
        create(hub, reading, then);
    }

    @Override
    public void updateReading(UUID entryId, DeviceMeasurement reading) {
        update(entryId, reading);
    }

    @Override
    public void deleteReading(UUID entryId) {
        delete(EntryKind.MEASUREMENT, entryId);
    }

    /**
     * Writes everything, updates and deletes in the history as {@code hub}'s, then hands each new
     * entry's id on.
     */
    void apply(DeviceEntryWriter writer, UUID userId, Hub hub) {
        Map<String, UUID> ids = new HashMap<>();
        EntryChanges main = new EntryChanges(creates.getOrDefault(hub, List.of()), updates, deletes);
        if (!main.isEmpty()) {
            ids.putAll(writer.apply(userId, main, hub));
        }
        creates.forEach((other, list) -> {
            if (other != hub) {
                ids.putAll(writer.apply(userId, new EntryChanges(list, List.of(), List.of()), other));
            }
        });
        afterCreate.forEach((key, then) -> then.accept(Objects.requireNonNull(ids.get(key))));
    }
}
