package app.relentless.sync;

import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.user.ProfileService;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Opens a sync batch for a user and hub, and finishes it: its entries written, where each type got to. */
@Component
class SyncBatches {

    private final HealthConnectTypes types;
    private final ExternalRefRepository refs;
    private final HealthSyncStateRepository states;
    private final LoggedEntries entries;
    private final ConsentService consents;
    private final ProfileService profiles;
    private final Clock clock;
    private final JdbcTemplate jdbc;

    SyncBatches(
            HealthConnectTypes types,
            ExternalRefRepository refs,
            HealthSyncStateRepository states,
            LoggedEntries entries,
            ConsentService consents,
            ProfileService profiles,
            Clock clock,
            JdbcTemplate jdbc) {
        this.types = types;
        this.refs = refs;
        this.states = states;
        this.entries = entries;
        this.consents = consents;
        this.profiles = profiles;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    /** A batch for what a hub sent, once the user has agreed to storing their health information. */
    SyncBatch open(UUID userId, Hub hub) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw SyncBatch.problem(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
        waitForOtherBatches(userId);
        return new SyncBatch(
                userId,
                hub,
                ZoneId.of(profiles.get(userId).timezone()),
                SyncStatusService.enabledKeys(types, hub, states.findByUserIdAndHub(userId, hub.id())),
                clock.instant(),
                types,
                refs);
    }

    /**
     * Holds the user's other sync batches off until this one's transaction ends. Two at once (a background
     * sync and one on opening the app, or a retry after a timeout while the first still runs) would both
     * insert the same new records and the second would fail on a unique key. One after the other, the
     * second finds the first's records and leaves them as they are.
     */
    private void waitForOtherBatches(UUID userId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {}, "health-sync:" + userId);
    }

    /** A batch for what a hub's disconnect does to the other hub's records: no types switched on. */
    SyncBatch afterDisconnect(UUID userId, Hub hub) {
        return new SyncBatch(
                userId, hub, ZoneId.of(profiles.get(userId).timezone()), Set.of(), clock.instant(), types, refs);
    }

    /** Writes the batch's entry changes, together, as a few changesets with origin sync. */
    void flush(SyncBatch batch) {
        batch.pending.apply(entries, batch.userId, batch.hub);
    }

    /** Writes the batch, then where each type it reports on got to. */
    void finish(SyncBatch batch, List<SyncApi.TypeReport> reports) {
        flush(batch);
        report(batch, reports);
        refs.flush();
    }

    private void report(SyncBatch batch, List<SyncApi.TypeReport> reports) {
        Map<String, HealthSyncState> byType = states.findByUserIdAndHub(batch.userId, batch.hub.id()).stream()
                .collect(Collectors.toMap(HealthSyncState::getRecordType, state -> state));
        for (SyncApi.TypeReport report : reports) {
            if (types.find(report.recordType()).isEmpty()) {
                continue;
            }
            HealthSyncState state = byType.computeIfAbsent(
                    report.recordType(), key -> new HealthSyncState(batch.userId, batch.hub, key));
            if (report.error() != null) {
                state.failed(batch.now, report.error());
            } else {
                state.synced(batch.now, report.changeToken());
            }
            states.save(state);
        }
    }
}
