package app.relentless.engine;

import java.time.LocalDate;

/**
 * Estimated BMR on one day, with every intermediate value, so Show the working (FR-TRD-06) can fill
 * in the formula with the real numbers.
 *
 * @param windowFrom the first day of the window; the window ends on {@code date}
 * @param windowDays N, {@code bmr.windowDays}
 * @param daysUsed complete days in the window that counted
 * @param weightSum Σ w(day)
 * @param coverage Σ w(day) ÷ N, between 0 and 1
 * @param mix the provenance mix of the days used, as shares
 * @param meanIntake Ī, the weighted mean intake, or null with no days used
 * @param meanActive Ā, the weighted mean active kcal over the same days
 * @param trendFrom the date the trend change is measured from: normally {@code windowFrom − 1}, or
 *     the first trend in the window when weigh-ins start inside it
 * @param trendChange ΔT in kg, or null
 * @param trendSpanDays the days ΔT covers: N, or fewer when weigh-ins start inside the window
 * @param weighIns weigh-ins inside the window
 * @param impliedBalance ρ · ΔT ÷ span, the daily balance the weight change implies
 * @param observed B_obs = Ī − Ā − implied balance, or null when it can't be observed
 * @param observedUsed the observed value as it's blended in: held to the plausible band when {@code
 *     bmr.holdToBand} is on and it falls outside, otherwise the same as {@code observed}
 * @param held whether the observed value was outside the band and held to its edge
 * @param gap why there's no observed value, or {@link Gap#NONE}
 * @param prior the starting estimate, or null when there's none
 * @param lambda λ, the share of the observed value in the raw value: min(1, coverage ÷ {@code
 *     bmr.minCoverage}), 0 when nothing was observed, 1 when there's no prior to blend with
 * @param raw B_raw = λ · B_obs (as used) + (1 − λ) · prior
 * @param previous B(d − 1), or null on the first day with nothing to start from
 * @param estimate B(d) = B(d − 1) + β · (B_raw − B(d − 1))
 * @param bandLow prior × {@code bmr.bandLow}, or null with no prior
 * @param bandHigh prior × {@code bmr.bandHigh}, or null with no prior
 */
public record BmrPoint(
        LocalDate date,
        LocalDate windowFrom,
        int windowDays,
        int daysUsed,
        double weightSum,
        double coverage,
        ProvenanceMix mix,
        Double meanIntake,
        Double meanActive,
        LocalDate trendFrom,
        Double trendStart,
        Double trendEnd,
        Double trendChange,
        Integer trendSpanDays,
        int weighIns,
        Double impliedBalance,
        Double observed,
        Double observedUsed,
        boolean held,
        Gap gap,
        Prior prior,
        double lambda,
        Double raw,
        Double previous,
        Double estimate,
        Double bandLow,
        Double bandHigh,
        Plausibility plausibility) {

    /** Why a day has no observed value. */
    public enum Gap {
        NONE,
        /** No complete day in the window carried any weight. */
        NO_COMPLETE_DAYS,
        /** No weigh-in in the window, so the weight change can't be seen. */
        NO_WEIGH_INS,
        /** Weigh-ins started on the last day, so there's no change to measure yet. */
        NO_TREND_SPAN
    }

    /** Whether the estimate sits inside the plausible band around the prior. */
    public enum Plausibility {
        WITHIN_BAND,
        BELOW_BAND,
        ABOVE_BAND,
        /** No prior, so no band to check against. */
        NO_PRIOR,
        /** No estimate at all. */
        NO_ESTIMATE
    }

    /**
     * Flagged, never clamped (SPEC §5.3): the estimate is outside the band, or today's observed value
     * was and was held to its edge.
     */
    public boolean lowConfidence() {
        return held || plausibility == Plausibility.BELOW_BAND || plausibility == Plausibility.ABOVE_BAND;
    }

    /** Whether the raw value leans on the starting estimate because data was sparse (FR-TRD-06). */
    public boolean leaningOnPrior() {
        return prior != null && lambda < 1;
    }
}
