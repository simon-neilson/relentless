package app.relentless.sync;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.sync.seams.DeviceEntryWriter;
import app.relentless.sync.seams.EntryChanges;
import app.relentless.sync.seams.EntryKind;
import app.relentless.sync.seams.WorkoutSessions;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Disconnecting Health Connect (FR-DEV-08). The phone stops reading; here, where syncing had got to
 * is forgotten, so connecting again reads the history again (and dedupe stops it duplicating
 * anything kept). The user's choice of types is kept.
 *
 * <p>With {@code deleteData}, everything Health Connect brought in goes too: its entries (soft
 * deleted, in a changeset that can be undone), its sleep (also in the history), heart rate, and its
 * figures on workouts. Measurements logged by hand that a reading merged with stay: they were the
 * user's own.
 */
@Service
public class SyncDisconnectService {

    private final ExternalRefRepository refs;
    private final SleepSessionRepository sleeps;
    private final SleepRevisionStore sleepRevisions;
    private final HrDailyRepository heartRateDays;
    private final HrSamples heartRateSamples;
    private final StepsByHourRepository stepsByHour;
    private final HealthSyncStateRepository states;
    private final DeviceEntryWriter entries;
    private final WorkoutSessions workouts;
    private final ChangesetService changesets;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;

    SyncDisconnectService(
            ExternalRefRepository refs,
            SleepSessionRepository sleeps,
            SleepRevisionStore sleepRevisions,
            HrDailyRepository heartRateDays,
            HrSamples heartRateSamples,
            StepsByHourRepository stepsByHour,
            HealthSyncStateRepository states,
            DeviceEntryWriter entries,
            WorkoutSessions workouts,
            ChangesetService changesets,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit) {
        this.refs = refs;
        this.sleeps = sleeps;
        this.sleepRevisions = sleepRevisions;
        this.heartRateDays = heartRateDays;
        this.heartRateSamples = heartRateSamples;
        this.stepsByHour = stepsByHour;
        this.states = states;
        this.entries = entries;
        this.workouts = workouts;
        this.changesets = changesets;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
    }

    @Transactional
    public SyncApi.DisconnectResponse disconnect(UUID userId, boolean deleteData) {
        rowLevelSecurity.bindUser(userId);
        states.findByUserId(userId).forEach(HealthSyncState::reset);
        if (!deleteData) {
            audit.record(userId, AuditActor.USER, AuditAction.HEALTH_CONNECT_DISCONNECTED, null, null);
            return new SyncApi.DisconnectResponse(false, 0);
        }

        List<ExternalRef> all =
                refs.findByUserIdAndSourceOrderByRecordTypeAscRecordStartAtAsc(userId, ExternalRef.HEALTH_CONNECT);
        deleteEntries(userId, all);
        List<SleepSession> sleep = sleeps.findByUserIdOrderByStartAtAsc(userId);
        if (!sleep.isEmpty()) {
            Changeset changeset =
                    changesets.open(userId, ChangeOrigin.SYNC, "Health Connect data deleted: sleep", null, null);
            for (SleepSession session : sleep) {
                changesets.record(
                        changeset,
                        SleepRevisionStore.ENTITY_TYPE,
                        session.getId(),
                        sleepRevisions.state(session),
                        null);
            }
            sleeps.deleteAllInBatch(sleep);
        }
        refs.deleteAllInBatch(all);
        int days = heartRateDays.deleteAllOf(userId);
        heartRateSamples.deleteAll(userId);
        stepsByHour.deleteAllOf(userId);
        audit.record(userId, AuditActor.USER, AuditAction.DEVICE_DATA_DELETED, null, null);
        return new SyncApi.DisconnectResponse(true, all.size() + days);
    }

    /**
     * Deletes what a connected source brought in (FR-SRC-02): its entries, in a changeset that can be
     * undone, and its figures on Train sessions it joined. Its dedupe keys go too.
     *
     * @return how many records it had brought in
     */
    @Transactional
    public int deleteSourceRecords(UUID userId, String source) {
        rowLevelSecurity.bindUser(userId);
        List<ExternalRef> all = refs.findByUserIdAndSourceOrderByRecordTypeAscRecordStartAtAsc(userId, source);
        deleteEntries(userId, all);
        refs.deleteAllInBatch(all);
        return all.size();
    }

    private void deleteEntries(UUID userId, List<ExternalRef> all) {
        // Daily totals of several types share one entry, so each entry is deleted once.
        Set<UUID> activities = new LinkedHashSet<>();
        Set<UUID> measurements = new LinkedHashSet<>();
        for (ExternalRef ref : all) {
            switch (ref.getLink()) {
                case MERGED -> {}
                case ATTACHED -> {
                    // Only a device's record put figures on the Train session; a source's just joined it.
                    if (ExternalRef.HEALTH_CONNECT.equals(ref.getSource())) {
                        workouts.detach(userId, ref.getEntityId(), ref.getExternalId());
                    }
                }
                case OWN -> {
                    switch (ref.getEntityType()) {
                        case SyncIngestService.ACTIVITY_ENTRY -> activities.add(ref.getEntityId());
                        case SyncIngestService.MEASUREMENT -> measurements.add(ref.getEntityId());
                        default -> {} // Health Connect's sleep is deleted by its disconnect
                    }
                }
            }
        }
        List<EntryChanges.Delete> deletes = new ArrayList<>();
        activities.forEach(id -> deletes.add(new EntryChanges.Delete(EntryKind.ACTIVITY, id)));
        measurements.forEach(id -> deletes.add(new EntryChanges.Delete(EntryKind.MEASUREMENT, id)));
        if (!deletes.isEmpty()) {
            entries.apply(userId, new EntryChanges(List.of(), List.of(), deletes));
        }
    }
}
