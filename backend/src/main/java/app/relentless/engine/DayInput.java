package app.relentless.engine;

import java.time.LocalDate;

/**
 * One day's raw energy inputs, as the energy model reads them. Active calories are the effective
 * values (overrides applied, FR-HIST-04) from each source; {@code activity.activeKcalSource} picks
 * one.
 *
 * @param status the status in effect (see {@link DayRules#effectiveStatus})
 * @param intakeKcal total kcal logged, or null when no food was logged
 * @param intakeMix the intake's kcal by provenance
 * @param deviceActiveKcal active kcal from the device, or null
 * @param loggedActiveKcal active kcal from logged activities, or null
 * @param stepsKcal the day's steps as active kcal, leaving out the steps taken during a gym session
 *     or a device's workout, which count there (§5.4); null without steps or a weight
 * @param deviceWorkoutsKcal the active kcal of workouts a device recorded on its own, not logged in
 *     the app (a run, a ride, a class); their steps are already left out of {@code stepsKcal}. Null
 *     when there were none
 * @param activeOverridden an override sets the day's active kcal, so it's {@code deviceActiveKcal}
 *     and {@code loggedActiveKcal} whatever the source
 */
public record DayInput(
        LocalDate date,
        DayStatus status,
        Double intakeKcal,
        ProvenanceMix intakeMix,
        Double deviceActiveKcal,
        Double loggedActiveKcal,
        Double stepsKcal,
        Double deviceWorkoutsKcal,
        boolean activeOverridden) {

    public DayInput {
        if (intakeMix == null) {
            intakeMix = ProvenanceMix.NONE;
        }
    }

    /** A day with no steps, and no workout a device recorded on its own. */
    public DayInput(
            LocalDate date,
            DayStatus status,
            Double intakeKcal,
            ProvenanceMix intakeMix,
            Double deviceActiveKcal,
            Double loggedActiveKcal) {
        this(date, status, intakeKcal, intakeMix, deviceActiveKcal, loggedActiveKcal, null, null, false);
    }

    public static DayInput unlogged(LocalDate date) {
        return new DayInput(date, DayStatus.UNLOGGED, null, ProvenanceMix.NONE, null, null);
    }

    /**
     * The active kcal the energy model uses, or null when the chosen source has none.
     *
     * <p>{@code added}, the default, adds the day's burns up, each counted once (§5.4): the steps
     * taken outside any session, plus the logged activities (a gym session at the larger of the
     * coach's estimate and what any device measured for it), plus workouts a device recorded on its
     * own. The devices' all-day active calories are a floor: they hold everything the devices saw,
     * so the day never shows less than that, but they're never added on top, since they already
     * include the same steps and workouts.
     *
     * <p>{@code highest} adds nothing up: it's the highest of the device's, the steps' and the
     * logged figure.
     *
     * <p>Whatever the source, the steps are a floor: a day with steps never shows less active burn
     * than they're worth. {@code device}, {@code logged} and {@code deviceWhenAvailable} take the
     * larger of their own figure and the steps'.
     */
    public Double activeKcal(EngineParams params) {
        if (activeOverridden) {
            // The override is the figure, whichever source is chosen.
            return deviceActiveKcal;
        }
        if (params.activeKcalSource() == ActiveKcalSource.HIGHEST) {
            // The highest single figure, never added up: the device's, the steps', or what was logged.
            return larger(larger(deviceActiveKcal, stepsKcal), loggedActiveKcal);
        }
        if (params.activeKcalSource() != ActiveKcalSource.ADDED) {
            // The chosen figure, with the steps as a floor so the burn never sits below them.
            return larger(params.activeKcalSource().pick(deviceActiveKcal, loggedActiveKcal), stepsKcal);
        }
        return larger(addedKcal(), deviceActiveKcal);
    }

    /** Steps outside sessions + logged activities + workouts a device recorded on its own; null if none. */
    public Double addedKcal() {
        if (stepsKcal == null && loggedActiveKcal == null && deviceWorkoutsKcal == null) {
            return null;
        }
        return nz(stepsKcal) + nz(loggedActiveKcal) + nz(deviceWorkoutsKcal);
    }

    private static double nz(Double value) {
        return value == null ? 0 : Math.max(0, value);
    }

    private static Double larger(Double a, Double b) {
        return ActiveKcalSource.larger(a, b);
    }

    /**
     * The day's intake for the energy model: what was logged, or 0 for a day closed with nothing
     * logged (a fasting day). Null for a day that isn't complete and has nothing logged.
     */
    public Double intake() {
        if (intakeKcal != null) {
            return intakeKcal;
        }
        return status.isComplete() ? 0.0 : null;
    }

    /**
     * What this day counts for in coverage, between 0 and 1: zero unless it's complete, otherwise the
     * average provenance weight of its intake (SPEC §5.3).
     */
    public double weight(EngineParams params) {
        if (!status.isComplete()) {
            return 0;
        }
        if (!intakeMix.isEmpty()) {
            return intakeMix.weight(params);
        }
        return status == DayStatus.RECONSTRUCTED ? Provenance.RECONSTRUCTED.weight(params) : 1.0;
    }

    /** The intake's provenance for the provenance mix: the logged mix, or the day's own. */
    public ProvenanceMix dayMix() {
        if (!intakeMix.isEmpty()) {
            return intakeMix.shares();
        }
        return ProvenanceMix.of(status == DayStatus.RECONSTRUCTED ? Provenance.RECONSTRUCTED : Provenance.PRECISE, 1);
    }
}
