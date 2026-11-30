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
 * @param stepsKcal the day's steps as active kcal ({@code activity.kcalPerStepPerKg} × steps ×
 *     bodyweight), or null without steps or a weight
 * @param loggedBeyondWatchKcal the logged activities' kcal less the watch's own figure for each gym
 *     session, which the device total already holds; null when nothing was logged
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
        Double loggedBeyondWatchKcal,
        boolean activeOverridden) {

    public DayInput {
        if (intakeMix == null) {
            intakeMix = ProvenanceMix.NONE;
        }
    }

    /** A day with no steps, and no gym session the watch also measured. */
    public DayInput(
            LocalDate date,
            DayStatus status,
            Double intakeKcal,
            ProvenanceMix intakeMix,
            Double deviceActiveKcal,
            Double loggedActiveKcal) {
        this(date, status, intakeKcal, intakeMix, deviceActiveKcal, loggedActiveKcal, null, loggedActiveKcal, false);
    }

    public static DayInput unlogged(LocalDate date) {
        return new DayInput(date, DayStatus.UNLOGGED, null, ProvenanceMix.NONE, null, null);
    }

    /**
     * The active kcal the energy model uses, or null when the chosen source has none.
     *
     * <p>{@code combined} counts each kind of burn once (FR-DEV-06, §5.4). The device's active
     * calories and the steps both measure moving about, so the larger wins rather than both counting.
     * Logged activities go on top: a gym session, though, only by what the coach's estimate adds to
     * the watch's own figure for it, since the device's total already holds the watch's. With no
     * device figure that day, nothing holds the watch's, so logged activities count in full.
     *
     * <p>{@code highest}, the default, adds nothing up: it's the highest of the device's, the
     * steps' and the logged figure.
     *
     * <p>Whatever the source, the steps are a floor: a day with steps never shows less active burn
     * than they're worth, so the burn and the steps always agree. {@code device}, {@code logged} and
     * {@code deviceWhenAvailable} take the larger of their own figure and the steps'.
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
        if (params.activeKcalSource() != ActiveKcalSource.COMBINED) {
            // The chosen figure, with the steps as a floor so the burn never sits below them.
            return larger(params.activeKcalSource().pick(deviceActiveKcal, loggedActiveKcal), stepsKcal);
        }
        Double moving = larger(deviceActiveKcal, stepsKcal);
        Double logged = deviceActiveKcal != null ? loggedBeyondWatchKcal : loggedActiveKcal;
        if (moving == null && logged == null) {
            return null;
        }
        return (moving == null ? 0 : moving) + (logged == null ? 0 : Math.max(0, logged));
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
