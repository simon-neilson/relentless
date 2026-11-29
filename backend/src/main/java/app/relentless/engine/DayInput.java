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
 */
public record DayInput(
        LocalDate date,
        DayStatus status,
        Double intakeKcal,
        ProvenanceMix intakeMix,
        Double deviceActiveKcal,
        Double loggedActiveKcal) {

    public DayInput {
        if (intakeMix == null) {
            intakeMix = ProvenanceMix.NONE;
        }
    }

    public static DayInput unlogged(LocalDate date) {
        return new DayInput(date, DayStatus.UNLOGGED, null, ProvenanceMix.NONE, null, null);
    }

    /** The active kcal the energy model uses, or null when the chosen source has none. */
    public Double activeKcal(EngineParams params) {
        return params.activeKcalSource().pick(deviceActiveKcal, loggedActiveKcal);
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
