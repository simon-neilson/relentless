package app.relentless.stats.source;

import app.relentless.engine.DayStatus;
import app.relentless.engine.ProvenanceMix;
import java.time.LocalDate;

/**
 * A day's figures from its entries: all of a {@link DayRecord} but the day's status, which moves
 * with the clock and the person's day settings, and is read fresh every time. What {@link
 * DaySummaries} keeps for each day. See {@link DayRecord} for what each figure is.
 */
record DayContent(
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

    /**
     * A day with no food, activity or override: what a day the person opened or closed with nothing
     * logged reads as.
     */
    static final DayContent EMPTY = new DayContent(
            0, null, ProvenanceMix.NONE, null, null, ProvenanceMix.NONE, null, 0.0, false, null, Movement.NONE);

    DayContent {
        intakeMix = intakeMix == null ? ProvenanceMix.NONE : intakeMix;
        activityMix = activityMix == null ? ProvenanceMix.NONE : activityMix;
        movement = movement == null ? Movement.NONE : movement;
    }

    DayRecord record(LocalDate date, DayStatus status, boolean closedByHand) {
        return new DayRecord(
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
                closedByHand);
    }
}
