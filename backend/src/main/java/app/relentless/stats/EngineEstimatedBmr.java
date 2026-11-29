package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.DayResult;
import app.relentless.engine.Timeline;
import app.relentless.sync.seams.EstimatedBmr;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The engine's smoothed Estimated BMR (SPEC §5.3), for working out device active calories on days
 * with no BMR record (FR-DEV-06).
 *
 * <p>Device active calories feed the energy balance that the estimate comes from, so a day's own
 * estimate would depend on itself. The estimate used is the latest one from the days before.
 *
 * <p>A sync batch asks for many days, so the engine's timeline is worked out once per transaction.
 */
@Component
class EngineEstimatedBmr implements EstimatedBmr {

    private static final Object CACHE = new Object();

    private final SnapshotLoader snapshots;

    EngineEstimatedBmr(SnapshotLoader snapshots) {
        this.snapshots = snapshots;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public OptionalDouble kcalPerDay(UUID userId, LocalDate date) {
        Map.Entry<LocalDate, DayResult> before = timeline(userId).days().lowerEntry(date);
        while (before != null) {
            BmrPoint bmr = before.getValue().bmr();
            if (bmr != null && bmr.estimate() != null) {
                return OptionalDouble.of(bmr.estimate());
            }
            before = timeline(userId).days().lowerEntry(before.getKey());
        }
        return OptionalDouble.empty();
    }

    @SuppressWarnings("unchecked")
    private Timeline timeline(UUID userId) {
        Map<UUID, Timeline> cache = (Map<UUID, Timeline>) TransactionSynchronizationManager.getResource(CACHE);
        if (cache == null) {
            cache = new HashMap<>();
            TransactionSynchronizationManager.bindResource(CACHE, cache);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    TransactionSynchronizationManager.unbindResourceIfPossible(CACHE);
                }
            });
        }
        return cache.computeIfAbsent(userId, id -> snapshots.load(id).timeline());
    }
}
