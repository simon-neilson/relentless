package app.relentless.stats;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * What counts as a workout and as a gym day (FR-ACT-05, FR-TRN-29).
 *
 * @param workoutActivityTypes types that make an activity logged in chat a workout
 *     (workouts.count), alongside entries from a logged gym session
 * @param deviceNotWorkoutTypes types of a device's exercise session that aren't workouts, such as
 *     walking. Every other session a device recorded is one, whatever the hub calls it, so a type
 *     the app has never seen still counts
 * @param gymActivityTypes activity types that make a day a gym day (gym.days, FR-TRN-29), alongside
 *     entries from a logged gym session: weights done without Train, such as a watch's strength
 *     workout
 */
@ConfigurationProperties("relentless.stats")
public record StatsProperties(
        List<String> workoutActivityTypes, List<String> deviceNotWorkoutTypes, List<String> gymActivityTypes) {

    public StatsProperties {
        workoutActivityTypes = workoutActivityTypes == null ? List.of() : List.copyOf(workoutActivityTypes);
        deviceNotWorkoutTypes = deviceNotWorkoutTypes == null ? List.of() : List.copyOf(deviceNotWorkoutTypes);
        gymActivityTypes = gymActivityTypes == null ? List.of() : List.copyOf(gymActivityTypes);
    }
}
