package app.relentless.sync;

import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntryService;
import app.relentless.training.WatchSessions;
import java.math.RoundingMode;
import java.time.Instant;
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

    WatchWorkoutLinks(ExternalRefRepository refs, EntryService entries) {
        this.refs = refs;
        this.entries = entries;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Integer> claim(UUID userId, UUID workoutId, Instant start, Instant end) {
        List<ExternalRef> sessions =
                refs.findByUserIdAndRecordTypeAndRecordStartAtBeforeAndRecordEndAtAfter(userId, EXERCISE, end, start);
        Optional<ExternalRef> attached = sessions.stream()
                .filter(ref ->
                        ref.getLink() == RefLink.ATTACHED && ref.getEntityId().equals(workoutId))
                .findFirst();
        if (attached.isPresent()) {
            return kcal(attached.get());
        }
        Optional<ExternalRef> own = sessions.stream()
                .filter(ref -> ref.getLink() == RefLink.OWN
                        && SyncIngestService.ACTIVITY_ENTRY.equals(ref.getEntityType())
                        && OverlapRules.sameSession(start, end, ref.getRecordStartAt(), ref.getRecordEndAt()))
                .findFirst();
        if (own.isEmpty()) {
            return Optional.empty();
        }
        ExternalRef ref = own.get();
        if (exists(userId, ref.getEntityId())) {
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
        return kcal(ref);
    }

    private boolean exists(UUID userId, UUID entryId) {
        try {
            return !entries.getBound(userId, entryId).deleted();
        } catch (ErrorResponseException e) {
            return false;
        }
    }

    private static Optional<Integer> kcal(ExternalRef ref) {
        return Optional.ofNullable(ref.getActiveKcal())
                .map(kcal -> kcal.setScale(0, RoundingMode.HALF_UP).intValueExact());
    }
}
