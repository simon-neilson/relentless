package app.relentless.training;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

// INTEGRATION(M4): replace with an adapter over logging.EntryService.logBound/updateBound/deleteBound,
// logging an ACTIVITY entry of type gym (duration, active kcal, source DEVICE when kcalSource is WATCH,
// provenance precise/estimated), keyed by the session id so re-finishing replaces it.
/** Stands in for M4's activity entries until they exist: records nothing. See {@link TrainingActivities}. */
@Component
class UnwiredTrainingActivities implements TrainingActivities {

    @Override
    public Optional<UUID> record(UUID userId, SessionActivity activity) {
        return Optional.empty();
    }

    @Override
    public void remove(UUID userId, UUID sessionId, UUID activityEntryId) {}
}
