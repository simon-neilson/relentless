package app.relentless.stats.source;

/**
 * What a day's steps burn is worked out from, beyond the steps themselves (§5.4), and the day's
 * workouts.
 *
 * @param distanceKm the distance the devices' day total covered, or null
 * @param floors floors climbed, from the devices' day total, or null
 * @param deviceWorkoutsKcal the burn of workouts a device recorded on its own, not logged in the app
 *     (a run, a ride, a class): each one's total kcal where the device gave it, else its active kcal.
 *     Null when there were none
 * @param loggedWorkoutsKcal the kcal of the day's logged workouts: gym sessions from Train, and
 *     logged activities of a workout type ({@code relentless.stats.workout-activity-types}); null when
 *     there were none. The rest of the logged activity is other activity
 * @param sessions the day's sessions as the movement measures count them (FR-ACT-06), or null on a
 *     day with no activity at all, device or logged
 * @param sessionsKcal the burn of the day's sessions, as {@code workouts.count} counts them: the
 *     logged workouts, and the workouts a device recorded on its own outside the hubs' not-a-workout
 *     list. A walk the watch noticed is everyday movement, so it isn't in it. Null when there were
 *     none (FR-BACK-08, FR-TRN-45)
 */
public record Movement(
        Double distanceKm,
        Double floors,
        Double deviceWorkoutsKcal,
        Double loggedWorkoutsKcal,
        Sessions sessions,
        Double sessionsKcal) {

    public static final Movement NONE = new Movement(null, null, null, null, null, null);

    /** Movement whose device workouts are all sessions. */
    public Movement(
            Double distanceKm, Double floors, Double deviceWorkoutsKcal, Double loggedWorkoutsKcal, Sessions sessions) {
        this(
                distanceKm,
                floors,
                deviceWorkoutsKcal,
                loggedWorkoutsKcal,
                sessions,
                sum(deviceWorkoutsKcal, loggedWorkoutsKcal));
    }

    /** Movement with nothing known about its sessions. */
    public Movement(Double distanceKm, Double floors, Double deviceWorkoutsKcal, Double loggedWorkoutsKcal) {
        this(distanceKm, floors, deviceWorkoutsKcal, loggedWorkoutsKcal, null);
    }

    /** Movement with no logged workouts. */
    public Movement(Double distanceKm, Double floors, Double deviceWorkoutsKcal) {
        this(distanceKm, floors, deviceWorkoutsKcal, null);
    }

    private static Double sum(Double a, Double b) {
        if (a == null) {
            return b;
        }
        return b == null ? a : a + b;
    }
}
