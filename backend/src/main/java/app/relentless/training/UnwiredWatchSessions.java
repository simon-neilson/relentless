package app.relentless.training;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Stands in for M5's device data until it exists: no watch sessions. See {@link WatchSessions}. */
@Component
class UnwiredWatchSessions implements WatchSessions {

    @Override
    public Optional<Integer> overlappingActiveKcal(UUID userId, Instant start, Instant end) {
        return Optional.empty();
    }
}
