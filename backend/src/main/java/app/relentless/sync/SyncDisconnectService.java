package app.relentless.sync;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.sync.seams.DeviceEntryWriter;
import app.relentless.sync.seams.EntryKind;
import app.relentless.sync.seams.SyncChangesets;
import app.relentless.sync.seams.WorkoutSessions;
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
 * <p>With {@code deleteData}, everything Health Connect brought in goes too: its entries, sleep and
 * heart rate, and its figures on workouts. Measurements logged by hand that a reading merged with
 * stay: they were the user's own.
 */
@Service
public class SyncDisconnectService {

    private final ExternalRefRepository refs;
    private final SleepSessionRepository sleeps;
    private final HrDailyRepository heartRateDays;
    private final HrSamples heartRateSamples;
    private final HealthSyncStateRepository states;
    private final DeviceEntryWriter entries;
    private final WorkoutSessions workouts;
    private final SyncChangesets changesets;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;

    SyncDisconnectService(
            ExternalRefRepository refs,
            SleepSessionRepository sleeps,
            HrDailyRepository heartRateDays,
            HrSamples heartRateSamples,
            HealthSyncStateRepository states,
            DeviceEntryWriter entries,
            WorkoutSessions workouts,
            SyncChangesets changesets,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit) {
        this.refs = refs;
        this.sleeps = sleeps;
        this.heartRateDays = heartRateDays;
        this.heartRateSamples = heartRateSamples;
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

        List<ExternalRef> all = refs.findByUserIdOrderByRecordTypeAscRecordStartAtAsc(userId);
        UUID changeset = all.isEmpty() ? null : changesets.open(userId, "Health Connect data deleted");
        // Daily totals of several types share one entry, so each entry is deleted once.
        Set<UUID> activities = new LinkedHashSet<>();
        Set<UUID> measurements = new LinkedHashSet<>();
        for (ExternalRef ref : all) {
            switch (ref.getLink()) {
                case MERGED -> {}
                case ATTACHED -> workouts.detach(userId, ref.getEntityId(), ref.getExternalId());
                case OWN -> {
                    switch (ref.getEntityType()) {
                        case "activity_entry" -> activities.add(ref.getEntityId());
                        case "measurement" -> measurements.add(ref.getEntityId());
                        default -> {} // sleep sessions go below, all at once
                    }
                }
            }
        }
        activities.forEach(id -> entries.delete(userId, changeset, EntryKind.ACTIVITY, id));
        measurements.forEach(id -> entries.delete(userId, changeset, EntryKind.MEASUREMENT, id));
        refs.deleteAllInBatch(all);
        sleeps.deleteAllOf(userId);
        int days = heartRateDays.deleteAllOf(userId);
        heartRateSamples.deleteAll(userId);
        audit.record(userId, AuditActor.USER, AuditAction.DEVICE_DATA_DELETED, null, null);
        return new SyncApi.DisconnectResponse(true, all.size() + days);
    }
}
