package app.relentless.stats.source;

/**
 * A day's sessions as the movement measures count them (FR-ACT-06), from a device or logged. None
 * of them changes the day's burn.
 *
 * @param activeMinutes the minutes of workouts (as {@code workouts.count} counts them, FR-ACT-05),
 *     with a device's walks counted too
 * @param runs sessions of a running type ({@code relentless.stats.run-activity-types})
 * @param runKm the runs' distance, from those that have one
 * @param runMinutes the runs' minutes, from those that have them
 * @param longestRunKm the longest run's distance, or null when no run had one
 * @param pacedKm the distance of the runs with both a distance and a time, for the pace
 * @param pacedMinutes the minutes of the same runs
 * @param sportMinutes the minutes of sessions of a sport type ({@code
 *     relentless.stats.sport-activity-types})
 */
public record Sessions(
        double activeMinutes,
        int runs,
        double runKm,
        double runMinutes,
        Double longestRunKm,
        double pacedKm,
        double pacedMinutes,
        double sportMinutes) {

    /** A day with activity but no session. */
    public static final Sessions NONE = new Sessions(0, 0, 0, 0, null, 0, 0, 0);

    /** The runs' average pace in minutes per km, or null without a run that has a distance and a time. */
    public Double paceMinPerKm() {
        return pacedKm > 0 && pacedMinutes > 0 ? pacedMinutes / pacedKm : null;
    }
}
