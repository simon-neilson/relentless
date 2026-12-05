package app.relentless.sync;

import app.relentless.history.Changeset;
import app.relentless.sync.seams.DeviceEntry;
import app.relentless.sync.seams.EntryKind;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * One sync batch's user, settings, running counts, and the entry changes waiting to be written
 * ({@link SyncIngestService}). Opened and finished by {@link SyncBatches}.
 */
final class SyncBatch {
    final UUID userId;
    final Hub hub;
    final ZoneId zone;
    final Set<String> enabledKeys;
    final Instant now;
    final List<BmrReading> bmrReadings = new ArrayList<>();
    final Set<UUID> mergedInto = new HashSet<>();
    final ReadingContest.Round readings = new ReadingContest.Round();
    final SessionContest.Round sessions = new SessionContest.Round();
    final PendingEntries pending = new PendingEntries();

    @Nullable
    Changeset sleepChangeset;

    @Nullable
    Duration mergeWindow;

    int created;
    int updated;
    int unchanged;
    int deleted;
    int merged;
    int attached;
    int skipped;

    private final HealthConnectTypes types;
    private final ExternalRefRepository refs;

    SyncBatch(
            UUID userId,
            Hub hub,
            ZoneId zone,
            Set<String> enabledKeys,
            Instant now,
            HealthConnectTypes types,
            ExternalRefRepository refs) {
        this.userId = userId;
        this.hub = hub;
        this.zone = zone;
        this.enabledKeys = enabledKeys;
        this.now = now;
        this.types = types;
        this.refs = refs;
    }

    /** The type, if it's switched on and stored this way. */
    @Nullable
    DataType enabled(String key, StoredAs storedAs) {
        return types.find(key)
                .filter(type -> type.storedAs() == storedAs && enabledKeys.contains(key))
                .orElse(null);
    }

    /** This hub's record with the id, as stored before. */
    Optional<ExternalRef> findRef(String externalId) {
        return refs.findByUserIdAndSourceAndExternalId(userId, hub.id(), externalId);
    }

    /** Creates an entry when the batch is written, then hands its id on. */
    void create(DeviceEntry entry, Consumer<UUID> then) {
        pending.create(hub, entry, then);
    }

    void update(UUID entryId, DeviceEntry entry) {
        pending.update(entryId, entry);
    }

    void delete(EntryKind kind, UUID entryId) {
        pending.delete(kind, entryId);
    }

    static Hub hubOf(ExternalRef ref) {
        return Hub.ofId(ref.getSource()).orElseThrow(() -> new IllegalStateException("Not a hub: " + ref.getSource()));
    }

    static void requireOrder(Instant start, Instant end) {
        if (!end.isAfter(start)) {
            throw problem(HttpStatus.BAD_REQUEST, "A record ends before it starts.");
        }
    }

    static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }

    record BmrReading(Instant at, double kcalPerDay) {}
}
