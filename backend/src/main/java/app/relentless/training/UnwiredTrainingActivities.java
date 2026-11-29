package app.relentless.training;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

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
