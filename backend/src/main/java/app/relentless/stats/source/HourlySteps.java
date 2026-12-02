package app.relentless.stats.source;

import java.time.LocalDate;
import java.util.List;

/**
 * A day's steps hour by hour from the devices (§4.14), with when the person was up where a device
 * recorded their sleep, for the active hours and the longest spell without movement (FR-ACT-06).
 *
 * @param steps 24 totals from local midnight
 * @param wakeHour the first waking hour: the hour the night's sleep ended in, or the next one when
 *     it ended in the second half of it. Null when no sleep that ended that day was recorded
 * @param bedHour the hour after the last waking hour, from the start of the next night's sleep in
 *     the same way: 24 when it started after midnight. Null when none was recorded
 */
public record HourlySteps(LocalDate date, List<Double> steps, Integer wakeHour, Integer bedHour) {

    public HourlySteps {
        steps = List.copyOf(steps);
    }
}
