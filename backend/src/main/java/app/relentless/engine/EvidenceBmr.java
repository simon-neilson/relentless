package app.relentless.engine;

import app.relentless.engine.BmrPoint.Confidence;
import app.relentless.engine.BmrPoint.FastChange;
import app.relentless.engine.BmrPoint.Gap;
import app.relentless.engine.BmrPoint.Plausibility;
import app.relentless.engine.BmrPoint.TrendCheck;
import app.relentless.engine.BmrPoint.WeightSource;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

/**
 * The default Estimated BMR method, {@code evidence} (SPEC §5.3). It solves the energy equation for
 * resting burn from what was actually recorded, and moves the figure by how much that evidence can
 * be trusted:
 *
 * <pre>
 * eaten − (resting + active) = weight change      so      resting = eaten − active − weight change
 * </pre>
 *
 * For the N = {@code bmr.windowDays} days ending on day d:
 *
 * <pre>
 * weigh-ins   the measured weigh-ins in those days, one a day; with only one, the one before it too
 * slope       the least-squares line through them, kg a day, from the first (day a) to the last (b)
 * Ī, Ā        weighted mean intake and active kcal over the days a … b − 1 logged at the time
 * sum         Ī − Ā − ρ · slope                                   ρ = bmr.kcalPerKg
 * ± of sum    s = √(s_w² + s_d² + s_f²), from the three things that can put a sum out:
 *   s_w       ρ · √2 · σ ÷ (b − a)             σ = bmr.weighInSwingPct % of the weigh-ins' mean
 *   s_d       δ · √(1 ÷ Σw − 1 ÷ (b − a))      δ = bmr.daySwingPct % of B(d−1); Σw the days logged
 *   s_f       ρ · beyond ÷ (b − a)             beyond = max(0, |change| − fastest), fastest =
 *                                              bmr.fastestChangePct % of the weigh-ins' mean a week:
 *                                              the most over this look-back and those just before
 * R           s² · (b − a)
 * P⁻          min(τ², P(d−1) + q²)             τ = bmr.startSpreadPct % of the starting figure,
 *                                              q² = bmr.driftPerWeek² ÷ 7
 * K           P⁻ ÷ (P⁻ + R), cut when the sum is too far out to be right (below)
 * B(d)        B(d−1) + K · (sum − B(d−1))
 * P(d)        (1 − K) · P⁻
 * </pre>
 *
 * In words: low volume means less certainty, never wrong data. Weigh-ins a few days apart pin a
 * weight change loosely (s_w), and a few logged days stand loosely for the days between that weren't
 * logged (s_d: nothing when every day is logged, a whole day's swing when one is). A loose sum
 * moves the figure a little, a tight one a lot. P is the figure's own uncertainty: it starts at the
 * starting figure's, shrinks as sums count, and grows slowly on its own, so a figure nothing has
 * checked for a while loosens again.
 *
 * <p><b>The weigh-ins' margin is two weigh-ins' worth.</b> A weigh-in sits about σ from the weight
 * it measures, mostly water, and water moves neighbouring days together. So the change between the
 * first and last day can be out by √2 · σ however many weigh-ins lie between: more of them steady
 * the line against one odd reading, but they don't narrow the change the way independent readings
 * would. (Counting them as independent, σ ÷ √Σ(t − t̄)², made three weeks of daily weigh-ins look
 * about twice as sure as they are: tried against simulated people whose weight carries water for a
 * few days, the sum was out by 1.8 times its stated margin, and by about 1.0 times this one, for
 * look-backs from 7 to 28 days.)
 *
 * <p><b>A change faster than fat alone goes counts for less.</b> The equation prices every kilo at
 * ρ, as body tissue. Weight that moves faster than about 1% of itself a week ({@code
 * bmr.fastestChangePct}) isn't all tissue: the first weeks of a diet shed water, and a few days back on usual eating
 * put it back. The kilos beyond that rate are water at the least, and the sum reads them as resting
 * burn, too high when weight falls and too low when it rises. Their energy is added to the sum's
 * margin (s_f); the sum itself is never changed. Water takes days to settle, and it's in every
 * look-back that takes in part of the change, so the kilos count from the look-back that showed the
 * most of them: today's, or an earlier one that shares more than half its days with today's, each
 * read as it would be today. Tried against simulated people who shed 1.8 kg of water as a diet
 * starts, the figure ran about 270 kcal high four weeks in without this and 100 with it (3 kg of
 * water: 390 and 50), and a steady loss under that rate isn't touched. Water inside that rate can't
 * be told from fat, and reads as resting burn for as long as it's in the days looked back over: the
 * figure's ± is what allows for it.
 *
 * <ul>
 *   <li><b>Actuals first.</b> The weight change comes from the weigh-ins themselves, never from the
 *       smoothed weight, which can still be catching up with them (§5.2). Only days logged at the
 *       time count: intake filled in later is left out ({@link DayInput#evidenceWeight}), and so are
 *       weigh-ins filled in later.
 *   <li><b>Two weigh-ins make a change.</b> With one weigh-in in the window, the one before it is
 *       used too, and the period runs from it. With none in the window, or one in all, there's no
 *       sum.
 *   <li><b>With no sum the figure holds</b> where it is; nothing pulls it back to the starting
 *       figure. Until a sum has counted, the figure is the starting figure.
 *   <li><b>With no starting figure</b> there's nothing to weigh a sum against, so the first sum
 *       pinned to within {@value #FIRST_SUM_SHARE} of itself becomes the figure: a week and a half
 *       or so between the first and last weigh-in, with every day logged. Until then there's none:
 *       a first few days' sum can be thousands of kcal out.
 *   <li><b>Days share data.</b> Each day's sum shares all but a day of its period with the day
 *       before's, so its weight is divided by the period's days (the b − a in R).
 *   <li><b>A sum far out counts for less</b> ({@code bmr.holdToBand}): further than {@value
 *       #FADE_SDS} standard deviations from the figure, taking the figure's ± and the weigh-ins'
 *       (s_w) together, its share K is cut by (that distance ÷ how far out it is)², so the further
 *       out it is the less it moves the figure. A weigh-in that's off, or a run of days logged only
 *       in part, can't drag the figure away. The other parts of the ± (s_d, s_f) aren't in that
 *       distance: a sum far out when few days are logged is more often days logged in part than
 *       chance, and one far out on a fast change is the water. The sum itself is never changed. Past {@value #HOLD_SDS} standard deviations it's too far out to be
 *       right, and the day is flagged.
 *   <li><b>A slip is left out.</b> A weigh-in more than {@value #SLIP_SHARE} of the way from the
 *       median of those used (three or more) is a mistyped figure or the wrong unit, not a weight.
 *   <li><b>So is a stray.</b> A weigh-in above both the one before it and the one after, or below
 *       both, by more than {@value #STRAY_SWINGS} swings (σ) and a fast real change over the days
 *       between ({@code bmr.fastestChangePct} of the weight a week) is out of line with its
 *       neighbours: two digits swapped, another scale, a weigh-in dressed. One such point at an end
 *       of the line would tilt it for as long as it's in the days looked back over. The latest
 *       weigh-in can't be judged until there's one after it, so a real change, which the weigh-ins
 *       after it share, always stays in.
 *   <li>Readings are compared only within one definition group (FR-MEAS-05): the latest one's.
 * </ul>
 */
public final class EvidenceBmr implements BmrMethod {

    public static final String NAME = "evidence";

    /**
     * A sum further than this many standard deviations from the figure has its share cut. Two is
     * where robust estimates usually start to: it costs a steady logger nothing, and it's what keeps
     * a run of days logged only in part from pulling the figure down (§5.7's fixture).
     */
    public static final double FADE_SDS = 2;

    /** A sum further than this many is flagged as too far out to be right. */
    public static final double HOLD_SDS = 3;

    /**
     * With no starting figure: the first sum whose ± is within this share of the sum itself becomes
     * the figure.
     */
    public static final double FIRST_SUM_SHARE = 0.25;

    /** The figure is firm once its ± is this share of the starting figure's, or less. */
    static final double FIRM_SHARE = 2.0 / 3;

    /** With no starting figure to compare with: firm once the ± is within this share of the figure. */
    static final double FIRM_OF_FIGURE = 0.10;

    /**
     * An earlier look-back's fast change counts only when its weigh-ins span this many days or more
     * ({@link #fastChange}).
     */
    public static final int HELD_SPAN_DAYS = 7;

    /** Weigh-ins it takes to say the smoothed weight sits away from them. */
    static final int TREND_CHECK_READINGS = 3;

    /** Weigh-ins it takes to tell a slip from the rest. */
    static final int SLIP_CHECK_READINGS = 3;

    /** A weigh-in further than this share of the others' median from it is left out as a slip. */
    public static final double SLIP_SHARE = 0.15;

    /**
     * A weigh-in this many swings (σ) clear of both its neighbours, on the same side, is left out as
     * a stray. A day's water can be worth two or three; tried against simulated people, five leaves
     * out none of theirs and every figure typed a few kilos out.
     */
    public static final double STRAY_SWINGS = 5;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public Set<String> ownSettings() {
        return Set.of(
                "bmr.weighInSwingPct",
                "bmr.daySwingPct",
                "bmr.fastestChangePct",
                "bmr.driftPerWeek",
                "bmr.startSpreadPct");
    }

    @Override
    public NavigableMap<LocalDate, BmrPoint> estimate(BmrInputs inputs, EngineParams params) {
        NavigableMap<LocalDate, BmrPoint> points = new TreeMap<>();
        State state = State.NOTHING;
        for (LocalDate day = inputs.from(); !day.isAfter(inputs.to()); day = day.plusDays(1)) {
            Prior prior = Prior.on(day, inputs.priorWeight(day), inputs.profile(), params);
            BmrPoint point = pointOn(day, prior, state, inputs, params);
            points.put(day, point);
            state = new State(
                    point.estimate(),
                    point.estimateSd() == null ? 0 : point.estimateSd() * point.estimateSd(),
                    point.confidence() != null && point.confidence() != Confidence.STARTING);
        }
        return points;
    }

    /**
     * The weigh-ins the sum for {@code day} is read from: the measured ones in the days it looks back
     * over, in the latest one's definition group; with only one there, the one before it too, so
     * there's a change to measure. Fewer than two used means no sum.
     *
     * <p>Two kinds are left out, since one such point would tilt the whole line. With three or more,
     * one more than {@value #SLIP_SHARE} of the way from their median is a slip: no body's weight
     * moves that far inside the days it looks back over, so it's a mistyped figure or the wrong unit.
     * And one well above both its neighbours, or well below both, is a stray ({@link Stray}).
     *
     * @param measured each date's measured weigh-in ({@link BmrInputs#measured})
     */
    public static WeighIns weighIns(NavigableMap<LocalDate, Reading> measured, LocalDate day, EngineParams params) {
        return weighIns(measured, day.minusDays(params.bmrWindowDays() - 1L), day, params);
    }

    /**
     * @param used the weigh-ins the line goes through, oldest first
     * @param slips those left out as slips
     * @param strays those left out as strays
     */
    public record WeighIns(List<Reading> used, List<Reading> slips, List<Stray> strays) {
        static final WeighIns NONE = new WeighIns(List.of(), List.of(), List.of());
    }

    /**
     * A weigh-in out of line with the ones either side of it.
     *
     * @param off how far it sits from the middle of its two neighbours, kg: positive above
     */
    public record Stray(Reading reading, double off) {}

    private static WeighIns weighIns(
            NavigableMap<LocalDate, Reading> measured, LocalDate windowFrom, LocalDate day, EngineParams params) {
        NavigableMap<LocalDate, Reading> inWindow = measured.subMap(windowFrom, true, day, true);
        if (inWindow.isEmpty()) {
            return WeighIns.NONE;
        }
        int group = inWindow.lastEntry().getValue().definitionGroup();
        List<Reading> used = new ArrayList<>();
        for (Reading reading : inWindow.values()) {
            if (reading.definitionGroup() == group) {
                used.add(reading);
            }
        }
        List<Reading> slips = new ArrayList<>();
        if (used.size() >= SLIP_CHECK_READINGS) {
            double median = median(used);
            for (Reading reading : used) {
                if (Math.abs(reading.value() - median) > SLIP_SHARE * Math.abs(median)) {
                    slips.add(reading);
                }
            }
            used.removeAll(slips);
        }
        // Only what was known on the day: a weigh-in after it can't vouch for one before.
        NavigableMap<LocalDate, Reading> known = measured.headMap(day, true);
        List<Stray> strays = new ArrayList<>();
        for (Reading reading : used) {
            Stray stray = stray(reading, known, params);
            if (stray != null) {
                strays.add(stray);
            }
        }
        for (Stray stray : strays) {
            used.remove(stray.reading());
        }
        if (used.size() == 1) {
            Reading before = neighbour(known, used.getFirst(), false);
            while (before != null && stray(before, known, params) != null) {
                before = neighbour(known, before, false);
            }
            if (before != null) {
                used.addFirst(before);
            }
        }
        return new WeighIns(used, slips, strays);
    }

    /**
     * The reading as a stray, or null when it isn't one: above both the weigh-in before it and the
     * one after, or below both, by more than {@link #STRAY_SWINGS} swings and what a fast real change
     * could add over the days between. With no weigh-in on one side there's nothing to judge it by.
     */
    private static Stray stray(Reading one, NavigableMap<LocalDate, Reading> known, EngineParams params) {
        Reading before = neighbour(known, one, false);
        Reading after = neighbour(known, one, true);
        if (before == null || after == null) {
            return null;
        }
        double level = (Math.abs(before.value()) + Math.abs(after.value())) / 2;
        double swings = STRAY_SWINGS * level * params.bmrWeighInSwingPct() / 100;
        double aWeek = params.bmrFastestChangePct() / 100 * level;
        double fromBefore = one.value() - before.value();
        double fromAfter = one.value() - after.value();
        double reachBefore = swings + aWeek * ChronoUnit.DAYS.between(before.date(), one.date()) / 7.0;
        double reachAfter = swings + aWeek * ChronoUnit.DAYS.between(one.date(), after.date()) / 7.0;
        boolean above = fromBefore > reachBefore && fromAfter > reachAfter;
        boolean below = fromBefore < -reachBefore && fromAfter < -reachAfter;
        return above || below ? new Stray(one, one.value() - (before.value() + after.value()) / 2) : null;
    }

    /** The nearest weigh-in before or after {@code one} in its definition group, or null with none. */
    private static Reading neighbour(NavigableMap<LocalDate, Reading> known, Reading one, boolean after) {
        Map.Entry<LocalDate, Reading> entry = after ? known.higherEntry(one.date()) : known.lowerEntry(one.date());
        while (entry != null && entry.getValue().definitionGroup() != one.definitionGroup()) {
            entry = after ? known.higherEntry(entry.getKey()) : known.lowerEntry(entry.getKey());
        }
        return entry == null ? null : entry.getValue();
    }

    private static double median(List<Reading> readings) {
        double[] values = readings.stream().mapToDouble(Reading::value).sorted().toArray();
        int middle = values.length / 2;
        return values.length % 2 == 1 ? values[middle] : (values[middle - 1] + values[middle]) / 2;
    }

    /**
     * What one day hands the next.
     *
     * @param estimate the figure, or null before there's one
     * @param variance P, the square of its ±
     * @param learned whether any sum has counted yet
     */
    private record State(Double estimate, double variance, boolean learned) {
        static final State NOTHING = new State(null, 0, false);
    }

    private static BmrPoint pointOn(LocalDate day, Prior prior, State before, BmrInputs inputs, EngineParams params) {
        int n = params.bmrWindowDays();
        LocalDate windowFrom = day.minusDays(n - 1L);
        Line line = Line.over(inputs, windowFrom, day, params);
        Means means = line == null ? Means.NONE : Means.over(inputs, line.from(), line.to(), params);
        Gap gap = gap(inputs, windowFrom, day, line, means);

        Double implied = line == null ? null : params.bmrKcalPerKg() * line.slope();
        Double observed = gap == Gap.NONE ? Double.valueOf(means.intake() - means.active() - implied) : null;

        // Until a sum has counted, the figure is the starting figure, as it stands that day.
        Double previous = before.learned() || prior == null ? before.estimate() : Double.valueOf(prior.kcal());
        Double weighInsSd = observed == null ? null : Double.valueOf(params.bmrKcalPerKg() * line.slopeSd());
        Double daysSd = observed == null
                ? null
                : Double.valueOf(daySwing(previous, observed, params) * means.standIn(line.days()));
        // The kilos beyond what fat alone could have changed, priced as the sum prices them.
        FastChange fast = line == null ? null : fastChange(inputs.measured(), day, line.fit(), params);
        Double fastSd = observed == null ? null : Double.valueOf(params.bmrKcalPerKg() * fast.beyond() / line.days());
        Double observedSd = observed == null
                ? null
                : Double.valueOf(Math.sqrt(square(weighInsSd) + square(daysSd) + square(fastSd)));
        double start =
                prior == null ? Double.POSITIVE_INFINITY : square(prior.kcal() * params.bmrStartSpreadPct() / 100);
        double variance = previous == null
                ? Double.POSITIVE_INFINITY
                : Math.min(
                        start, (before.learned() ? before.variance() : start) + square(params.bmrDriftPerWeek()) / 7);

        double gain = 0;
        Double estimate = previous;
        boolean learned = before.learned();
        boolean held = false;
        if (observed != null && previous == null) {
            // Nothing to weigh it against: the first sum pinned tightly enough stands as the figure.
            // A looser one waits, since it could be thousands of kcal out.
            if (observedSd <= Math.abs(observed) * FIRST_SUM_SHARE) {
                gain = 1;
                estimate = observed;
                variance = square(observedSd);
                learned = true;
            }
        } else if (observed != null) {
            // Each day's sum shares all but a day of its period with the day before's.
            double noise = square(observedSd) * line.days();
            gain = variance / (variance + noise);
            double away = Math.abs(observed - previous);
            double usual = Math.sqrt(variance + square(weighInsSd));
            if (params.bmrHoldToBand() && away > FADE_SDS * usual) {
                // Further out than the figure's ± and the weigh-ins' usually put it: it counts for
                // less the further out it is, and past HOLD_SDS it's flagged.
                gain *= square(FADE_SDS * usual / away);
                held = away > HOLD_SDS * usual;
            }
            estimate = previous + gain * (observed - previous);
            variance = (1 - gain) * variance;
            learned = true;
        }

        Double bandLow = prior == null ? null : prior.kcal() * params.bmrBandLow();
        Double bandHigh = prior == null ? null : prior.kcal() * params.bmrBandHigh();
        Double estimateSd = estimate == null ? null : Double.valueOf(Math.sqrt(variance));
        return new BmrPoint(
                day,
                windowFrom,
                n,
                line == null ? null : line.from(),
                line == null ? null : line.to(),
                line == null ? null : line.days(),
                means.daysUsed(),
                means.weightSum(),
                means.coverage(),
                means.mix().shares(),
                means.intake(),
                means.active(),
                WeightSource.WEIGH_INS,
                line == null ? 0 : line.readings(),
                line == null ? null : line.swing(),
                line == null ? null : line.start(),
                line == null ? null : line.end(),
                line == null ? null : line.end() - line.start(),
                line == null ? null : line.fit().fastChange(params).fastest(),
                fast,
                implied,
                observed,
                observedSd,
                weighInsSd,
                daysSd,
                fastSd,
                observed,
                held,
                gap,
                prior,
                gain,
                null,
                previous,
                estimate,
                estimateSd,
                confidence(estimate, estimateSd, learned, prior, params),
                line == null ? null : line.trend(),
                bandLow,
                bandHigh,
                plausibility(estimate, prior, bandLow, bandHigh));
    }

    /**
     * The straight line through a period's weigh-ins.
     *
     * @param from the first weigh-in's day, a
     * @param to the last one's, b
     * @param days b − a
     * @param readings how many weigh-ins it's through
     * @param slope kg a day
     * @param slopeSd how far out the slope may be, one standard deviation, kg a day: the change
     *     between two weigh-ins, √2 · σ, over the days between the first and last
     * @param swing σ, how far one weigh-in usually sits from the weight it measures, kg
     * @param start the line at a, kg
     * @param end the line at b, kg
     * @param fit the least-squares fit it's drawn from
     * @param trend how the smoothed weight compares with these weigh-ins
     */
    private record Line(
            LocalDate from,
            LocalDate to,
            int days,
            int readings,
            double slope,
            double slopeSd,
            double swing,
            double start,
            double end,
            Fit fit,
            TrendCheck trend) {

        /** The line for the window ending on {@code day}, or null with fewer than two weigh-ins to draw it through. */
        static Line over(BmrInputs inputs, LocalDate windowFrom, LocalDate day, EngineParams params) {
            List<Reading> used =
                    weighIns(inputs.measured(), windowFrom, day, params).used();
            if (used.size() < 2) {
                return null;
            }
            Fit fit = Fit.through(used);
            double swing = Math.abs(fit.meanW()) * params.bmrWeighInSwingPct() / 100;
            return new Line(
                    fit.from(),
                    fit.to(),
                    fit.days(),
                    used.size(),
                    fit.slope(),
                    Math.sqrt(2) * swing / fit.days(),
                    swing,
                    fit.start(),
                    fit.end(),
                    fit,
                    trendCheck(inputs, used, day, swing));
        }

        /**
         * Whether the smoothed weight sits away from these weigh-ins: every one of them on the same
         * side of it, each by more than a weigh-in's usual swing.
         */
        private static TrendCheck trendCheck(BmrInputs inputs, List<Reading> used, LocalDate day, double swing) {
            Double now = inputs.trend().get(day);
            Double first = inputs.trend().get(used.getFirst().date());
            Double last = inputs.trend().get(used.getLast().date());
            Double change = first == null || last == null ? null : Double.valueOf(last - first);
            double sum = 0;
            int above = 0;
            int below = 0;
            int compared = 0;
            for (Reading reading : used) {
                Double trend = inputs.trend().get(reading.date());
                if (trend == null) {
                    continue;
                }
                double gap = reading.value() - trend;
                sum += gap;
                compared++;
                if (gap > swing) {
                    above++;
                } else if (gap < -swing) {
                    below++;
                }
            }
            if (compared == 0) {
                return new TrendCheck(now, change, null, false);
            }
            boolean off = compared >= TREND_CHECK_READINGS && (above == compared || below == compared);
            return new TrendCheck(now, change, sum / compared, off);
        }
    }

    /**
     * The least-squares line through some weigh-ins, two or more on different days.
     *
     * @param from the first one's day
     * @param to the last one's
     * @param days the days between them
     * @param meanW their mean, kg
     * @param slope kg a day
     * @param start the line on the first day, kg
     */
    private record Fit(LocalDate from, LocalDate to, int days, double meanW, double slope, double start) {

        static Fit through(List<Reading> used) {
            LocalDate from = used.getFirst().date();
            LocalDate to = used.getLast().date();
            int count = used.size();
            double meanT = 0;
            double meanW = 0;
            for (Reading reading : used) {
                meanT += ChronoUnit.DAYS.between(from, reading.date());
                meanW += reading.value();
            }
            meanT /= count;
            meanW /= count;
            double spreadT = 0;
            double together = 0;
            for (Reading reading : used) {
                double t = ChronoUnit.DAYS.between(from, reading.date()) - meanT;
                spreadT += t * t;
                together += t * (reading.value() - meanW);
            }
            double slope = together / spreadT;
            return new Fit(from, to, (int) ChronoUnit.DAYS.between(from, to), meanW, slope, meanW - slope * meanT);
        }

        /** The line on the last day, kg. */
        double end() {
            return start + slope * days;
        }

        /** Its change, set against the most fat alone could have done over the same days. */
        FastChange fastChange(EngineParams params) {
            return new FastChange(
                    from, to, slope * days, params.bmrFastestChangePct() / 100 * Math.abs(meanW) * days / 7.0);
        }
    }

    /**
     * The stretch of weigh-ins that ran furthest ahead of what fat alone could do: the day's own
     * look-back, or an earlier one that shares more than half its days with it (one that ended fewer
     * than N ÷ 2 days ago). Water shed or taken on in a fast change takes days to settle, and it's in
     * every look-back that takes in part of it, so a change that showed stays counted until the
     * look-backs that showed it are mostly behind.
     *
     * <p>Each earlier look-back is read as it would be today, so a weigh-in since left out as a slip
     * or a stray doesn't count. And it counts only when its weigh-ins span {@value #HELD_SPAN_DAYS}
     * days or more: over a few days a weigh-in's own swing runs ahead of anything.
     */
    private static FastChange fastChange(
            NavigableMap<LocalDate, Reading> measured, LocalDate day, Fit own, EngineParams params) {
        int n = params.bmrWindowDays();
        FastChange most = own.fastChange(params);
        List<Reading> used =
                weighIns(measured, day.minusDays(2L * n - 2), day, params).used();
        for (int back = 1; back <= (n - 1) / 2; back++) {
            LocalDate to = day.minusDays(back);
            LocalDate from = to.minusDays(n - 1L);
            List<Reading> within = used.stream()
                    .filter(reading ->
                            !reading.date().isBefore(from) && !reading.date().isAfter(to))
                    .toList();
            if (within.size() < 2) {
                continue;
            }
            Fit fit = Fit.through(within);
            if (fit.days() < HELD_SPAN_DAYS) {
                continue;
            }
            FastChange earlier = fit.fastChange(params);
            if (earlier.beyond() > most.beyond()) {
                most = earlier;
            }
        }
        return most;
    }

    /**
     * The period's days that were logged at the time, weighted: Σ w, the weighted mean intake and
     * active kcal (null with none), how many days were used and where their figures came from.
     */
    private record Means(
            double weightSum, Double intake, Double active, int daysUsed, double coverage, ProvenanceMix mix) {

        static final Means NONE = new Means(0, null, null, 0, 0, ProvenanceMix.NONE);

        /** Over the days from the first weigh-in to the day before the last: the days the change covers. */
        static Means over(BmrInputs inputs, LocalDate from, LocalDate to, EngineParams params) {
            double weightSum = 0;
            double intakeSum = 0;
            double activeSum = 0;
            int daysUsed = 0;
            ProvenanceMix mix = ProvenanceMix.NONE;
            for (DayInput input : inputs.days().subMap(from, true, to, false).values()) {
                double w = input.evidenceWeight(params);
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
            long days = ChronoUnit.DAYS.between(from, to);
            return new Means(
                    weightSum,
                    weightSum > 0 ? intakeSum / weightSum : null,
                    weightSum > 0 ? activeSum / weightSum : null,
                    daysUsed,
                    Math.min(1, weightSum / days),
                    mix);
        }

        /**
         * How loosely the logged days stand for all the period's days, as a share of one day's swing:
         * √(1 ÷ Σw − 1 ÷ days), the spread of a mean taken from some of a fixed set of days. Nothing
         * when every day is logged, and close to one when a single day stands for many.
         */
        double standIn(int days) {
            return weightSum <= 0 ? 0 : Math.sqrt(Math.max(0, 1 / weightSum - 1.0 / days));
        }
    }

    private static Gap gap(BmrInputs inputs, LocalDate windowFrom, LocalDate day, Line line, Means means) {
        if (line == null) {
            boolean one = !inputs.measured().subMap(windowFrom, true, day, true).isEmpty();
            return one ? Gap.ONE_WEIGH_IN : Gap.NO_WEIGH_INS;
        }
        return means.intake() == null ? Gap.NO_COMPLETE_DAYS : Gap.NONE;
    }

    /**
     * δ, how far one day's eating less its activity usually sits from the usual, kcal: {@code
     * bmr.daySwingPct} of the figure the day before, or of the sum itself with no figure yet. It's
     * taken from the figure and not from the days' own mean, so a run of light days doesn't make
     * itself look more certain.
     */
    public static double daySwing(Double previous, double observed, EngineParams params) {
        return Math.abs(previous == null ? observed : previous) * params.bmrDaySwingPct() / 100;
    }

    private static Confidence confidence(
            Double estimate, Double estimateSd, boolean learned, Prior prior, EngineParams params) {
        if (estimate == null) {
            return null;
        }
        if (!learned) {
            return Confidence.STARTING;
        }
        double firm = prior == null
                ? Math.abs(estimate) * FIRM_OF_FIGURE
                : prior.kcal() * params.bmrStartSpreadPct() / 100 * FIRM_SHARE;
        return estimateSd <= firm ? Confidence.FIRM : Confidence.EARLY;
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

    private static double square(double value) {
        return value * value;
    }
}
