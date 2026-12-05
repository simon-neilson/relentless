package app.relentless.engine;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Estimated BMR on one day, with every intermediate value, so Show the working (FR-TRD-06) can fill
 * in the equation with the real numbers. Both methods solve the same equation over a period,
 *
 * <pre>
 * eaten − active − weight change = resting burn        (the period's sum)
 * </pre>
 *
 * and differ in where the weight change is read from and in how far the sum moves the figure.
 *
 * @param windowFrom the first day it looks back to; the window ends on {@code date}
 * @param windowDays N, {@code bmr.windowDays}
 * @param periodFrom the day the weight change is measured from: for {@code evidence} the first
 *     weigh-in on the line, for {@code windowed} the day before the window, or the first trend or a
 *     restart inside it
 * @param periodTo the day it's measured to: the last weigh-in on the line, or {@code date}
 * @param periodDays the days the weight change covers: for {@code evidence} the days along the
 *     line's segments, which leaves out any jump between them
 * @param freshDays how many of those days weren't in the period of the sum before this one. A sum
 *     counts by the days it adds, so one that adds none moves nothing. 0 for {@code windowed}
 * @param segments the line through the weigh-ins, one straight stretch for each run of them with
 *     no jump inside it, oldest first. Empty for {@code windowed}, or with no line
 * @param daysUsed days whose logging counted in the sum
 * @param weightSum Σ w(day)
 * @param coverage Σ w(day) ÷ the days that could have counted (the period's for {@code evidence}, N
 *     for {@code windowed}), between 0 and 1
 * @param mix the provenance mix of the days used, as shares
 * @param meanIntake Ī, the weighted mean intake, or null with no days used
 * @param meanActive Ā, the weighted mean active kcal over the same days
 * @param weightSource where the weight change is read from
 * @param weighIns the weigh-ins the change is read from: those on the line's segments; for {@code
 *     windowed}, those in the window
 * @param weighInSwing σ, how far one weigh-in usually sits from the weight it measures, kg ({@code
 *     bmr.weighInSwingPct} of the weigh-ins' mean). Null for {@code windowed}, or with no line
 * @param weightStart the weight at {@code periodFrom}, kg: the line through the weigh-ins there, or
 *     the trend
 * @param weightEnd the weight at {@code periodTo}, kg
 * @param weightChange the change over the period's days, kg, or null: along the segments, so with
 *     a jump between them it isn't the difference between the two ends
 * @param fastestChange the most fat alone could have changed the weight over the period, kg: {@code
 *     bmr.fastestChangePct} of the weigh-ins' mean a week. Null for {@code windowed}, or with no line
 * @param fastChange the stretch of weigh-ins that ran furthest ahead of what fat alone could do:
 *     the period's own, or that of a look-back just before it. Null for {@code windowed}, or with
 *     no line
 * @param impliedBalance ρ · change ÷ days, the daily balance the weight change implies
 * @param observed the period's sum, Ī − Ā − implied balance, or null when it can't be worked out
 * @param observedSd how far out the sum may be, one standard deviation, kcal: the three parts below
 *     together. Null for {@code windowed}, which doesn't work it out
 * @param observedSdWeighIns the part from the weigh-ins: how close together the first and last
 *     are
 * @param observedSdDays the part from the days: how few of the period's days were logged, so how
 *     loosely they stand for the rest. 0 when every day is logged
 * @param observedSdFast the part from a weight change faster than fat alone goes: the kilos of
 *     {@code fastChange} beyond that aren't fat, and the sum prices them as if they were. 0 when
 *     there are none
 * @param observedUsed the sum as it's counted. {@code windowed} holds a sum outside the band to the
 *     band's edge when {@code bmr.holdToBand} is on; {@code evidence} never changes the sum, so it's
 *     the same as {@code observed}
 * @param held whether the sum was too far out to be right: for {@code windowed} it was held to the
 *     band, for {@code evidence} it was flagged, its share cut to almost nothing
 * @param gap why there's no sum, or {@link Gap#NONE}
 * @param prior the starting estimate, or null when there's none
 * @param lambda {@code windowed}: λ, the share of the sum in the raw value, min(1, coverage ÷ {@code
 *     bmr.minCoverage}), 0 when nothing was observed, 1 with no prior. {@code evidence}: K, the share
 *     of the way the figure moved toward the sum, 0 when nothing was observed
 * @param raw {@code windowed}: B_raw = λ · sum (as counted) + (1 − λ) · prior. Null for {@code
 *     evidence}
 * @param previous the day before's estimate, or null on the first day with nothing to start from
 * @param estimate the day's estimate, or null when there's none: no starting figure, and no sum yet
 *     pinned tightly enough to stand in for one
 * @param estimateSd how far out the estimate may be, one standard deviation, kcal. Null for {@code
 *     windowed}
 * @param confidence how much the estimate can be leaned on. Null for {@code windowed}
 * @param established whether the estimate has, on this day or any before it, been an early read
 *     or firm: it's the person's own figure, where their data put it, and no longer a starting
 *     figure even if a long gap has since left it as unsure as one. False for {@code windowed}
 * @param checked the last weigh-in of the latest sum that counted, on this day or before it: the
 *     day the estimate was last checked against the person's own data. Null when none has, and for
 *     {@code windowed}
 * @param trend how the smoothed weight compares with the weigh-ins used. Null for {@code windowed},
 *     which reads the weight change from it
 * @param bandLow prior × {@code bmr.bandLow}, or null with no prior
 * @param bandHigh prior × {@code bmr.bandHigh}, or null with no prior
 */
public record BmrPoint(
        LocalDate date,
        LocalDate windowFrom,
        int windowDays,
        LocalDate periodFrom,
        LocalDate periodTo,
        Integer periodDays,
        int freshDays,
        List<Segment> segments,
        int daysUsed,
        double weightSum,
        double coverage,
        ProvenanceMix mix,
        Double meanIntake,
        Double meanActive,
        WeightSource weightSource,
        int weighIns,
        Double weighInSwing,
        Double weightStart,
        Double weightEnd,
        Double weightChange,
        Double fastestChange,
        FastChange fastChange,
        Double impliedBalance,
        Double observed,
        Double observedSd,
        Double observedSdWeighIns,
        Double observedSdDays,
        Double observedSdFast,
        Double observedUsed,
        boolean held,
        Gap gap,
        Prior prior,
        double lambda,
        Double raw,
        Double previous,
        Double estimate,
        Double estimateSd,
        Confidence confidence,
        boolean established,
        LocalDate checked,
        TrendCheck trend,
        Double bandLow,
        Double bandHigh,
        Plausibility plausibility) {

    /** Where a method reads the weight change from. */
    public enum WeightSource {
        /** A straight line through the period's own weigh-ins. */
        WEIGH_INS,
        /** The smoothed weight (§5.2). */
        TREND
    }

    /** Why a day has no sum. */
    public enum Gap {
        NONE,
        /** No day that counts was logged in the period. */
        NO_COMPLETE_DAYS,
        /**
         * Days were logged, but too far from the weigh-ins either side of them: a longer run of days
         * not logged lies between than the logged ones can stand in for.
         */
        LOGGED_APART,
        /** No weigh-in in the days it looks back over, so the weight change can't be seen. */
        NO_WEIGH_INS,
        /** Weigh-ins started on the last day, so there's no change to measure yet. */
        NO_TREND_SPAN,
        /** One weigh-in and none before it to compare with: a weight, not yet a change. */
        ONE_WEIGH_IN,
        /**
         * Weigh-ins, but each further from the next than a body goes in the days between, so there's
         * no run of two to read a change along.
         */
        JUMP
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

    /** How much an estimate can be leaned on (FR-COACH-13), from how well the data pins it. */
    public enum Confidence {
        /**
         * The estimate is the starting figure, or still as loosely pinned as one and close to it: no
         * sum has counted, or those that have haven't told it much yet.
         */
        STARTING,
        /** Data is moving it, and it's still loosely pinned: usable, and said to be early. */
        EARLY,
        /** Pinned by the data. */
        FIRM
    }

    /**
     * A weight change set against the fastest fat alone goes ({@code bmr.fastestChangePct} of body
     * weight a week). What's beyond that is water at the least, which a sum reads as resting burn.
     *
     * @param from the first weigh-in it's read from
     * @param to the last
     * @param days the days the change covers: those between the two, less any jump left out
     * @param change the change on the line through them, kg
     * @param fastest the most fat alone could have changed the weight over those days, kg
     */
    public record FastChange(LocalDate from, LocalDate to, int days, double change, double fastest) {

        /** The kilos beyond what fat alone could do; 0 when the change is within it. */
        public double beyond() {
            return Math.max(0, Math.abs(change) - fastest);
        }
    }

    /**
     * One straight stretch of the line through the weigh-ins: a run of them with no jump inside it.
     * Every stretch has the same slope; each sits at its own run's level.
     *
     * @param from the run's first weigh-in day
     * @param to its last
     * @param start the line on the first day, kg
     * @param end the line on the last day, kg
     */
    public record Segment(LocalDate from, LocalDate to, double start, double end) {

        public int days() {
            return (int) ChronoUnit.DAYS.between(from, to);
        }

        /** Whether the day is one the stretch's change covers: from its first day to the day before its last. */
        public boolean covers(LocalDate day) {
            return !day.isBefore(from) && day.isBefore(to);
        }
    }

    /**
     * How the smoothed weight (§5.2) compares with the weigh-ins a sum was read from. The smoothed
     * weight isn't used in the sum; this is so the working can say when the two disagree.
     *
     * @param now the smoothed weight on the day, kg, or null
     * @param change its change over the period, kg, or null
     * @param gap how far the weigh-ins sit from it on their own days, on average, kg: positive when
     *     they're above it
     * @param off whether it sits away from every one of them on the same side, by more than a
     *     weigh-in's usual swing: it's still catching up with them, from an older reading or a
     *     steady change
     */
    public record TrendCheck(Double now, Double change, Double gap, boolean off) {}

    /**
     * Flagged, never clamped (SPEC §5.3): the estimate is outside the band. For {@code windowed},
     * also when today's sum was far out and was held, since the band's edge is then mixed into the
     * figure. For {@code evidence} a held sum moves the figure no further than the data allows, so
     * the working says so and the figure isn't flagged.
     */
    public boolean lowConfidence() {
        boolean outside = plausibility == Plausibility.BELOW_BAND || plausibility == Plausibility.ABOVE_BAND;
        return outside || (held && weightSource == WeightSource.TREND);
    }

    /**
     * Whether the estimate rests on the starting estimate rather than on data (FR-TRD-06): for {@code
     * windowed}, the raw value was mixed with it because logging was sparse; for {@code evidence}, it's
     * still a starting figure, never yet an early read. A figure that was the person's own and has
     * loosened since is as unsure as a starting figure, but it's where their data left it, so it
     * isn't leaning on one.
     */
    public boolean leaningOnPrior() {
        if (confidence != null) {
            return confidence == Confidence.STARTING && !established;
        }
        return prior != null && lambda < 1;
    }
}
