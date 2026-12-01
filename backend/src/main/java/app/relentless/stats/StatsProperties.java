package app.relentless.stats;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param workoutActivityTypes activity types that count as a workout (workouts.count), alongside
 *     entries from a logged gym session
 * @param gymActivityTypes activity types that make a day a gym day (gym.days, FR-TRN-29), alongside
 *     entries from a logged gym session: weights done without Train, such as a watch's strength
 *     workout
 */
@ConfigurationProperties("relentless.stats")
public record StatsProperties(List<String> workoutActivityTypes, List<String> gymActivityTypes) {

    public StatsProperties {
        workoutActivityTypes = workoutActivityTypes == null ? List.of() : List.copyOf(workoutActivityTypes);
        gymActivityTypes = gymActivityTypes == null ? List.of() : List.copyOf(gymActivityTypes);
    }
}
