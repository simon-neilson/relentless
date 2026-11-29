package app.relentless.training;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Test stand-ins for the seams to other milestones: the watch's sessions (M5), bodyweight (M4/M6)
 * and activity entries (M4). Each is per user, so tests running together don't interfere.
 */
@Configuration
class StubTrainingSeams {

    static final Map<UUID, Integer> WATCH_KCAL = new ConcurrentHashMap<>();
    static final Map<UUID, BigDecimal> BODYWEIGHT = new ConcurrentHashMap<>();
    static final List<Recorded> ACTIVITIES = new CopyOnWriteArrayList<>();
    static final List<UUID> REMOVED = new CopyOnWriteArrayList<>();

    record Recorded(UUID userId, TrainingActivities.SessionActivity activity, UUID entryId) {}

    @Bean
    @Primary
    WatchSessions stubWatchSessions() {
        return (UUID userId, Instant start, Instant end) -> Optional.ofNullable(WATCH_KCAL.get(userId));
    }

    @Bean
    @Primary
    Bodyweights stubBodyweights() {
        return (UUID userId, LocalDate date, String source) -> Optional.ofNullable(BODYWEIGHT.get(userId));
    }

    @Bean
    @Primary
    TrainingActivities stubTrainingActivities() {
        return new TrainingActivities() {
            @Override
            public Optional<UUID> record(UUID userId, SessionActivity activity) {
                UUID id = UUID.nameUUIDFromBytes(activity.sessionId().toString().getBytes());
                ACTIVITIES.add(new Recorded(userId, activity, id));
                return Optional.of(id);
            }

            @Override
            public void remove(UUID userId, UUID sessionId, UUID activityEntryId) {
                REMOVED.add(activityEntryId);
            }
        };
    }
}
