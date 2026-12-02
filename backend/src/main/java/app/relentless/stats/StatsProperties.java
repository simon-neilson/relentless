package app.relentless.stats;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * What counts as a workout and as a gym day (FR-ACT-05, FR-TRN-29), and which sessions are walks,
 * runs and sport for the movement measures (FR-ACT-06).
 *
 * @param workoutActivityTypes types that make an activity logged in chat a workout
 *     (workouts.count), alongside entries from a logged gym session
 * @param deviceNotWorkoutTypes types of a device's exercise session that aren't workouts, such as
 *     walking. Every other session a device recorded is one, whatever the hub calls it, so a type
 *     the app has never seen still counts
 * @param gymActivityTypes activity types that make a day a gym day (gym.days, FR-TRN-29), alongside
 *     entries from a logged gym session: weights done without Train, such as a watch's strength
 *     workout
 * @param deviceWalkTypes a device's sessions that count toward active minutes though they aren't
 *     workouts: its walks
 * @param runActivityTypes sessions that are runs (runs.*), from a device or logged
 * @param sportActivityTypes sessions that are sport (sport.minutes), from a device or logged
 */
@ConfigurationProperties("relentless.stats")
public record StatsProperties(
        List<String> workoutActivityTypes,
        List<String> deviceNotWorkoutTypes,
        List<String> gymActivityTypes,
        List<String> deviceWalkTypes,
        List<String> runActivityTypes,
        List<String> sportActivityTypes) {

    public StatsProperties {
        workoutActivityTypes = copy(workoutActivityTypes);
        deviceNotWorkoutTypes = copy(deviceNotWorkoutTypes);
        gymActivityTypes = copy(gymActivityTypes);
        deviceWalkTypes = copy(deviceWalkTypes);
        runActivityTypes = copy(runActivityTypes);
        sportActivityTypes = copy(sportActivityTypes);
    }

    private static List<String> copy(List<String> types) {
        return types == null ? List.of() : List.copyOf(types);
    }
}
