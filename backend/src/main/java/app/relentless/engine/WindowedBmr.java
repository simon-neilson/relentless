package app.relentless.engine;

import app.relentless.engine.BmrPoint.Gap;
import app.relentless.engine.BmrPoint.Plausibility;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * The default Estimated BMR method, {@code windowed} (SPEC §5.3). For a window of N = {@code
 * bmr.windowDays} days ending on day d, using complete days only:
 *
 * <pre>
 * coverage = Σ w(day) ÷ N
 * Ī, Ā     = weighted mean intake and active kcal over those days
 * ΔT       = trend(d) − trend(d − N)
 * B_obs    = Ī − Ā − ρ · ΔT ÷ N                     ρ = bmr.kcalPerKg
 * B_used   = B_obs held to prior × [bmr.bandLow, bmr.bandHigh]   when bmr.holdToBand
 * λ        = min(1, coverage ÷ bmr.minCoverage)
 * B_raw    = λ · B_used + (1 − λ) · prior
 * B(d)     = B(d−1) + β · (B_raw − B(d−1))           β = bmr.smoothingBeta
 * </pre>
 *
 * These refinements keep it honest when data is thin or odd:
 *
 * <ul>
 *   <li>If weigh-ins start inside the window, ΔT is measured from the first trend there and divided
 *       by the days it actually covers.
 *   <li>With no weigh-in inside the window the weight change can't be seen (the trend is just being
 *       held), so nothing is observed and the raw value is the prior.
 *   <li>Smoothing starts from the prior, so an unlogged day before the data changes nothing.
 *   <li>An observed value outside the plausible band is held to its edge before it's blended in: a
 *       week of water, a new scale or a gap in logging can say a resting burn of 40 kcal, and the
 *       estimate shouldn't chase it. The day is flagged, and the estimate itself is never clamped.
 *   <li>If the weight's definition changed inside the window (FR-MEAS-05), the trend starts again
 *       there, so ΔT is measured from the change.
 * </ul>
 */
public final class WindowedBmr implements BmrMethod {

    public static final String NAME = "windowed";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public NavigableMap<LocalDate, BmrPoint> estimate(BmrInputs inputs, EngineParams params) {
        NavigableMap<LocalDate, BmrPoint> points = new TreeMap<>();
        Double previous = null;
        boolean first = true;
        for (LocalDate day = inputs.from(); !day.isAfter(inputs.to()); day = day.plusDays(1)) {
            Prior prior = Prior.on(day, inputs.priorWeight(day), inputs.profile(), params);
            if (first) {
                previous = prior == null ? null : prior.kcal();
                first = false;
            }
            BmrPoint point = pointOn(day, prior, previous, inputs, params);
            points.put(day, point);
            previous = point.estimate();
        }
        return points;
    }

    private static BmrPoint pointOn(
            LocalDate day, Prior prior, Double previous, BmrInputs inputs, EngineParams params) {
        int n = params.bmrWindowDays();
        LocalDate windowFrom = day.minusDays(n - 1L);

        double weightSum = 0;
        double intakeSum = 0;
        double activeSum = 0;
        int daysUsed = 0;
        ProvenanceMix mix = ProvenanceMix.NONE;
        for (Map.Entry<LocalDate, DayInput> entry :
                inputs.days().subMap(windowFrom, true, day, true).entrySet()) {
            DayInput input = entry.getValue();
            double w = input.weight(params);
            if (w <= 0) {
                continue;
            }
            Double active = input.activeKcal(params);
            weightSum += w;
            intakeSum += w * input.intake();
            activeSum += w * (active == null ? 0 : active);
            daysUsed++;
            mix = mix.plus(input.dayMix());
        }
        double coverage = Math.min(1, weightSum / n);
        Double meanIntake = weightSum > 0 ? intakeSum / weightSum : null;
        Double meanActive = weightSum > 0 ? activeSum / weightSum : null;

        Double trendEnd = inputs.trend().get(day);
        LocalDate trendFrom = windowFrom.minusDays(1);
        Double trendStart = inputs.trend().get(trendFrom);
        if (trendStart == null) {
            LocalDate firstInWindow = inputs.trend().ceilingKey(windowFrom);
            trendFrom = firstInWindow != null && !firstInWindow.isAfter(day) ? firstInWindow : null;
            trendStart = trendFrom == null ? null : inputs.trend().get(trendFrom);
        }
        // The trend started again from a reading when the definition changed: the jump isn't weight.
        LocalDate restart = inputs.trendRestarts().floor(day);
        if (restart != null && trendFrom != null && restart.isAfter(trendFrom)) {
            trendFrom = restart;
            trendStart = inputs.trend().get(restart);
        }
        int weighIns = inputs.weighIns().subSet(windowFrom, true, day, true).size();
        Integer span = trendFrom == null ? null : (int) ChronoUnit.DAYS.between(trendFrom, day);
        Double trendChange = trendStart == null || trendEnd == null ? null : trendEnd - trendStart;

        Gap gap;
        if (meanIntake == null) {
            gap = Gap.NO_COMPLETE_DAYS;
        } else if (weighIns == 0) {
            gap = Gap.NO_WEIGH_INS;
        } else if (trendChange == null || span == null || span == 0) {
            gap = Gap.NO_TREND_SPAN;
        } else {
            gap = Gap.NONE;
        }
        Double implied =
                trendChange == null || span == null || span == 0 ? null : params.bmrKcalPerKg() * trendChange / span;
        Double observed = gap == Gap.NONE ? meanIntake - meanActive - implied : null;

        Double bandLow = prior == null ? null : prior.kcal() * params.bmrBandLow();
        Double bandHigh = prior == null ? null : prior.kcal() * params.bmrBandHigh();
        Double observedUsed = observed;
        if (observed != null && prior != null && params.bmrHoldToBand()) {
            observedUsed = Math.clamp(observed, bandLow, bandHigh);
        }
        boolean held = observed != null && !observed.equals(observedUsed);

        double lambda;
        Double raw;
        if (observed == null) {
            lambda = 0;
            raw = prior == null ? null : prior.kcal();
        } else if (prior == null) {
            lambda = 1;
            raw = observedUsed;
        } else {
            lambda = params.bmrMinCoverage() <= 0 ? 1 : Math.min(1, coverage / params.bmrMinCoverage());
            raw = lambda * observedUsed + (1 - lambda) * prior.kcal();
        }

        Double estimate;
        if (raw == null) {
            estimate = previous;
        } else if (previous == null) {
            estimate = raw;
        } else {
            estimate = previous + params.bmrSmoothingBeta() * (raw - previous);
        }

        Plausibility plausibility;
        if (estimate == null) {
            plausibility = Plausibility.NO_ESTIMATE;
        } else if (prior == null) {
            plausibility = Plausibility.NO_PRIOR;
        } else if (estimate < bandLow) {
            plausibility = Plausibility.BELOW_BAND;
        } else if (estimate > bandHigh) {
            plausibility = Plausibility.ABOVE_BAND;
        } else {
            plausibility = Plausibility.WITHIN_BAND;
        }

        return new BmrPoint(
                day,
                windowFrom,
                n,
                daysUsed,
                weightSum,
                coverage,
                mix.shares(),
                meanIntake,
                meanActive,
                trendFrom,
                trendStart,
                trendEnd,
                trendChange,
                span,
                weighIns,
                implied,
                observed,
                observedUsed,
                held,
                gap,
                prior,
                lambda,
                raw,
                previous,
                estimate,
                bandLow,
                bandHigh,
                plausibility);
    }
}
