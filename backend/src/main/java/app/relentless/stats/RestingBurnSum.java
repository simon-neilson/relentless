package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.EvidenceBmr;
import app.relentless.stats.RestingBurnFacts.Terms;

/**
 * How what a stretch of days says on its own (the sum, SPEC §5.3) stands with the figure: what its
 * give or take comes from most, whether it agrees, and whether it's too rough or too far out to count
 * for much. The sheet's sentences choose their words by these, so the why, the next step and the
 * pictures never read the same day differently.
 */
final class RestingBurnSum {

    /** With no starting figure: what the days say is rough when it may be out by more than this share of it. */
    private static final double LOOSE_OF_FIGURE = 0.3;

    /** Under this many days, a rough answer is put down to the days being few. */
    static final int SHORT_SPAN_DAYS = 14;

    /**
     * With one day in this many or more not logged, days that say something well below the figure
     * are put down to the days not logged first.
     */
    static final int UNLOGGED_SHARE = 3;

    private RestingBurnSum() {}

    /** Whether the give or take comes more from days not logged than from the weigh-ins or a fast change. */
    static boolean daysLead(BmrPoint b) {
        return part(b.observedSdDays()) > part(b.observedSdWeighIns())
                && part(b.observedSdDays()) >= part(b.observedSdFast());
    }

    /** Whether it comes most from a weight change faster than fat alone goes. */
    static boolean fastLeads(BmrPoint b) {
        return part(b.observedSdFast()) > part(b.observedSdWeighIns())
                && part(b.observedSdFast()) > part(b.observedSdDays());
    }

    static double part(Double sd) {
        return sd == null ? 0 : sd;
    }

    /**
     * Whether the days' own answer, as it's shown, comes out below zero. No resting burn is: the
     * weight rose by more than everything eaten could account for, so something other than body
     * fat moved it, or the days aren't logged as they were. The sheet says it can't be, and never
     * gives an impossible number as if it were a reading.
     */
    static boolean belowZero(Terms terms) {
        return terms.resting() != null && terms.resting() < 0;
    }

    /** Whether what the days say is within the figure's own give or take of it. */
    static boolean inLine(BmrPoint b) {
        Double before = previousSd(b);
        return before != null && Math.abs(b.observed() - b.previous()) <= before;
    }

    /**
     * Whether the figure is following what the days say: they're neither far from it nor in line with
     * it, some of them are new, and they aren't too rough to say much. The sheet then says which way
     * it's heading.
     */
    static boolean moving(BmrPoint b) {
        return b.observed() != null
                && b.previous() != null
                && b.estimate() != null
                && !b.held()
                && !far(b)
                && !lightDays(b)
                && b.freshDays() > 0
                && !loose(b)
                && !inLine(b);
    }

    /**
     * How far the sum would have moved the figure on its give or take alone, before any cut for
     * being far from it: K = P ÷ (P + R), with R the sum's give or take squared times the days it
     * covers over the days of them that are new, since a sum counts by the days it adds (§5.3).
     * Null with no figure to move; 0 when none of its days is new.
     */
    static Double uncutShare(BmrPoint b) {
        Double before = previousSd(b);
        if (before == null || b.observedSd() == null || b.periodDays() == null) {
            return null;
        }
        if (b.freshDays() <= 0) {
            return 0.0;
        }
        double noise = b.observedSd() * b.observedSd() * b.periodDays() / b.freshDays();
        return before * before / (before * before + noise);
    }

    /**
     * How far from the figure a sum has to be before it counts for less ({@link EvidenceBmr#FADE_SDS}
     * of the figure's give or take and the weigh-ins' together); null with no figure to be far from.
     */
    private static Double reach(BmrPoint b) {
        Double before = previousSd(b);
        if (before == null || b.observed() == null || b.observedSdWeighIns() == null) {
            return null;
        }
        return EvidenceBmr.FADE_SDS * Math.hypot(before, b.observedSdWeighIns());
    }

    /** Whether the sum is far enough from the figure to count for less, whether or not any of its days is new. */
    static boolean far(BmrPoint b) {
        Double reach = reach(b);
        return reach != null && Math.abs(b.observed() - b.previous()) > reach;
    }

    /**
     * Whether the days logged say something below the figure by more than their give or take, with a
     * third or more of the days not logged: the usual sign that the days someone logs are their
     * lighter ones, which no sum can see from the inside.
     */
    static boolean lightDays(BmrPoint b) {
        if (b.previous() == null || b.observedSd() == null) {
            return false;
        }
        int notLogged = b.periodDays() - b.daysUsed();
        return b.previous() - b.observed() > b.observedSd() && notLogged * UNLOGGED_SHARE >= b.periodDays();
    }

    /**
     * How far out the figure was before the day's sum counted: the day before's give or take, a day
     * looser. Worked back from the day's own, since counting the sum shrinks it by the share it took.
     */
    static Double previousSd(BmrPoint b) {
        if (b.estimateSd() == null || b.previous() == null || b.lambda() >= 1) {
            return null;
        }
        return b.estimateSd() / Math.sqrt(1 - b.lambda());
    }

    /**
     * Whether what the days say is too loosely pinned to say much on its own: it may be out by more
     * than half the width of the expected range around the starting figure, so it says no more than
     * the range does.
     */
    static boolean loose(BmrPoint b) {
        if (b.observedSd() == null) {
            return false;
        }
        if (b.bandLow() != null && b.bandHigh() != null) {
            return b.observedSd() > (b.bandHigh() - b.bandLow()) / 2;
        }
        double of = b.estimate() != null ? b.estimate() : b.observed();
        return b.observedSd() > Math.abs(of) * LOOSE_OF_FIGURE;
    }
}
