package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.BmrPoint.FastChange;
import app.relentless.engine.BmrPoint.TrendCheck;
import app.relentless.engine.EngineParams;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What the resting burn sheet has found about the weigh-ins behind a figure (FR-TRD-06), as facts:
 * a change too fast to be all fat, and a weight trend that disagrees with them. {@link
 * RestingBurnNotes} and {@link RestingBurnNext} say them in words.
 */
final class RestingBurnChecks {

    /**
     * The weight trend is said to sit away from the weigh-ins when it's to one side of every one, by
     * this many of a weigh-in's usual swings or more on average (about 1% of body weight).
     */
    static final double TREND_OFF_SWINGS = 2;

    private RestingBurnChecks() {}

    /**
     * A weight change faster than fat alone goes, as the sheet names it.
     *
     * @param change the change itself
     * @param own whether it's these days' own, not one from just before them
     */
    record FastSaid(FastChange change, boolean own) {

        boolean rising() {
            return change.change() > 0;
        }
    }

    /**
     * The fast change to name, when weigh-ins moved faster than fat alone goes ({@code
     * bmr.fastestChangePct} of body weight a week), by more than their own swing could show: over
     * these days, or over a look-back just before them that the water is still settling from (§5.3).
     * Only when it's what stands between the days and the figure: falling weight reads high.
     */
    static Optional<FastSaid> fastSaid(BmrPoint b) {
        FastChange fast = b.fastChange();
        if (b.observed() == null || fast == null || fast.beyond() <= 0 || b.weighInSwing() == null) {
            return Optional.empty();
        }
        // These days' own change is the one to name when it's fast itself; otherwise the earlier one.
        double clear = 2 * Math.sqrt(2) * b.weighInSwing();
        FastChange own =
                new FastChange(b.periodFrom(), b.periodTo(), b.periodDays(), b.weightChange(), b.fastestChange());
        boolean ownIsFast = own.beyond() > 0 && Math.abs(own.change()) > clear;
        FastChange said = ownIsFast ? own : fast;
        double change = said.change();
        if (Math.abs(change) <= clear || said.days() <= 0) {
            return Optional.empty();
        }
        if (b.previous() != null) {
            boolean waterSide = (change < 0) == (b.observed() > b.previous());
            if (!waterSide || RestingBurnSum.inLine(b)) {
                return Optional.empty();
            }
        }
        return Optional.of(new FastSaid(said, ownIsFast));
    }

    /** How the weight trend disagrees with the weigh-ins used, as {@link #trend} finds it. */
    sealed interface TrendSays {

        /**
         * It sits to one side of every weigh-in.
         *
         * @param now the trend's weight today, if it has one
         * @param below whether it's below them, not above
         */
        record Off(@Nullable Double now, boolean below) implements TrendSays {}

        /** Read from it, the weight change would put these days further off than either give or take. */
        record Apart(double trendChange, double weighInChange) implements TrendSays {}
    }

    /**
     * Whether the weight trend (§5.2) disagrees with the weigh-ins used. Either it sits to one side
     * of every one of them, by {@link #TREND_OFF_SWINGS} swings or more on average; or, read from it,
     * the weight change would put these days further off than both the figure's give or take and
     * their own. Not of a sum far from the figure: there it's the weigh-ins or the log that need a
     * look, and the line through them may be what's out.
     */
    static Optional<TrendSays> trend(BmrPoint b, EngineParams p) {
        TrendCheck trend = b.trend();
        if (trend == null || b.observed() == null || b.held() || RestingBurnSum.far(b)) {
            return Optional.empty();
        }
        if (trend.off()
                && trend.gap() != null
                && b.weighInSwing() != null
                && Math.abs(trend.gap()) >= TREND_OFF_SWINGS * b.weighInSwing()) {
            return Optional.of(new TrendSays.Off(trend.now(), trend.gap() > 0));
        }
        // Across a step in the weigh-ins the trend's change takes the step in, which is no lag.
        if (trend.change() == null
                || b.weightChange() == null
                || b.periodDays() == null
                || b.segments().size() != 1) {
            return Optional.empty();
        }
        // How far apart the two weight changes put these days, kcal a day.
        double apart = p.bmrKcalPerKg() * Math.abs(trend.change() - b.weightChange()) / b.periodDays();
        double either = Math.max(b.observedSd(), b.estimateSd() == null ? 0 : b.estimateSd());
        if (apart <= either) {
            return Optional.empty();
        }
        return Optional.of(new TrendSays.Apart(trend.change(), b.weightChange()));
    }
}
