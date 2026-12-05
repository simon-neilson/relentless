package app.relentless.sync;

import app.relentless.sync.seams.EntryKind;
import app.relentless.sync.seams.EntryReader;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Settles which of several apps' records count, across a sync and the ones before (FR-DEV-06, D74):
 * readings ({@link ReadingContest}) and sessions ({@link SessionContest}), and what a deleted record,
 * or a hub disconnected, does to the ones around it.
 */
@Component
class RecordContests {

    private final ReadingContest readingContest;
    private final SessionContest sessionContest;
    private final ExerciseIngest exercises;
    private final SleepIngest sleep;
    private final EntryReader entryReader;
    private final ExternalRefRepository refs;
    private final SyncBatches batches;

    RecordContests(
            ReadingContest readingContest,
            SessionContest sessionContest,
            ExerciseIngest exercises,
            SleepIngest sleep,
            EntryReader entryReader,
            ExternalRefRepository refs,
            SyncBatches batches) {
        this.readingContest = readingContest;
        this.sessionContest = sessionContest;
        this.exercises = exercises;
        this.sleep = sleep;
        this.entryReader = entryReader;
        this.refs = refs;
        this.batches = batches;
    }

    /**
     * Settles which of several apps' readings, then sessions, count: what the records that came in,
     * changed or went did to those around them.
     */
    void settle(SyncBatch batch) {
        settleReadings(batch);
        settleSessions(batch);
    }

    private void settleReadings(SyncBatch batch) {
        if (batch.readings.isEmpty()) {
            return;
        }
        ReadingContest.Outcome outcome = readingContest.settle(batch.userId, batch.readings, batch.pending);
        batch.created += outcome.created;
        batch.updated += outcome.updated;
        batch.merged += outcome.outranked;
    }

    private void settleSessions(SyncBatch batch) {
        if (batch.sessions.isEmpty()) {
            return;
        }
        SessionContest.Outcome outcome = sessionContest.settle(batch.userId, batch.sessions, new Sessions(batch));
        batch.created += outcome.created;
        batch.updated += outcome.updated;
        batch.merged += outcome.outranked;
    }

    /**
     * After a hub's data is deleted: the other hub's sessions that lost to its sessions count again.
     * Called inside the disconnect's transaction, bound to the user.
     */
    void settleSessionsAfterDisconnect(UUID userId, Hub hub, List<ExternalRef> gone) {
        SyncBatch batch = batches.afterDisconnect(userId, hub);
        for (ExternalRef ref : gone) {
            SessionContest.Kind kind = sessionKind(ref);
            if (kind != null && (ref.getLink() == RefLink.OWN || ref.getLink() == RefLink.OUTRANKED)) {
                batch.sessions.vacate(kind, new SessionContest.Span(ref.getRecordStartAt(), ref.getRecordEndAt()));
            }
        }
        settleSessions(batch);
        batches.flush(batch);
    }

    /** A record the hub deleted: what it became goes, and one it beat may count again. */
    void delete(SyncBatch batch, String externalId) {
        Optional<ExternalRef> found = batch.findRef(externalId);
        if (found.isEmpty()) {
            return;
        }
        ExternalRef ref = found.get();
        switch (ref.getLink()) {
            // A measurement logged by hand that the reading merged with stays: it was the user's own.
            case MERGED -> {}
            // It counted nowhere, but one it beat may count now.
            case OUTRANKED -> vacate(batch, ref);
            case ATTACHED -> exercises.detach(batch, ref);
            case OWN -> {
                switch (ref.getEntityType()) {
                    case SyncIngestService.ACTIVITY_ENTRY -> batch.delete(EntryKind.ACTIVITY, ref.getEntityId());
                    case SyncIngestService.MEASUREMENT -> batch.delete(EntryKind.MEASUREMENT, ref.getEntityId());
                    case SleepRevisionStore.ENTITY_TYPE -> sleep.remove(batch, ref.getEntityId());
                    default -> throw new IllegalStateException("Unknown entity type " + ref.getEntityType());
                }
                // One it beat counts again.
                vacate(batch, ref);
            }
        }
        refs.delete(ref);
        batch.deleted++;
    }

    /** A record that took part in a contest went, so the ones around it are weighed again. */
    private static void vacate(SyncBatch batch, ExternalRef ref) {
        if (SyncIngestService.MEASUREMENT.equals(ref.getEntityType())) {
            batch.readings.vacate(ref.getRecordType(), ref.getRecordStartAt());
            return;
        }
        SessionContest.Kind kind = sessionKind(ref);
        if (kind != null) {
            batch.sessions.vacate(kind, new SessionContest.Span(ref.getRecordStartAt(), ref.getRecordEndAt()));
        }
    }

    /** The kind of session a record is, or null if it isn't one. */
    private static SessionContest.@Nullable Kind sessionKind(ExternalRef ref) {
        for (SessionContest.Kind kind : SessionContest.Kind.values()) {
            if (kind.recordType.equals(ref.getRecordType()) && kind.entityType.equals(ref.getEntityType())) {
                return kind;
            }
        }
        return null;
    }

    /** What sessions become, for {@link SessionContest}. */
    private final class Sessions implements SessionContest.Sessions {
        private final SyncBatch batch;

        Sessions(SyncBatch batch) {
            this.batch = batch;
        }

        @Override
        public void write(
                SessionContest.Kind kind,
                ExternalRef ref,
                @Nullable RefLink before,
                String record,
                Consumer<UUID> then) {
            switch (kind) {
                case EXERCISE -> exercises.write(batch, ref, before, record, then);
                case SLEEP -> sleep.write(batch, ref, before, record, then);
            }
        }

        @Override
        public void remove(SessionContest.Kind kind, ExternalRef ref) {
            switch (kind) {
                case EXERCISE -> batch.delete(EntryKind.ACTIVITY, ref.getEntityId());
                case SLEEP -> sleep.remove(batch, ref.getEntityId());
            }
        }

        @Override
        public boolean takesPart(SessionContest.Kind kind, ExternalRef ref, boolean arriving) {
            return switch (kind) {
                case EXERCISE -> entryReader.deviceEntryLive(batch.userId, ref.getEntityId());
                // An undone night comes back when its record does.
                case SLEEP -> arriving || sleep.present(batch, ref.getEntityId());
            };
        }

        @Override
        public Optional<String> rebuild(SessionContest.Kind kind, ExternalRef ref) {
            return switch (kind) {
                // Its figures are on its entry only in part, so it keeps counting as it is.
                case EXERCISE -> Optional.empty();
                case SLEEP -> sleep.rebuilt(batch.userId, ref);
            };
        }
    }
}
