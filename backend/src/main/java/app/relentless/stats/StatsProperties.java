package app.relentless.stats;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param workoutActivityTypes activity types that count as a workout (workouts.count), alongside
 *     entries from a logged gym session
 */
@ConfigurationProperties("relentless.stats")
public record StatsProperties(List<String> workoutActivityTypes) {

    public StatsProperties {
        workoutActivityTypes = workoutActivityTypes == null ? List.of() : List.copyOf(workoutActivityTypes);
    }
}
