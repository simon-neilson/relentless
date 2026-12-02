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
 * @param watchKcalInLogged the devices' own kcal for the day's logged gym sessions, or 0
 * @param activeOverridden an override sets the day's active kcal: both figures are that override
 * @param burnSteps the steps that become active kcal: the device's, or the steps set by hand; never
 *     a logged activity's, whose kcal already count. Null when none
 * @param movement distance, floors, steps by hour and session times for the steps burn, the
 *     workouts a device recorded on its own (§5.4), and the day's sessions by type (FR-TRN-39)
 * @param closedByHand the person closed the day themselves, so no food logged means nothing eaten;
 *     a day that closed on its own at the cut-off says nothing about intake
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
        double watchKcalInLogged,
        boolean activeOverridden,
        Double burnSteps,
        Movement movement,
        boolean closedByHand) {

    public DayRecord {
        intakeMix = intakeMix == null ? ProvenanceMix.NONE : intakeMix;
        activityMix = activityMix == null ? ProvenanceMix.NONE : activityMix;
        movement = movement == null ? Movement.NONE : movement;
    }

    /** A day that wasn't closed by hand. */
    public DayRecord(
            LocalDate date,
            DayStatus status,
            int entryCount,
            NutritionTotals nutrition,
            ProvenanceMix intakeMix,
            Double loggedActiveKcal,
            Double deviceActiveKcal,
            ProvenanceMix activityMix,
            Double steps,
            double watchKcalInLogged,
            boolean activeOverridden,
            Double burnSteps,
            Movement movement) {
        this(
                date,
                status,
                entryCount,
                nutrition,
                intakeMix,
                loggedActiveKcal,
                deviceActiveKcal,
                activityMix,
                steps,
                watchKcalInLogged,
                activeOverridden,
                burnSteps,
                movement,
                false);
    }

    /** A day with nothing more known about its movement than its steps. */
    public DayRecord(
            LocalDate date,
            DayStatus status,
            int entryCount,
            NutritionTotals nutrition,
            ProvenanceMix intakeMix,
            Double loggedActiveKcal,
            Double deviceActiveKcal,
            ProvenanceMix activityMix,
            Double steps,
            double watchKcalInLogged,
            boolean activeOverridden,
            Double burnSteps) {
        this(
                date,
                status,
                entryCount,
                nutrition,
                intakeMix,
                loggedActiveKcal,
                deviceActiveKcal,
                activityMix,
                steps,
                watchKcalInLogged,
                activeOverridden,
                burnSteps,
                Movement.NONE);
    }

    /**
     * A day with no override of its active kcal, whose steps all burn, and nothing more known about
     * its movement.
     */
    public DayRecord(
            LocalDate date,
            DayStatus status,
            int entryCount,
            NutritionTotals nutrition,
            ProvenanceMix intakeMix,
            Double loggedActiveKcal,
            Double deviceActiveKcal,
            ProvenanceMix activityMix,
            Double steps) {
        this(
                date,
                status,
                entryCount,
                nutrition,
                intakeMix,
                loggedActiveKcal,
                deviceActiveKcal,
                activityMix,
                steps,
                0,
                false,
                steps);
    }
}
