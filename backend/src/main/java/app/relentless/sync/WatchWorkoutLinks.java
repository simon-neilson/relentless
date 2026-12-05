package app.relentless.sync;

import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryService;
import app.relentless.sessions.SessionCatalog;
import app.relentless.sessions.SessionRegistryService;
import app.relentless.training.WatchSessions;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Watch exercise sessions for workouts logged in the app (FR-DEV-06, FR-TRN-14).
 *
 * <p>A watch session that synced while its workout was still going became an activity entry of its
 * own. When the workout finishes, it takes the session over: that entry goes, the session's record
 * now points at the workout, and the workout counts the watch's calories. A session that synced
 * after the workout finished was attached then, by the sync itself.
 */
@Component
class WatchWorkoutLinks implements WatchSessions {

    static final String EXERCISE = "exercise";

    private final ExternalRefRepository refs;
    private final EntryService entries;
    private final SessionRegistryService registries;
    private final SessionCatalog catalog;

    WatchWorkoutLinks(
            ExternalRefRepository refs,
            EntryService entries,
            SessionRegistryService registries,
            SessionCatalog catalog) {
        this.refs = refs;
        this.entries = entries;
        this.registries = registries;
        this.catalog = catalog;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Integer> claim(UUID userId, UUID workoutId, Instant start, Instant end) {
        List<ExternalRef> sessions =
                refs.findByUserIdAndRecordTypeAndRecordStartAtBeforeAndRecordEndAtAfter(userId, EXERCISE, end, start);
        // Every device that recorded the session counts, whatever it is (watch, ring, strap, phone):
        // the largest burn any of them measured wins (FR-DEV-06, FR-TRN-14).
        List<ExternalRef> joined = new ArrayList<>();
        for (ExternalRef ref : sessions) {
            if (ref.getLink() == RefLink.ATTACHED && ref.getEntityId().equals(workoutId)) {
                joined.add(ref);
            } else if ((ref.getLink() == RefLink.OWN || ref.getLink() == RefLink.OUTRANKED)
                    && SyncIngestService.ACTIVITY_ENTRY.equals(ref.getEntityType())
                    && OverlapRules.sameSession(start, end, ref.getRecordStartAt(), ref.getRecordEndAt())) {
                take(userId, workoutId, ref);
                joined.add(ref);
            }
        }
        return joined.stream()
                .map(WatchWorkoutLinks::kcal)
                .flatMap(Optional::stream)
                .max(Integer::compare);
    }

    /**
     * The workout takes a device session over: its own entry goes, and its record points at the
     * workout. One that lost to another app's longer session (D74) has no entry of its own, but joins
     * the workout too, so its burn is weighed with the others'.
     */
    private void take(UUID userId, UUID workoutId, ExternalRef ref) {
        if (ref.getLink() == RefLink.OWN && exists(userId, ref.getEntityId())) {
            entries.deleteBound(
                    userId,
                    List.of(ref.getEntityId()),
                    ChangeMeta.of(ChangeOrigin.SYNC).withDescription("Watch session joined to your workout"));
        }
        ref.point(
                SyncIngestService.WORKOUT,
                workoutId,
                RefLink.ATTACHED,
                ref.getVersion(),
                ref.getRecordStartAt(),
                ref.getRecordEndAt(),
                ref.getDataOrigin(),
                ref.getDevice());
        refs.save(ref);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Instant> strengthStart(UUID userId, Instant from, Instant to) {
        return refs
                .findByUserIdAndRecordTypeAndRecordStartAtBeforeAndRecordEndAtAfter(userId, EXERCISE, to, from)
                .stream()
                .filter(ref -> ref.getLink() == RefLink.OWN
                        && SyncIngestService.ACTIVITY_ENTRY.equals(ref.getEntityType())
                        && !ref.getRecordStartAt().isBefore(from))
                .filter(ref -> strength(userId, ref.getEntityId()))
                .map(ExternalRef::getRecordStartAt)
                .min(Instant::compareTo);
    }

    /**
     * Whether a watch session's entry is the same session type as Train's sessions: the type
     * everything recorded in Train so far is, by the person's own types' other words (FR-TRN-39).
     */
    private boolean strength(UUID userId, UUID entryId) {
        try {
            EntriesApi.Entry entry = entries.getBound(userId, entryId);
            if (entry.deleted() || entry.activity() == null || entry.activity().type() == null) {
                return false;
            }
            String trainType = catalog.existing();
            return trainType != null
                    && registries
                            .registry(userId)
                            .resolve(null, entry.activity().type(), true, false)
                            .map(t -> t.key().equals(trainType))
                            .orElse(false);
        } catch (ErrorResponseException e) {
            return false;
        }
    }

    private boolean exists(UUID userId, UUID entryId) {
        try {
            return !entries.getBound(userId, entryId).deleted();
        } catch (ErrorResponseException e) {
            return false;
        }
    }

    private static Optional<Integer> kcal(ExternalRef ref) {
        return Optional.ofNullable(ref.getFullKcal())
                .map(kcal -> kcal.setScale(0, RoundingMode.HALF_UP).intValueExact());
    }
}
