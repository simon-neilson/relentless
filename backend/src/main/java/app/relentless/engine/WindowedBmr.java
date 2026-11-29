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
 * λ        = min(1, coverage ÷ bmr.minCoverage)
 * B_raw    = λ · B_obs + (1 − λ) · prior
 * B(d)     = B(d−1) + β · (B_raw − B(d−1))           β = bmr.smoothingBeta
 * </pre>
 *
 * Three refinements keep it honest when data is thin:
 *
 * <ul>
 *   <li>If weigh-ins start inside the window, ΔT is measured from the first trend there and divided
 *       by the days it actually covers.
 *   <li>With no weigh-in inside the window the weight change can't be seen (the trend is just being
 *       held), so nothing is observed and the raw value is the prior.
 *   <li>Smoothing starts from the prior, so an unlogged day before the data changes nothing.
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

        double lambda;
        Double raw;
        if (observed == null) {
            lambda = 0;
            raw = prior == null ? null : prior.kcal();
        } else if (prior == null) {
            lambda = 1;
            raw = observed;
        } else {
            lambda = params.bmrMinCoverage() <= 0 ? 1 : Math.min(1, coverage / params.bmrMinCoverage());
            raw = lambda * observed + (1 - lambda) * prior.kcal();
        }

        Double estimate;
        if (raw == null) {
            estimate = previous;
        } else if (previous == null) {
            estimate = raw;
        } else {
            estimate = previous + params.bmrSmoothingBeta() * (raw - previous);
        }

        Double bandLow = prior == null ? null : prior.kcal() * params.bmrBandLow();
        Double bandHigh = prior == null ? null : prior.kcal() * params.bmrBandHigh();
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
