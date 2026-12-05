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
 * @param stepsKcal all the day's steps as active kcal, whenever they were taken (§5.4); null without
 *     steps or a weight
 * @param deviceWorkoutsKcal the burn of workouts a device recorded on its own, not logged in the app
 *     (a run, a ride, a class), at their full figure; null when there were none
 * @param activeOverridden an override sets the day's active kcal, so it's {@code deviceActiveKcal}
 *     and {@code loggedActiveKcal} whatever the source
 * @param closedByHand the person closed the day themselves ("done for today"), so a day with no
 *     food logged was a day they ate nothing. A day that closed on its own at the cut-off says
 *     nothing about what was eaten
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
        boolean activeOverridden,
        boolean closedByHand) {

    public DayInput {
        if (intakeMix == null) {
            intakeMix = ProvenanceMix.NONE;
        }
    }

    /** A day that wasn't closed by hand. */
    public DayInput(
            LocalDate date,
            DayStatus status,
            Double intakeKcal,
            ProvenanceMix intakeMix,
            Double deviceActiveKcal,
            Double loggedActiveKcal,
            Double stepsKcal,
            Double deviceWorkoutsKcal,
            boolean activeOverridden) {
        this(
                date,
                status,
                intakeKcal,
                intakeMix,
                deviceActiveKcal,
                loggedActiveKcal,
                stepsKcal,
                deviceWorkoutsKcal,
                activeOverridden,
                false);
    }

    /** A day with no steps, and no workout a device recorded on its own. */
    public DayInput(
            LocalDate date,
            DayStatus status,
            Double intakeKcal,
            ProvenanceMix intakeMix,
            Double deviceActiveKcal,
            Double loggedActiveKcal) {
        this(date, status, intakeKcal, intakeMix, deviceActiveKcal, loggedActiveKcal, null, null, false, false);
    }

    /** A day the person closed by hand with no food logged: a day they ate nothing. */
    public static DayInput fasting(LocalDate date, Double deviceActiveKcal) {
        return new DayInput(
                date, DayStatus.CLOSED, null, ProvenanceMix.NONE, deviceActiveKcal, null, null, null, false, true);
    }

    public static DayInput unlogged(LocalDate date) {
        return new DayInput(date, DayStatus.UNLOGGED, null, ProvenanceMix.NONE, null, null);
    }

    /**
     * The active kcal the energy model uses, or null when the chosen source has none.
     *
     * <p>{@code added}, the default, adds the day's burns up (§5.4): all the day's steps, plus the
     * logged activities (a gym session at its full burn, the larger of the coach's total and what
     * any device measured for it), plus workouts a device recorded on its own, at theirs. Steps
     * taken during a workout, and the resting burn over a workout's minutes, are counted in both
     * places: that overlap is accepted (1 Dec 2026). The devices' all-day active calories are a
     * floor: the day never shows less than that, but they're never added on top.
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

    /** Steps + logged activities + workouts a device recorded on its own; null if none. */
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
     * The day's intake for the energy model: what was logged, or 0 for a day the person closed by
     * hand with nothing logged (a fasting day). Null for any other day with no food logged, however it
     * closed: a day with only a watch's steps and burn, which closed on its own at the cut-off, says
     * nothing about what was eaten, so it's never read as 0 (SPEC §5.1, §5.5).
     */
    public Double intake() {
        if (intakeKcal != null) {
            return intakeKcal;
        }
        return status.isComplete() && closedByHand ? 0.0 : null;
    }

    /** Whether the day's intake is known and complete, so it counts in the energy model. */
    public boolean intakeComplete() {
        return status.isComplete() && intake() != null;
    }

    /**
     * What this day counts for in coverage, between 0 and 1: zero unless its intake is complete,
     * otherwise the average provenance weight of its intake (SPEC §5.3).
     */
    public double weight(EngineParams params) {
        if (!intakeComplete()) {
            return 0;
        }
        if (!intakeMix.isEmpty()) {
            return intakeMix.weight(params);
        }
        return status == DayStatus.RECONSTRUCTED ? Provenance.RECONSTRUCTED.weight(params) : 1.0;
    }

    /**
     * What this day counts for as evidence of resting burn, between 0 and 1: zero unless its intake
     * is complete, otherwise the share of its intake that was logged at the time, at each provenance's
     * weight. Intake filled in later counts nothing: a backfilled estimate is worked out from the
     * resting burn itself (FR-BACK-08), so it can't be evidence for it.
     */
    public double evidenceWeight(EngineParams params) {
        if (!intakeComplete()) {
            return 0;
        }
        if (!intakeMix.isEmpty()) {
            return (intakeMix.precise() + intakeMix.estimated() * Provenance.ESTIMATED.weight(params))
                    / intakeMix.total();
        }
        return status == DayStatus.RECONSTRUCTED ? 0 : 1.0;
    }

    /** The intake's provenance for the provenance mix: the logged mix, or the day's own. */
    public ProvenanceMix dayMix() {
        if (!intakeMix.isEmpty()) {
            return intakeMix.shares();
        }
        return ProvenanceMix.of(status == DayStatus.RECONSTRUCTED ? Provenance.RECONSTRUCTED : Provenance.PRECISE, 1);
    }
}
