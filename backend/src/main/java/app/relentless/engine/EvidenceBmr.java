package app.relentless.engine;

import app.relentless.engine.BmrPoint.Confidence;
import app.relentless.engine.BmrPoint.FastChange;
import app.relentless.engine.BmrPoint.Gap;
import app.relentless.engine.BmrPoint.Plausibility;
import app.relentless.engine.BmrPoint.Segment;
import app.relentless.engine.BmrPoint.TrendCheck;
import app.relentless.engine.BmrPoint.WeightSource;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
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
 * weigh-ins   the measured weigh-ins in those days, one a day; with only one, the one before it too;
 *             kept to the stretches that were logged, and split into runs at any jump (below)
 * slope       the least-squares line through them, kg a day: one slope, each run at its own level
 * days        the days the runs cover, L = Σ L_k, each run from its first weigh-in to its last
 * Ī, Ā        weighted mean intake and active kcal over those days logged at the time
 * sum         Ī − Ā − ρ · slope                                   ρ = bmr.kcalPerKg
 * ± of sum    s = √(s_w² + s_d² + s_f²), from the three things that can put a sum out:
 *   s_w       ρ · √2 · σ ÷ √(Σ L_k²)           σ = bmr.weighInSwingPct % of the weigh-ins' mean;
 *                                              with one run, ÷ L
 *   s_d       δ · √(1 ÷ Σw − 1 ÷ L)            δ = bmr.daySwingPct % of B(d−1); Σw the days logged
 *   s_f       ρ · beyond ÷ L                   beyond = max(0, |change| − fastest), fastest =
 *                                              bmr.fastestChangePct % of the weigh-ins' mean a week:
 *                                              the most over this look-back and those just before
 * R           s² · L ÷ fresh                   fresh = the period's days that weren't in the period
 *                                              of the sum before
 * P⁻          min(τ², P(d−1) + q²)             τ = bmr.startSpreadPct % of the starting figure,
 *                                              q² = bmr.driftPerWeek² ÷ 7
 * K           P⁻ ÷ (P⁻ + R), cut when the sum is too far out to be right (below); 0 when fresh = 0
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
 *   <li><b>The change is set against the days that were logged.</b> The weigh-ins used run from the
 *       last one on or before the first day that counts to the first one after the last ({@link
 *       #loggedStretches}). A weight change measured over three weeks isn't set against one week of
 *       logged eating: people often start logging as they change what they eat, so the weeks before
 *       weren't like the week logged.
 *   <li><b>A few days not logged are stood in for; a long run isn't.</b> Days not logged between
 *       logged ones are taken to be like them, which s_d allows for, in runs of up to {@value
 *       #STAND_IN_DAYS}. A longer run splits the logged days into stretches, each read between its
 *       own weigh-ins, and the run between them is left out: people stop logging when what they eat
 *       changes, so nothing says a fortnight that wasn't logged was like the week that was. (Someone
 *       back after two months, a little heavier, would otherwise have the one day they logged stand
 *       for seventy, and their weight gain read as a lower resting burn.) Before the first logged
 *       day and after the last there are logged days on one side only, so half as many are stood in
 *       for there. When the weigh-ins are too far from the logged days for that, there's no sum.
 *   <li><b>A jump no body makes isn't a weight change.</b> Two weigh-ins in a row further apart
 *       than {@value #STRAY_SWINGS} swings (σ) and a fast real change over the days between ({@link
 *       #jump}) split the weigh-ins into runs: another scale, a different time of day, a figure
 *       typed wrong. The line has one slope and sits at each run's own level, so the change is read
 *       along the runs and never across the jump. A lone weigh-in after a jump waits for the next
 *       one: if that comes back it was a stray, and if it stays the two make a run.
 *   <li><b>Two weigh-ins make a change.</b> With one weigh-in in the window, the one before it is
 *       used too, and the period runs from it. With none in the window, one in all, or none within
 *       reach of another, there's no sum.
 *   <li><b>With no sum the figure holds</b> where it is; nothing pulls it back to the starting
 *       figure. Until a sum has counted, the figure is the starting figure.
 *   <li><b>The starting figure reads the weigh-ins too.</b> Worked out from a profile, it needs a
 *       weight, and that's the middle of the latest week of weigh-ins ({@link #startingWeight}),
 *       never the smoothed weight while there are weigh-ins to read.
 *   <li><b>With no starting figure</b> there's nothing to weigh a sum against, so the first sum
 *       pinned to within {@value #FIRST_SUM_SHARE} of itself becomes the figure: a week and a half
 *       or so between the first and last weigh-in, with every day logged. Until then there's none:
 *       a first few days' sum can be thousands of kcal out. A sum at or below zero never stands,
 *       however tightly it's pinned: no resting burn is.
 *   <li><b>A sum counts by the days it adds.</b> Each day's sum shares all but a day of its period
 *       with the day before's, so it counts as one part in L (the L ÷ fresh in R). A first weigh-in
 *       after a week brings seven days at once, and a period that hasn't moved since the last sum
 *       says nothing new, so the figure moves only on a day that brings something. That holds in a
 *       person's first weeks too, when each day's sum is yesterday's and a day more and could take
 *       its place at full weight. Tried against simulated people, that made a steady person's
 *       figure no nearer the truth (164 kcal out in the first month against 172, and 43 against 41
 *       later), moved it three times as far from one day to the next, and left someone with a
 *       monthly cycle carrying one sum's water for months (97 out later against 72, and out by
 *       1.2 times its ± where this is inside it). Many sums that each count for a little are
 *       steadier than one that counts for a lot.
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
 *       neighbours: two digits swapped, another scale, a weigh-in dressed.
 *   <li><b>How sure the figure is.</b> A starting figure until a person's weigh-ins and logged days
 *       have told it something: until its ± is under {@value #STARTING_SHARE} of the starting
 *       figure's own, or they've moved it more than a third of that ± from the starting figure.
 *       Then an early read; and firm at two thirds of the starting figure's ± or less.
 *   <li><b>Whose figure it is, and when it was last checked.</b> Once it has been an early read
 *       or firm it's the person's own ({@code established}), and stays so: after a long gap its ±
 *       is back to a starting figure's, but it's where their data left it, not a standard estimate.
 *       The last weigh-in of the latest sum that counted is the day it was last checked against
 *       their data, so a figure nothing has moved for a while can say since when.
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

    /**
     * The figure is an early read once its ± is under this share of the starting figure's. Above it,
     * the sums that have counted have told it next to nothing, and it's still a starting figure.
     */
    static final double STARTING_SHARE = 0.95;

    /**
     * And while it sits within this share of the starting figure's ± of the starting figure itself.
     * Further than that (about 5% of the figure), the data has moved it, however loosely it's pinned.
     */
    static final double STARTING_REACH = 1.0 / 3;

    /** The figure is firm once its ± is this share of the starting figure's, or less. */
    static final double FIRM_SHARE = 2.0 / 3;

    /** With no starting figure to compare with: firm once the ± is within this share of the figure. */
    static final double FIRM_OF_FIGURE = 0.10;

    /**
     * An earlier look-back's fast change counts only when its weigh-ins span this many days or more
     * ({@link #fastChange}).
     */
    public static final int HELD_SPAN_DAYS = 7;

    /**
     * Days not logged are stood in for by the logged days around them in runs of up to this many
     * between two logged days, and half as many before the first or after the last, which have
     * logged days on one side only. A week takes in a weekend away or a few days missed; a longer
     * run is more often a holiday, an illness or a diet dropped, and wasn't eaten like the days
     * either side.
     */
    public static final int STAND_IN_DAYS = 7;

    /**
     * The starting figure's weight is the middle of the weigh-ins from this many days, up to the
     * latest one: a week's worth steadies it against one day's water, and is still the weight now.
     */
    public static final int WEIGHT_DAYS = 7;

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
            BmrPoint point = pointOn(day, state, inputs, params);
            points.put(day, point);
            state = new State(
                    point.estimate(),
                    point.estimateSd() == null ? 0 : point.estimateSd() * point.estimateSd(),
                    state.learned() || point.lambda() > 0,
                    point.established(),
                    point.observed() == null ? state.period() : point.segments(),
                    point.checked());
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
     * The weight the starting figure is worked out from on {@code day}, kg, or null with none: the
     * middle (the median) of the weigh-ins the day reads from the {@value #WEIGHT_DAYS} days up to
     * the latest of them. Actuals first, here too: the weight trend can sit a kilo or more from the
     * weigh-ins after a gap or a quick change, and it takes a figure typed wrong at its word, so a
     * starting figure worked out from it would move by something nobody weighed.
     *
     * <p>A latest weigh-in further from the one before it than a body goes in the days between
     * ({@link #jump}) waits for the next one, as it does for the line. With no weigh-in in the days
     * looked back over there's nothing newer to read, and the weight trend, which holds where the
     * last weigh-ins left it, stands in.
     *
     * @param used the weigh-ins the day reads ({@link #weighIns}), oldest first
     */
    static Prior.Weight startingWeight(BmrInputs inputs, List<Reading> used, LocalDate day, EngineParams params) {
        if (used.isEmpty()) {
            return Prior.Weight.ofTrend(inputs.priorWeight(day));
        }
        List<Reading> counted = used;
        if (used.size() >= 2 && jump(used.get(used.size() - 2), used.getLast(), params)) {
            counted = used.subList(0, used.size() - 1);
        }
        LocalDate from = counted.getLast().date().minusDays(WEIGHT_DAYS - 1L);
        List<Reading> latest = counted.stream()
                .filter(reading -> !reading.date().isBefore(from))
                .toList();
        return new Prior.Weight(
                median(latest), latest.getFirst().date(), latest.getLast().date());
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
     * @param established whether the figure has ever been an early read or firm
     * @param period the days the last sum covered, as its line's segments
     * @param checked the last weigh-in of the latest sum that counted, or null
     */
    private record State(
            Double estimate,
            double variance,
            boolean learned,
            boolean established,
            List<Segment> period,
            LocalDate checked) {
        static final State NOTHING = new State(null, 0, false, false, List.of(), null);
    }

    private static BmrPoint pointOn(LocalDate day, State before, BmrInputs inputs, EngineParams params) {
        int n = params.bmrWindowDays();
        LocalDate windowFrom = day.minusDays(n - 1L);
        List<Reading> used =
                weighIns(inputs.measured(), windowFrom, day, params).used();
        Prior prior = Prior.on(day, startingWeight(inputs, used, day, params), inputs.profile(), params);
        Line line = Line.over(inputs, used, day, params);
        Means means = line == null || !line.logged()
                ? Means.NONE
                : Means.over(inputs, line.fit().segments(), params);
        Gap gap = gap(used, line, means);

        Double implied = line == null ? null : params.bmrKcalPerKg() * line.slope();

        // Until a sum has counted, the figure is the starting figure, as it stands that day.
        Double previous = before.learned() || prior == null ? before.estimate() : Double.valueOf(prior.kcal());
        // The kilos beyond what fat alone could have changed, priced as the sum prices them.
        FastChange fast = line == null ? null : fastChange(inputs.measured(), day, line.fit(), params);
        Sum sum = gap == Gap.NONE ? Sum.of(line, means, previous, fast, params) : Sum.NONE;
        int fresh = line == null ? 0 : freshDays(line.fit().segments(), before.period());
        Step step =
                Step.take(previous, varianceBefore(previous, before, prior, params), before, sum, line, fresh, params);
        Double estimate = step.estimate();
        double variance = step.variance();
        double gain = step.gain();
        Double observed = sum.observed();

        Double bandLow = prior == null ? null : prior.kcal() * params.bmrBandLow();
        Double bandHigh = prior == null ? null : prior.kcal() * params.bmrBandHigh();
        Double estimateSd = estimate == null ? null : Double.valueOf(Math.sqrt(variance));
        Confidence confidence = confidence(estimate, estimateSd, step.learned(), prior, params);
        return new BmrPoint(
                day,
                windowFrom,
                n,
                line == null ? null : line.from(),
                line == null ? null : line.to(),
                line == null ? null : line.days(),
                fresh,
                line == null ? List.of() : line.fit().segments(),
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
                line == null ? null : line.fit().change(),
                line == null ? null : line.fit().fastChange(params).fastest(),
                fast,
                implied,
                observed,
                sum.observedSd(),
                sum.weighInsSd(),
                sum.daysSd(),
                sum.fastSd(),
                observed,
                step.held(),
                gap,
                prior,
                gain,
                null,
                previous,
                estimate,
                estimateSd,
                confidence,
                before.established() || confidence == Confidence.EARLY || confidence == Confidence.FIRM,
                gain > 0 ? line.to() : before.checked(),
                line == null ? null : line.trend(),
                bandLow,
                bandHigh,
                plausibility(estimate, prior, bandLow, bandHigh));
    }

    /**
     * P before the day's sum: yesterday's, widened by a day's drift, and never wider than the
     * starting figure's own spread. Unbounded with no figure yet.
     */
    private static double varianceBefore(Double previous, State before, Prior prior, EngineParams params) {
        double start =
                prior == null ? Double.POSITIVE_INFINITY : square(prior.kcal() * params.bmrStartSpreadPct() / 100);
        if (previous == null) {
            return Double.POSITIVE_INFINITY;
        }
        return Math.min(start, (before.learned() ? before.variance() : start) + square(params.bmrDriftPerWeek()) / 7);
    }

    /**
     * The day's sum, eating less activity less what the weight change implies, and how far out it
     * may be, one standard deviation, from each of its three sources. All null when there's no sum.
     *
     * @param weighInsSd from where the weigh-ins put the line
     * @param daysSd from how much the days' eating and activity swing ({@link #daySwing})
     * @param fastSd from kilos that changed faster than fat can
     * @param observedSd the three together
     */
    private record Sum(Double observed, Double weighInsSd, Double daysSd, Double fastSd, Double observedSd) {
        static final Sum NONE = new Sum(null, null, null, null, null);

        /** The sum, for a day whose line runs along logged stretches with eating to set against it. */
        static Sum of(Line line, Means means, Double previous, FastChange fast, EngineParams params) {
            double observed = means.intake() - means.active() - params.bmrKcalPerKg() * line.slope();
            double weighInsSd = params.bmrKcalPerKg() * line.slopeSd();
            double daysSd = daySwing(previous, observed, params) * means.standIn(line.days());
            double fastSd = params.bmrKcalPerKg() * fast.beyond() / line.days();
            return new Sum(
                    observed,
                    weighInsSd,
                    daysSd,
                    fastSd,
                    Math.sqrt(square(weighInsSd) + square(daysSd) + square(fastSd)));
        }
    }

    /**
     * What the day's sum does to the figure: the share of the way it moves the figure toward the sum
     * (K, the gain), and the figure and P after. The figure only ever moves toward the sum, and never
     * past it.
     *
     * @param held the sum was far enough out to be flagged ({@link #HOLD_SDS})
     * @param learned whether any sum has counted by the end of the day
     */
    private record Step(double gain, Double estimate, double variance, boolean learned, boolean held) {

        static Step take(
                Double previous, double variance, State before, Sum sum, Line line, int fresh, EngineParams params) {
            Double observed = sum.observed();
            if (observed == null) {
                return new Step(0, previous, variance, before.learned(), false);
            }
            if (previous == null) {
                // Nothing to weigh it against: the first sum pinned tightly enough stands as the figure.
                // A looser one waits, since it could be thousands of kcal out, and one at or below zero
                // never stands: no resting burn is, so the days aren't logged as they were.
                return observed > 0 && sum.observedSd() <= observed * FIRST_SUM_SHARE
                        ? new Step(1, observed, square(sum.observedSd()), true, false)
                        : new Step(0, null, variance, before.learned(), false);
            }
            // A sum counts by the days it adds to the one before's: a day's sum shares all but a
            // day of its period with yesterday's, and one that adds no day says nothing new.
            double gain = fresh == 0 ? 0 : variance / (variance + square(sum.observedSd()) * line.days() / fresh);
            double away = Math.abs(observed - previous);
            double usual = Math.sqrt(variance + square(sum.weighInsSd()));
            boolean held = false;
            if (params.bmrHoldToBand() && away > FADE_SDS * usual) {
                // Further out than the figure's ± and the weigh-ins' usually put it: it counts for
                // less the further out it is, and past HOLD_SDS it's flagged.
                gain *= square(FADE_SDS * usual / away);
                held = away > HOLD_SDS * usual;
            }
            return new Step(
                    gain,
                    previous + gain * (observed - previous),
                    (1 - gain) * variance,
                    before.learned() || gain > 0,
                    held);
        }
    }

    /**
     * The line through a period's weigh-ins: one straight stretch for each run of them, all with one
     * slope.
     *
     * @param from the first weigh-in on it, day a
     * @param to the last one, b
     * @param days the days its stretches cover: b − a, less any jump between runs
     * @param readings how many weigh-ins it's through
     * @param slope kg a day
     * @param slopeSd how far out the slope may be, one standard deviation, kg a day: the change
     *     between two weigh-ins, √2 · σ, over the days between a stretch's first and last
     * @param swing σ, how far one weigh-in usually sits from the weight it measures, kg
     * @param start the line at a, kg
     * @param end the line at b, kg
     * @param fit the least-squares fit it's drawn from
     * @param trend how the smoothed weight compares with these weigh-ins
     * @param logged whether it runs along stretches that were logged, so there's eating to set its
     *     change against. When no such stretch could be found it's drawn through all the weigh-ins,
     *     so the weight change can still be seen, and there's no sum
     * @param anyLogged whether any day between the first weigh-in and the last was logged at the time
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
            TrendCheck trend,
            boolean logged,
            boolean anyLogged) {

        /**
         * The line for the day's weigh-ins, or null when no run of them has two to draw it through.
         *
         * @param used the weigh-ins the day reads ({@link EvidenceBmr#weighIns})
         */
        static Line over(BmrInputs inputs, List<Reading> used, LocalDate day, EngineParams params) {
            if (used.size() < 2) {
                return null;
            }
            Stretches stretches = loggedStretches(used, inputs.days(), params);
            List<List<Reading>> runs = stretches.runs(params);
            if (runs.isEmpty()) {
                return null;
            }
            Fit fit = Fit.through(runs);
            double swing = Math.abs(fit.meanW()) * params.bmrWeighInSwingPct() / 100;
            List<Reading> onLine = runs.stream().flatMap(List::stream).toList();
            return new Line(
                    fit.from(),
                    fit.to(),
                    fit.days(),
                    onLine.size(),
                    fit.slope(),
                    Math.sqrt(2) * swing / fit.reach(),
                    swing,
                    fit.segments().getFirst().start(),
                    fit.segments().getLast().end(),
                    fit,
                    trendCheck(inputs, onLine, fit.segments(), day, swing),
                    !stretches.logged().isEmpty(),
                    stretches.anyLogged());
        }

        /**
         * Whether the smoothed weight sits away from these weigh-ins: every one of them on the same
         * side of it, each by more than a weigh-in's usual swing. Its change is taken along the same
         * stretches as theirs.
         */
        private static TrendCheck trendCheck(
                BmrInputs inputs, List<Reading> used, List<Segment> segments, LocalDate day, double swing) {
            Double now = inputs.trend().get(day);
            Double change = 0.0;
            for (Segment segment : segments) {
                Double first = inputs.trend().get(segment.from());
                Double last = inputs.trend().get(segment.to());
                change = change == null || first == null || last == null ? null : Double.valueOf(change + last - first);
            }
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
     * The weigh-ins around the days that count, as the stretches a weight change can be set against.
     *
     * <p>The days logged at the time, between the first weigh-in and the last, are taken in runs with
     * no more than {@link #STAND_IN_DAYS} days not logged between one and the next. Each run's
     * stretch is the weigh-ins from the last one on or before its first day to the first one after
     * its last: a weight change is set only against days that were logged, so it isn't stretched
     * back over the weeks of weigh-ins before someone starts logging what they eat, on past the last
     * day they did, or across a fortnight they didn't. When the nearest weigh-in is more than half
     * {@code STAND_IN_DAYS} from the logged days, the stretch starts or ends at the next one in, and
     * with no two weigh-ins that close around logged days the run has no stretch.
     *
     * @param logged the stretches, oldest first, each two weigh-ins or more
     * @param all every weigh-in the day reads
     * @param anyLogged whether any day between the first weigh-in and the last counts
     */
    private record Stretches(List<List<Reading>> logged, List<Reading> all, boolean anyLogged) {

        /**
         * The runs the line goes through: those of the logged stretches, or with none, of all the
         * weigh-ins, so the weight change can still be seen when there's nothing to set it against.
         */
        List<List<Reading>> runs(EngineParams params) {
            if (logged.isEmpty()) {
                return EvidenceBmr.runs(all, params);
            }
            List<List<Reading>> runs = new ArrayList<>();
            for (List<Reading> stretch : logged) {
                runs.addAll(EvidenceBmr.runs(stretch, params));
            }
            return runs;
        }
    }

    private static Stretches loggedStretches(
            List<Reading> used, NavigableMap<LocalDate, DayInput> days, EngineParams params) {
        List<LocalDate> counted = new ArrayList<>();
        for (DayInput input : days.subMap(
                        used.getFirst().date(), true, used.getLast().date(), false)
                .values()) {
            if (input.evidenceWeight(params) > 0) {
                counted.add(input.date());
            }
        }
        List<List<Reading>> stretches = new ArrayList<>();
        int first = 0;
        for (int i = 1; i <= counted.size(); i++) {
            boolean ends = i == counted.size()
                    || ChronoUnit.DAYS.between(counted.get(i - 1), counted.get(i)) - 1 > STAND_IN_DAYS;
            if (ends) {
                List<Reading> stretch = stretch(used, counted.subList(first, i));
                if (!stretch.isEmpty()) {
                    stretches.add(stretch);
                }
                first = i;
            }
        }
        return new Stretches(stretches, used, !counted.isEmpty());
    }

    /**
     * The weigh-ins around one run of logged days, or none when no two are close enough around them:
     * from the last weigh-in on or before the run's first day to the first one after its last, each
     * moved in to the next weigh-in while more than half {@link #STAND_IN_DAYS} days not logged
     * would lead or end the stretch.
     */
    private static List<Reading> stretch(List<Reading> used, List<LocalDate> logged) {
        // In days, as the counts it's set against are: one width on both sides of each comparison.
        long edge = STAND_IN_DAYS / 2;
        int from = 0;
        for (int i = 0; i < used.size(); i++) {
            if (!used.get(i).date().isAfter(logged.getFirst())) {
                from = i;
            }
        }
        while (from < used.size() && leading(used.get(from).date(), logged) > edge) {
            from++;
        }
        int to = used.size() - 1;
        for (int i = used.size() - 1; i >= 0; i--) {
            if (used.get(i).date().isAfter(logged.getLast())) {
                to = i;
            }
        }
        while (to >= 0 && trailing(used.get(to).date(), logged) > edge) {
            to--;
        }
        if (from >= to) {
            return List.of();
        }
        // A logged day has to lie inside it: two weigh-ins in a gap between logged days close around none.
        LocalDate start = used.get(from).date();
        LocalDate end = used.get(to).date();
        boolean any = logged.stream().anyMatch(day -> !day.isBefore(start) && day.isBefore(end));
        return any ? used.subList(from, to + 1) : List.of();
    }

    /** The days not logged from a weigh-in to the first logged day on or after it. */
    private static long leading(LocalDate weighIn, List<LocalDate> logged) {
        for (LocalDate day : logged) {
            if (!day.isBefore(weighIn)) {
                return ChronoUnit.DAYS.between(weighIn, day);
            }
        }
        return Long.MAX_VALUE;
    }

    /** The days not logged between the last logged day before a weigh-in and the weigh-in. */
    private static long trailing(LocalDate weighIn, List<LocalDate> logged) {
        for (int i = logged.size() - 1; i >= 0; i--) {
            if (logged.get(i).isBefore(weighIn)) {
                return ChronoUnit.DAYS.between(logged.get(i), weighIn) - 1;
            }
        }
        return Long.MAX_VALUE;
    }

    /** Where a weigh-in the day reads stands with the line its weight change is read along. */
    public enum Place {
        /** The line goes through it: it's in a run of two or more, in a stretch that was logged. */
        ON_LINE,
        /**
         * In a stretch that was logged, with a jump between it and the weigh-in either side, so no
         * line goes through it. The latest one waits for the next: if that stays, the two make a run.
         */
        APART,
        /** Outside every stretch that was logged: before the first, after the last, or between two. */
        NOT_LOGGED
    }

    /** One of the weigh-ins a day reads, with where it stands. */
    public record Placed(Reading reading, Place place) {}

    /**
     * Each weigh-in the sum for {@code day} reads ({@link #weighIns}'s {@code used}), oldest first,
     * with where it stands: on the line, set apart from it by a jump, or outside the stretches that
     * were logged. With fewer than two there's no line for any to be on, and each is apart. When no
     * stretch was logged the line is drawn through them all, and none is outside one.
     *
     * @param measured each date's measured weigh-in ({@link BmrInputs#measured})
     * @param days each date's inputs ({@link BmrInputs#days})
     */
    public static List<Placed> placed(
            NavigableMap<LocalDate, Reading> measured,
            NavigableMap<LocalDate, DayInput> days,
            LocalDate day,
            EngineParams params) {
        List<Reading> used = weighIns(measured, day, params).used();
        if (used.size() < 2) {
            return used.stream()
                    .map(reading -> new Placed(reading, Place.APART))
                    .toList();
        }
        Stretches stretches = loggedStretches(used, days, params);
        Set<LocalDate> onLine = new HashSet<>();
        for (List<Reading> run : stretches.runs(params)) {
            run.forEach(reading -> onLine.add(reading.date()));
        }
        Set<LocalDate> inStretch = new HashSet<>();
        for (List<Reading> stretch : stretches.logged().isEmpty() ? List.of(used) : stretches.logged()) {
            stretch.forEach(reading -> inStretch.add(reading.date()));
        }
        List<Placed> placed = new ArrayList<>();
        for (Reading reading : used) {
            Place place = onLine.contains(reading.date())
                    ? Place.ON_LINE
                    : inStretch.contains(reading.date()) ? Place.APART : Place.NOT_LOGGED;
            placed.add(new Placed(reading, place));
        }
        return placed;
    }

    /**
     * The weigh-ins, oldest first, as runs with no jump inside them: a new run starts wherever one
     * weigh-in is further from the one before it than a body goes in the days between ({@link
     * #jump}). Only runs of two or more are returned: one weigh-in on its own shows no change.
     */
    static List<List<Reading>> runs(List<Reading> used, EngineParams params) {
        List<List<Reading>> runs = new ArrayList<>();
        List<Reading> run = new ArrayList<>();
        for (Reading reading : used) {
            if (!run.isEmpty() && jump(run.getLast(), reading, params)) {
                if (run.size() >= 2) {
                    runs.add(run);
                }
                run = new ArrayList<>();
            }
            run.add(reading);
        }
        if (run.size() >= 2) {
            runs.add(run);
        }
        return runs;
    }

    /**
     * Whether two weigh-ins in a row are further apart than a body goes in the days between: more
     * than {@link #STRAY_SWINGS} swings and a fast real change over those days, the distance that
     * makes a weigh-in a stray when it's that far from both its neighbours. A stray comes back; a
     * jump stays, so it's another scale, a different time of day, or weight that isn't body fat.
     */
    public static boolean jump(Reading before, Reading after, EngineParams params) {
        double level = (Math.abs(before.value()) + Math.abs(after.value())) / 2;
        double reach = STRAY_SWINGS * level * params.bmrWeighInSwingPct() / 100
                + params.bmrFastestChangePct()
                        / 100
                        * level
                        * ChronoUnit.DAYS.between(before.date(), after.date())
                        / 7.0;
        return Math.abs(after.value() - before.value()) > reach;
    }

    /**
     * The least-squares line through runs of weigh-ins, each of two or more on different days: one
     * slope for all of them, and each run at its own level. With one run it's the ordinary line.
     *
     * @param from the first weigh-in's day
     * @param to the last one's
     * @param days the days the runs cover: each one's first weigh-in to its last, added up
     * @param reach √ of the runs' lengths squared and added, days: what one run of the same pull on
     *     the slope would span. With one run it's {@code days}
     * @param meanW the weigh-ins' mean, kg
     * @param slope kg a day
     * @param segments the line along each run
     */
    private record Fit(
            LocalDate from, LocalDate to, int days, double reach, double meanW, double slope, List<Segment> segments) {

        static Fit through(List<List<Reading>> runs) {
            double spreadT = 0;
            double together = 0;
            double sumW = 0;
            int count = 0;
            int days = 0;
            double reachSquared = 0;
            double[] meanTs = new double[runs.size()];
            double[] meanWs = new double[runs.size()];
            for (int k = 0; k < runs.size(); k++) {
                List<Reading> run = runs.get(k);
                LocalDate first = run.getFirst().date();
                for (Reading reading : run) {
                    meanTs[k] += ChronoUnit.DAYS.between(first, reading.date());
                    meanWs[k] += reading.value();
                }
                meanTs[k] /= run.size();
                meanWs[k] /= run.size();
                for (Reading reading : run) {
                    double t = ChronoUnit.DAYS.between(first, reading.date()) - meanTs[k];
                    spreadT += t * t;
                    together += t * (reading.value() - meanWs[k]);
                }
                int length = (int) ChronoUnit.DAYS.between(first, run.getLast().date());
                days += length;
                reachSquared += (double) length * length;
                sumW += meanWs[k] * run.size();
                count += run.size();
            }
            double slope = together / spreadT;
            List<Segment> segments = new ArrayList<>();
            for (int k = 0; k < runs.size(); k++) {
                List<Reading> run = runs.get(k);
                LocalDate first = run.getFirst().date();
                LocalDate last = run.getLast().date();
                double start = meanWs[k] - slope * meanTs[k];
                segments.add(new Segment(first, last, start, start + slope * ChronoUnit.DAYS.between(first, last)));
            }
            return new Fit(
                    segments.getFirst().from(),
                    segments.getLast().to(),
                    days,
                    Math.sqrt(reachSquared),
                    sumW / count,
                    slope,
                    List.copyOf(segments));
        }

        /** The change along the line over its days, kg. */
        double change() {
            return slope * days;
        }

        /** Its change, set against the most fat alone could have done over the same days. */
        FastChange fastChange(EngineParams params) {
            return new FastChange(
                    from, to, days, change(), params.bmrFastestChangePct() / 100 * Math.abs(meanW) * days / 7.0);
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
     * or a stray doesn't count, and nor does a jump between runs. And it counts only when its
     * weigh-ins cover {@value #HELD_SPAN_DAYS} days or more: over a few days a weigh-in's own swing
     * runs ahead of anything.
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
            List<List<Reading>> within = runs(
                    used.stream()
                            .filter(reading -> !reading.date().isBefore(from)
                                    && !reading.date().isAfter(to))
                            .toList(),
                    params);
            if (within.isEmpty()) {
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
     * How many of a period's days weren't in the period of the sum before it. A sum counts by the
     * days it adds: one new day of twenty is a twentieth of a fresh sum, a first weigh-in after
     * weeks away brings all its days at once, and a period that hasn't moved adds nothing.
     */
    private static int freshDays(List<Segment> period, List<Segment> before) {
        int fresh = 0;
        for (Segment segment : period) {
            for (LocalDate day = segment.from(); day.isBefore(segment.to()); day = day.plusDays(1)) {
                LocalDate one = day;
                fresh += before.stream().noneMatch(earlier -> earlier.covers(one)) ? 1 : 0;
            }
        }
        return fresh;
    }

    /**
     * The period's days that were logged at the time, weighted: Σ w, the weighted mean intake and
     * active kcal (null with none), how many days were used and where their figures came from.
     */
    private record Means(
            double weightSum, Double intake, Double active, int daysUsed, double coverage, ProvenanceMix mix) {

        static final Means NONE = new Means(0, null, null, 0, 0, ProvenanceMix.NONE);

        /** Over the days the line's stretches cover: each one's first weigh-in to the day before its last. */
        static Means over(BmrInputs inputs, List<Segment> segments, EngineParams params) {
            double weightSum = 0;
            double intakeSum = 0;
            double activeSum = 0;
            int daysUsed = 0;
            long days = 0;
            ProvenanceMix mix = ProvenanceMix.NONE;
            for (Segment segment : segments) {
                days += segment.days();
                for (DayInput input : inputs.days()
                        .subMap(segment.from(), true, segment.to(), false)
                        .values()) {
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
            }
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

    private static Gap gap(List<Reading> used, Line line, Means means) {
        if (line == null) {
            return used.isEmpty() ? Gap.NO_WEIGH_INS : used.size() == 1 ? Gap.ONE_WEIGH_IN : Gap.JUMP;
        }
        if (!line.logged()) {
            return line.anyLogged() ? Gap.LOGGED_APART : Gap.NO_COMPLETE_DAYS;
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
        if (prior == null) {
            return estimateSd <= Math.abs(estimate) * FIRM_OF_FIGURE ? Confidence.FIRM : Confidence.EARLY;
        }
        double start = prior.kcal() * params.bmrStartSpreadPct() / 100;
        boolean loose = estimateSd > start * STARTING_SHARE;
        boolean near = Math.abs(estimate - prior.kcal()) <= start * STARTING_REACH;
        if (loose && near) {
            return Confidence.STARTING;
        }
        return estimateSd <= start * FIRM_SHARE ? Confidence.FIRM : Confidence.EARLY;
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
