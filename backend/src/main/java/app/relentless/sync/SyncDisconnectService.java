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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Disconnecting a hub, Health Connect or Apple Health (FR-DEV-08, FR-DEV-12). The phone stops
 * reading; here, where that hub's syncing had got to is forgotten, so connecting again reads the
 * history again (and dedupe stops it duplicating anything kept). The user's choice of types is kept,
 * and the other hub is left as it is.
 *
 * <p>With {@code deleteData}, everything the hub brought in goes too: its entries (soft deleted, in a
 * changeset that can be undone), its sleep (also in the history), and its figures on workouts. A day
 * both hubs sent keeps its entry with the other hub's figures. Heart rate and hourly steps are kept
 * per person, not per hub, so they go only when no other hub is in use. Measurements logged by hand
 * that a reading merged with stay: they were the user's own. The other hub's readings that lost to
 * this hub's count again.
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
    private final DeviceDays deviceDays;
    private final DeviceDayHubRepository hubDays;
    private final DeviceEntryWriter entries;
    private final ReadingContest readingContest;
    private final RecordContests contests;
    private final WorkoutSessions workouts;
    private final ChangesetService changesets;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final JsonMapper json;

    SyncDisconnectService(
            ExternalRefRepository refs,
            SleepSessionRepository sleeps,
            SleepRevisionStore sleepRevisions,
            HrDailyRepository heartRateDays,
            HrSamples heartRateSamples,
            StepsByHourRepository stepsByHour,
            HealthSyncStateRepository states,
            DeviceDays deviceDays,
            DeviceDayHubRepository hubDays,
            DeviceEntryWriter entries,
            ReadingContest readingContest,
            RecordContests contests,
            WorkoutSessions workouts,
            ChangesetService changesets,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            JsonMapper json) {
        this.refs = refs;
        this.sleeps = sleeps;
        this.sleepRevisions = sleepRevisions;
        this.heartRateDays = heartRateDays;
        this.heartRateSamples = heartRateSamples;
        this.stepsByHour = stepsByHour;
        this.states = states;
        this.deviceDays = deviceDays;
        this.hubDays = hubDays;
        this.entries = entries;
        this.readingContest = readingContest;
        this.contests = contests;
        this.workouts = workouts;
        this.changesets = changesets;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.json = json;
    }

    @Transactional
    public SyncApi.DisconnectResponse disconnect(UUID userId, Hub hub, boolean deleteData) {
        rowLevelSecurity.bindUser(userId);
        List<HealthSyncState> all = states.findByUserId(userId);
        all.stream().filter(state -> hub.id().equals(state.getHub())).forEach(HealthSyncState::reset);
        if (!deleteData) {
            audit.record(
                    userId,
                    AuditActor.USER,
                    hub == Hub.APPLE_HEALTH
                            ? AuditAction.APPLE_HEALTH_DISCONNECTED
                            : AuditAction.HEALTH_CONNECT_DISCONNECTED,
                    null,
                    null);
            return new SyncApi.DisconnectResponse(false, 0);
        }

        List<ExternalRef> own = refs.findByUserIdAndSourceOrderByRecordTypeAscRecordStartAtAsc(userId, hub.id());
        boolean otherHubInUse =
                all.stream().anyMatch(state -> !hub.id().equals(state.getHub()) && state.getLastSyncedAt() != null)
                        || refs.findByUserIdOrderByRecordTypeAscRecordStartAtAsc(userId).stream()
                                .anyMatch(ref -> !hub.id().equals(ref.getSource())
                                        && Hub.ofId(ref.getSource()).isPresent());
        Set<UUID> kept = keepSharedDays(userId, hub, own, otherHubInUse);
        deleteEntries(userId, own, kept, hub);
        List<SleepSession> sleep = sleeps.findByUserIdAndSourceOrderByStartAtAsc(userId, hub.id());
        if (!sleep.isEmpty()) {
            Changeset changeset =
                    changesets.open(userId, ChangeOrigin.SYNC, hub.label() + " data deleted: sleep", null, null);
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
        refs.deleteAllInBatch(own);
        settleReadings(userId, hub, own);
        contests.settleSessionsAfterDisconnect(userId, hub, own);
        hubDays.deleteAllInBatch(hubDays.findByUserIdAndHub(userId, hub.id()));
        int days = 0;
        if (!otherHubInUse) {
            days = heartRateDays.deleteAllOf(userId);
            heartRateSamples.deleteAll(userId);
            stepsByHour.deleteAllOf(userId);
        }
        audit.record(userId, AuditActor.USER, AuditAction.DEVICE_DATA_DELETED, "hub", hub.id());
        return new SyncApi.DisconnectResponse(true, own.size() + days);
    }

    /**
     * The days the other hub sent too keep their entry, worked out again from the other hub's figures
     * alone (FR-DEV-12), and their hourly steps follow. The days only this hub sent lose their hours.
     *
     * @return the entries kept
     */
    private Set<UUID> keepSharedDays(UUID userId, Hub hub, List<ExternalRef> own, boolean otherHubInUse) {
        Set<LocalDate> dates = new TreeSet<>();
        for (ExternalRef ref : own) {
            if (ref.getLink() == RefLink.OWN
                    && SyncIngestService.ACTIVITY_ENTRY.equals(ref.getEntityType())
                    && DeviceDays.KEYS.contains(ref.getRecordType())) {
                dates.add(DeviceDays.dateOf(ref.getExternalId()));
            }
        }
        Set<UUID> kept = new LinkedHashSet<>();
        List<EntryChanges.Update> updates = new ArrayList<>();
        for (LocalDate date : dates) {
            Map<Hub, Map<String, ExternalRef>> refsByHub = deviceDays.refs(userId, date);
            List<HubDay> others = deviceDays.others(userId, date, hub, refsByHub);
            Optional<UUID> entryId = DeviceDays.entryId(refsByHub);
            Optional<StepsByHour> hours = stepsByHour.findByUserIdAndDate(userId, date);
            if (others.isEmpty() || entryId.isEmpty()) {
                if (otherHubInUse) {
                    hours.ifPresent(stepsByHour::delete);
                }
                continue;
            }
            HubDay rest = HubDay.combine(others);
            updates.add(new EntryChanges.Update(entryId.get(), rest.asEntry(date)));
            kept.add(entryId.get());
            if (rest.steps() == null || rest.stepsByHour() == null) {
                hours.ifPresent(stepsByHour::delete);
            } else {
                StepsByHour row = hours.orElseGet(() -> new StepsByHour(userId, date));
                row.setHours(json.writeValueAsString(rest.stepsByHour()));
                stepsByHour.save(row);
            }
        }
        if (!updates.isEmpty()) {
            entries.apply(userId, new EntryChanges(List.of(), updates, List.of()), hub);
        }
        return kept;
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
        // Its records are deletes only; the hub names the changeset as it always has.
        deleteEntries(userId, all, Set.of(), Hub.HEALTH_CONNECT);
        refs.deleteAllInBatch(all);
        return all.size();
    }

    /**
     * The other hub's readings that lost to this hub's are weighed again without them (FR-DEV-06,
     * D74), so the next best counts.
     */
    private void settleReadings(UUID userId, Hub hub, List<ExternalRef> own) {
        ReadingContest.Round round = new ReadingContest.Round();
        for (ExternalRef ref : own) {
            if (SyncIngestService.MEASUREMENT.equals(ref.getEntityType())
                    && (ref.getLink() == RefLink.OWN || ref.getLink() == RefLink.OUTRANKED)) {
                round.vacate(ref.getRecordType(), ref.getRecordStartAt());
            }
        }
        if (round.isEmpty()) {
            return;
        }
        PendingEntries pending = new PendingEntries();
        readingContest.settle(userId, round, pending);
        pending.apply(entries, userId, hub);
    }

    private void deleteEntries(UUID userId, List<ExternalRef> all, Set<UUID> kept, Hub hub) {
        // Daily totals of several types share one entry, so each entry is deleted once.
        Set<UUID> activities = new LinkedHashSet<>();
        Set<UUID> measurements = new LinkedHashSet<>();
        for (ExternalRef ref : all) {
            switch (ref.getLink()) {
                // An outranked reading has no entry; another app's has.
                case MERGED, OUTRANKED -> {}
                case ATTACHED -> {
                    // Only a device's record put figures on the Train session; a source's just joined it.
                    if (Hub.ofId(ref.getSource()).isPresent()) {
                        workouts.detach(userId, ref.getEntityId(), ref.getExternalId());
                    }
                }
                case OWN -> {
                    switch (ref.getEntityType()) {
                        case SyncIngestService.ACTIVITY_ENTRY -> activities.add(ref.getEntityId());
                        case SyncIngestService.MEASUREMENT -> measurements.add(ref.getEntityId());
                        default -> {} // A hub's sleep is deleted by its disconnect
                    }
                }
            }
        }
        List<EntryChanges.Delete> deletes = new ArrayList<>();
        activities.removeAll(kept);
        activities.forEach(id -> deletes.add(new EntryChanges.Delete(EntryKind.ACTIVITY, id)));
        measurements.forEach(id -> deletes.add(new EntryChanges.Delete(EntryKind.MEASUREMENT, id)));
        if (!deletes.isEmpty()) {
            entries.apply(userId, new EntryChanges(List.of(), List.of(), deletes), hub);
        }
    }
}
