package app.relentless.sync;

import app.relentless.history.ChangeOrigin;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import app.relentless.sync.SyncApi.SleepRecord;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A sync batch's sleep. Of other apps' nights that overlap, the longer counts ({@link SessionContest},
 * settled by {@link RecordContests}, D74); one that counts is its own sleep session, recorded in one
 * changeset per batch so it can be undone.
 */
@Component
class SleepIngest {

    private final ExternalRefRepository refs;
    private final SleepSessionRepository sleeps;
    private final SleepRevisionStore sleepRevisions;
    private final ChangesetService changesets;
    private final JsonMapper json;

    SleepIngest(
            ExternalRefRepository refs,
            SleepSessionRepository sleeps,
            SleepRevisionStore sleepRevisions,
            ChangesetService changesets,
            JsonMapper json) {
        this.refs = refs;
        this.sleeps = sleeps;
        this.sleepRevisions = sleepRevisions;
        this.changesets = changesets;
        this.json = json;
    }

    void take(SyncBatch batch, SleepRecord record) {
        if (OwnRecords.isOwn(record.dataOrigin())) {
            batch.skipped++; // Relentless wrote it: never read back (FR-DEV-13).
            return;
        }
        DataType type = batch.enabled("sleep", StoredAs.SLEEP);
        if (type == null) {
            batch.skipped++;
            return;
        }
        SyncBatch.requireOrder(record.startAt(), record.endAt());
        Optional<ExternalRef> existing = batch.findRef(record.externalId());
        if (existing.isPresent() && existing.get().getVersion().equals(record.version())) {
            batch.unchanged++;
            return;
        }
        ExternalRef ref = existing.orElseGet(
                () -> new ExternalRef(batch.userId, batch.hub.id(), type.key(), record.externalId()));
        // Weighed against other apps' nights around it, which may be longer (D74).
        batch.sessions.enter(
                SessionContest.Kind.SLEEP,
                ref,
                existing.map(ExternalRef::getLink).orElse(null),
                new SessionContest.Span(record.startAt(), record.endAt()),
                record.dataOrigin(),
                record.device(),
                record.version(),
                json.writeValueAsString(record));
    }

    /** A night's sleep that counts, as settled ({@link SessionContest.Sessions#write}): its own sleep session. */
    void write(SyncBatch batch, ExternalRef ref, @Nullable RefLink before, String held, Consumer<UUID> then) {
        SleepRecord record = json.readValue(held, SleepRecord.class);
        Optional<SleepSession> stored =
                before == RefLink.OWN ? sleeps.findByIdAndUserId(ref.getEntityId(), batch.userId) : Optional.empty();
        JsonNode beforeState = stored.map(sleepRevisions::state).orElse(null);
        Hub hub = SyncBatch.hubOf(ref);
        SleepSession session = stored.orElseGet(() -> before == RefLink.OWN
                // Undone since: the record coming back brings the session back under its old id.
                ? new SleepSession(ref.getEntityId(), batch.userId, hub.id(), record.externalId())
                : new SleepSession(batch.userId, hub.id(), record.externalId()));
        List<SyncApi.SleepStage> stages = record.stages() == null
                ? List.of()
                : record.stages().stream()
                        .sorted(Comparator.comparing(SyncApi.SleepStage::startAt))
                        .toList();
        session.set(
                LocalDate.ofInstant(record.endAt(), batch.zone),
                record.startAt(),
                record.endAt(),
                json.writeValueAsString(stages),
                record.dataOrigin(),
                record.device());
        sleeps.save(session);
        changesets.record(
                changeset(batch),
                SleepRevisionStore.ENTITY_TYPE,
                session.getId(),
                beforeState,
                sleepRevisions.state(session));
        ref.setHeldRecord(held);
        ref.point(
                SleepRevisionStore.ENTITY_TYPE,
                session.getId(),
                RefLink.OWN,
                record.version(),
                record.startAt(),
                record.endAt(),
                record.dataOrigin(),
                record.device());
        refs.save(ref);
        then.accept(session.getId());
    }

    /** Removes a night's sleep session, recorded so it can be undone. */
    void remove(SyncBatch batch, UUID sessionId) {
        sleeps.findByIdAndUserId(sessionId, batch.userId).ifPresent(session -> {
            changesets.record(
                    changeset(batch),
                    SleepRevisionStore.ENTITY_TYPE,
                    session.getId(),
                    sleepRevisions.state(session),
                    null);
            sleeps.delete(session);
        });
    }

    /** Whether the night is still there: an undone one isn't. */
    boolean present(SyncBatch batch, UUID sessionId) {
        return sleeps.findByIdAndUserId(sessionId, batch.userId).isPresent();
    }

    /** A night stored before records were held, as its record would have been. */
    Optional<String> rebuilt(UUID userId, ExternalRef ref) {
        return sleeps.findByIdAndUserId(ref.getEntityId(), userId).map(session -> {
            List<SyncApi.SleepStage> stages = List.of(json.readValue(session.getStages(), SyncApi.SleepStage[].class));
            return json.writeValueAsString(new SleepRecord(
                    ref.getExternalId(),
                    ref.getVersion(),
                    session.getStartAt(),
                    session.getEndAt(),
                    stages,
                    ref.getDataOrigin(),
                    ref.getDevice()));
        });
    }

    /** The batch's one changeset for sleep, opened when first needed. */
    private Changeset changeset(SyncBatch batch) {
        Changeset changeset = batch.sleepChangeset;
        if (changeset == null) {
            changeset = changesets.open(
                    batch.userId, ChangeOrigin.SYNC, LoggedEntries.description(batch.hub) + ": sleep", null, null);
            batch.sleepChangeset = changeset;
        }
        return changeset;
    }
}
