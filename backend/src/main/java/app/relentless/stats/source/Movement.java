package app.relentless.stats.source;

import java.time.Instant;
import java.util.List;

/**
 * What a day's steps burn is worked out from, beyond the steps themselves (§5.4), and the workouts a
 * device recorded on its own.
 *
 * @param distanceKm the distance the devices' day total covered, or null
 * @param floors floors climbed, from the devices' day total, or null
 * @param stepsByHour the day's steps hour by hour from local midnight (24 values), or null
 * @param sessions when gym sessions and device workouts ran: steps taken then count there, not as
 *     steps
 * @param deviceWorkoutsKcal the active kcal of workouts a device recorded on its own, not logged in
 *     the app (a run, a ride, a class), or null when there were none
 */
public record Movement(
        Double distanceKm, Double floors, List<Integer> stepsByHour, List<Window> sessions, Double deviceWorkoutsKcal) {

    public static final Movement NONE = new Movement(null, null, null, List.of(), null);

    public Movement {
        sessions = sessions == null ? List.of() : List.copyOf(sessions);
        stepsByHour = stepsByHour == null ? null : List.copyOf(stepsByHour);
    }

    /** A stretch of time a session or workout ran. */
    public record Window(Instant start, Instant end) {}
}
