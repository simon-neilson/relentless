package app.relentless.engine;

import app.relentless.engine.BmrPoint.Gap;
import app.relentless.engine.BmrPoint.Plausibility;
import app.relentless.engine.BmrPoint.WeightSource;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

/**
 * The earlier Estimated BMR method, {@code windowed} (SPEC §5.3), kept so the two can be compared in
 * a preview (FR-ENG-05); {@link EvidenceBmr} is the default. It reads the weight change from the
 * smoothed weight, and moves the figure by the same share whatever stands behind the sum. For a
 * window of N = {@code bmr.windowDays} days ending on day d, using complete days only:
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
 *   <li>If the trend started again inside the window (§5.2: the weight's definition changed, a
 *       weigh-in came after a long gap, or the weigh-ins sat well away from an old trend), ΔT is
 *       measured from the restart.
 * </ul>
 */
public final class WindowedBmr implements BmrMethod {

    public static final String NAME = "windowed";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public Set<String> ownSettings() {
        return Set.of("bmr.minCoverage", "bmr.smoothingBeta", "bmr.weightReconstructed");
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

    /** The day's estimate, worked out in the steps of the method above. */
    private static BmrPoint pointOn(
            LocalDate day, Prior prior, Double previous, BmrInputs inputs, EngineParams params) {
        int n = params.bmrWindowDays();
        LocalDate windowFrom = day.minusDays(n - 1L);
        Means means = Means.over(inputs, windowFrom, day, params);
        double coverage = Math.min(1, means.weightSum() / n);
        TrendSpan trend = TrendSpan.over(inputs, windowFrom, day);
        int weighIns = inputs.weighIns().subSet(windowFrom, true, day, true).size();

        Gap gap = gap(means, weighIns, trend);
        Double implied = trend.spans() ? params.bmrKcalPerKg() * trend.change() / trend.span() : null;
        Double observed = gap == Gap.NONE ? means.intake() - means.active() - implied : null;

        Double bandLow = prior == null ? null : prior.kcal() * params.bmrBandLow();
        Double bandHigh = prior == null ? null : prior.kcal() * params.bmrBandHigh();
        Double observedUsed = observed;
        if (observed != null && prior != null && params.bmrHoldToBand()) {
            observedUsed = Math.clamp(observed, bandLow, bandHigh);
        }
        boolean held = observed != null && !observed.equals(observedUsed);

        double lambda = lambda(observed, prior, coverage, params);
        Double raw = raw(observed, observedUsed, prior, lambda);
        Double estimate = smoothed(raw, previous, params);

        return new BmrPoint(
                day,
                windowFrom,
                n,
                trend.from(),
                trend.from() == null ? null : day,
                trend.span(),
                0,
                List.of(),
                means.daysUsed(),
                means.weightSum(),
                coverage,
                means.mix().shares(),
                means.intake(),
                means.active(),
                WeightSource.TREND,
                weighIns,
                null,
                trend.start(),
                trend.end(),
                trend.change(),
                null,
                null,
                implied,
                observed,
                null,
                null,
                null,
                null,
                observedUsed,
                held,
                gap,
                prior,
                lambda,
                raw,
                previous,
                estimate,
                null,
                null,
                false,
                null,
                null,
                bandLow,
                bandHigh,
                plausibility(estimate, prior, bandLow, bandHigh));
    }

    /**
     * The window's complete days, weighted: Σ w, the weighted mean intake and active kcal (null with
     * no complete day), how many days were used and where their figures came from.
     */
    private record Means(double weightSum, Double intake, Double active, int daysUsed, ProvenanceMix mix) {

        static Means over(BmrInputs inputs, LocalDate windowFrom, LocalDate day, EngineParams params) {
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
            return new Means(
                    weightSum,
                    weightSum > 0 ? intakeSum / weightSum : null,
                    weightSum > 0 ? activeSum / weightSum : null,
                    daysUsed,
                    mix);
        }
    }

    /**
     * The weight trend's change over the window: from the day before it, or from its first trend
     * inside it when weigh-ins start there, or from a restart (§5.2) when the trend started again.
     */
    private record TrendSpan(LocalDate from, Double start, Double end, Double change, Integer span) {

        static TrendSpan over(BmrInputs inputs, LocalDate windowFrom, LocalDate day) {
            Double end = inputs.trend().get(day);
            LocalDate from = windowFrom.minusDays(1);
            Double start = inputs.trend().get(from);
            if (start == null) {
                LocalDate firstInWindow = inputs.trend().ceilingKey(windowFrom);
                from = firstInWindow != null && !firstInWindow.isAfter(day) ? firstInWindow : null;
                start = from == null ? null : inputs.trend().get(from);
            }
            // The trend started again from fresh readings (§5.2): the jump isn't weight.
            LocalDate restart = inputs.trendRestarts().floor(day);
            if (restart != null && from != null && restart.isAfter(from)) {
                from = restart;
                start = inputs.trend().get(restart);
            }
            Integer span = from == null ? null : (int) ChronoUnit.DAYS.between(from, day);
            Double change = start == null || end == null ? null : end - start;
            return new TrendSpan(from, start, end, change, span);
        }

        /** There's a change over at least a day to divide by. */
        boolean spans() {
            return change != null && span != null && span != 0;
        }
    }

    private static Gap gap(Means means, int weighIns, TrendSpan trend) {
        if (means.intake() == null) {
            return Gap.NO_COMPLETE_DAYS;
        }
        if (weighIns == 0) {
            return Gap.NO_WEIGH_INS;
        }
        return trend.spans() ? Gap.NONE : Gap.NO_TREND_SPAN;
    }

    /** λ, how much of the observed value is blended in: none with nothing observed, all with no prior. */
    private static double lambda(Double observed, Prior prior, double coverage, EngineParams params) {
        if (observed == null) {
            return 0;
        }
        if (prior == null) {
            return 1;
        }
        return params.bmrMinCoverage() <= 0 ? 1 : Math.min(1, coverage / params.bmrMinCoverage());
    }

    /** B_raw: the prior with nothing observed, else the observed value blended with the prior by λ. */
    private static Double raw(Double observed, Double observedUsed, Prior prior, double lambda) {
        if (observed == null) {
            return prior == null ? null : prior.kcal();
        }
        if (prior == null) {
            return observedUsed;
        }
        return lambda * observedUsed + (1 - lambda) * prior.kcal();
    }

    /** B(d): the day before's estimate moved β of the way to B_raw. */
    private static Double smoothed(Double raw, Double previous, EngineParams params) {
        if (raw == null) {
            return previous;
        }
        if (previous == null) {
            return raw;
        }
        return previous + params.bmrSmoothingBeta() * (raw - previous);
    }

    private static Plausibility plausibility(Double estimate, Prior prior, Double bandLow, Double bandHigh) {
        if (estimate == null) {
            return Plausibility.NO_ESTIMATE;
        }
        if (prior == null) {
            return Plausibility.NO_PRIOR;
        }
        if (estimate < bandLow) {
            return Plausibility.BELOW_BAND;
        }
        return estimate > bandHigh ? Plausibility.ABOVE_BAND : Plausibility.WITHIN_BAND;
    }
}
