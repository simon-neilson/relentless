package app.relentless.stats.source;

import app.relentless.engine.DayStatus;
import app.relentless.engine.ProvenanceMix;
import java.time.LocalDate;

/**
 * One day's logged facts, as the stats service reads them from the entries model (M4). Every value
 * is the effective one: overrides applied, excluded readings left out (FR-HIST-04).
 *
 * @param status the status in effect, or null when the source doesn't know it; the engine then works
 *     it out from the cut-off hour (see {@link app.relentless.engine.DayRules})
 * @param entryCount food and activity entries on the day
 * @param nutrition totals of the day's food and drink, or null when none was logged
 * @param intakeMix the intake's kcal by provenance
 * @param loggedActiveKcal active kcal from logged activities, or null
 * @param deviceActiveKcal active kcal from the device, or null
 * @param activityMix the active kcal by provenance
 * @param steps effective steps, or null
 * @param workouts workouts and gym sessions on the day
 */
public record DayRecord(
        LocalDate date,
        DayStatus status,
        int entryCount,
        NutritionTotals nutrition,
        ProvenanceMix intakeMix,
        Double loggedActiveKcal,
        Double deviceActiveKcal,
        ProvenanceMix activityMix,
        Double steps,
        int workouts) {

    public DayRecord {
        intakeMix = intakeMix == null ? ProvenanceMix.NONE : intakeMix;
        activityMix = activityMix == null ? ProvenanceMix.NONE : activityMix;
    }
}
