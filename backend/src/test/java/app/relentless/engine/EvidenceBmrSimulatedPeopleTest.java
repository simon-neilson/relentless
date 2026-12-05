package app.relentless.engine;

import static app.relentless.engine.Days.closed;
import static app.relentless.engine.Days.day;
import static app.relentless.engine.Days.weighIn;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.engine.BmrPoint.Confidence;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Estimated BMR, {@code evidence} (SPEC §5.3, §5.7), against simulated people whose true resting
 * burn is known, so what the method says can be set against what's so. It checks what a person
 * leans on: that a give or take is honest (the truth is inside it about as often as it says), that
 * the figure ends up near the truth, and that the things that go wrong in real logs (a monthly
 * cycle's water, a new scale, logging that starts with a diet) don't carry it off. Every person is
 * made up, and the same seeds give the same people on every run.
 *
 * <p>A simulated person eats and moves a different amount each day, and their body weight follows
 * from that and their true resting burn at 7,700 kcal a kg. What the scale shows is that weight plus
 * water, which wanders about half a percent of body weight and takes a few days to settle, plus a
 * little scatter from the scale itself. A {@link Kind} adds what makes one person's logs harder to
 * read than another's.
 */
class EvidenceBmrSimulatedPeopleTest {

    private static final int PEOPLE = 40;
    private static final int DAYS = 150;
    private static final double KCAL_PER_KG = 7700;

    /** Everyone's starting figure, whatever their true resting burn: about 10% out, as a formula's is. */
    private static final double STARTING_FIGURE = 2000;

    /** The look-back people get unless they change it. */
    private static final int USUAL = TestParams.defaults().bmrWindowDays();

    private final EvidenceBmr bmr = new EvidenceBmr();

    /**
     * What kind of person, beyond the usual. Each field is one general thing that can put a figure
     * out; none is any particular person.
     */
    private static final class Kind {
        /** The share of a day's water still there the next day. */
        private double carried = 0.6;

        /** How far a monthly cycle moves the water each way, kg, and how long the cycle is. */
        private double cycleKg;

        private double cycleDays = 28;

        /** How far the true resting burn wanders in a week, kcal. */
        private double driftAWeek;

        /** They log one day in this many, picked at random, and weigh in every so many days. */
        private int logsOneIn = 1;

        private int weighsEvery = 1;

        /** The day they start eating less and logging; they weigh in from day 0. */
        private int startsOn;

        /** How much less a day they eat from then on, kcal, and the water they shed as it starts. */
        private double eatsLess;

        private double shedsKg;

        /** The day their scale changes, or -1, and how much heavier it reads, % of their weight. */
        private int newScaleOn = -1;

        private double newScalePct;

        /** The days they're away, logging nothing: from this day until that one, or -1. */
        private int awayFrom = -1;

        private int awayUntil = -1;

        /** How much more a day they eat while away, kcal, and whether they still weigh in. */
        private double awayEatsMore;

        private boolean awayWeighsIn;

        static Kind steady() {
            return new Kind();
        }

        Kind carrying(double share) {
            carried = share;
            return this;
        }

        Kind cycling(double kg, double days) {
            cycleKg = kg;
            cycleDays = days;
            return this;
        }

        Kind drifting(double kcalAWeek) {
            driftAWeek = kcalAWeek;
            return this;
        }

        Kind loggingOneIn(int days) {
            logsOneIn = days;
            return this;
        }

        Kind weighingEvery(int days) {
            weighsEvery = days;
            return this;
        }

        Kind startingADiet(int on, double less, double sheds) {
            startsOn = on;
            eatsLess = less;
            shedsKg = sheds;
            return this;
        }

        Kind changingScale(int on, double pct) {
            newScaleOn = on;
            newScalePct = pct;
            return this;
        }

        Kind away(int from, int until, double eatsMore, boolean weighsIn) {
            awayFrom = from;
            awayUntil = until;
            awayEatsMore = eatsMore;
            awayWeighsIn = weighsIn;
            return this;
        }
    }

    /**
     * @param truth the person's true resting burn each day, kcal
     * @param days the days they logged: what they ate and their active burn
     * @param weighIns what the scale showed on the mornings they weighed in
     */
    private record Person(double[] truth, List<DayInput> days, List<Reading> weighIns) {}

    /** How far out something was, set against how far out it said it might be. */
    private static final class Honesty {
        private double squares;
        private double errors;
        private double leaning;
        private int inside;
        private int count;

        void add(double error, double giveOrTake) {
            double z = error / giveOrTake;
            squares += z * z;
            errors += error * error;
            leaning += z;
            inside += Math.abs(z) <= 1 ? 1 : 0;
            count++;
        }

        /** The typical error as a multiple of the stated give or take: 1 is honest, more is too sure. */
        double ratio() {
            return Math.sqrt(squares / count);
        }

        /** The typical error, kcal. */
        double typical() {
            return Math.sqrt(errors / count);
        }

        /** Which way the errors lean, in give or takes: 0 when as many are high as low. */
        double lean() {
            return leaning / count;
        }

        /** The share of times the truth was inside the give or take: about two in three when honest. */
        double within() {
            return (double) inside / count;
        }
    }

    /** The figure's honesty over three stretches of a person's time logging. */
    private record Figure(Honesty firstMonth, Honesty secondMonth, Honesty later) {
        Figure() {
            this(new Honesty(), new Honesty(), new Honesty());
        }

        List<Honesty> all() {
            return List.of(firstMonth, secondMonth, later);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {7, 14, 21, 28, 42})
    void whatTheDaysSayIsOutByAboutItsGiveOrTakeWhateverTheLookBack(int lookBack) {
        Honesty sum = sums(Kind.steady(), lookBack);

        // Counted as independent readings, the weigh-ins made a sum look about twice as sure as it is.
        assertThat(sum.ratio()).isBetween(0.7, 1.25);
        assertThat(sum.within()).isBetween(0.55, 0.85);
    }

    @ParameterizedTest
    @ValueSource(ints = {14, 21, 28})
    void aFewLoggedDaysStandInForTheRestWithinTheirGiveOrTake(int lookBack) {
        Honesty sum = sums(Kind.steady().loggingOneIn(3), lookBack);
        // The give or take allows for the days that weren't logged: wider, and still about right.
        assertThat(sum.ratio()).isBetween(0.7, 1.2);
    }

    @ParameterizedTest
    @ValueSource(ints = {14, 21, 28})
    void weeklyWeighInsAreStillHonest(int lookBack) {
        Honesty sum = sums(Kind.steady().weighingEvery(7), lookBack);
        assertThat(sum.ratio()).isBetween(0.7, 1.25);
    }

    @Test
    void theFigureIsNeverSurerThanItShouldBe() {
        Map<String, Kind> kinds = new LinkedHashMap<>();
        kinds.put("steady", Kind.steady());
        kinds.put("water that takes a fortnight to settle", Kind.steady().carrying(0.9));
        kinds.put("a resting burn that drifts", Kind.steady().drifting(40));
        kinds.put("logs one day in three", Kind.steady().loggingOneIn(3));
        kinds.put("logs one day in seven", Kind.steady().loggingOneIn(7));
        kinds.put("weighs in weekly", Kind.steady().weighingEvery(7));
        kinds.put(
                "weighs in weekly, logs one day in three",
                Kind.steady().weighingEvery(7).loggingOneIn(3));
        kinds.put("starts a diet and sheds water", Kind.steady().startingADiet(30, 500, 1.2));
        kinds.put("starts a hard diet and sheds more", Kind.steady().startingADiet(30, 800, 2.0));

        kinds.forEach((name, kind) -> {
            for (Honesty stretch : figure(kind, USUAL).all()) {
                // Its give or take holds the truth more often than two times in three for every
                // kind: it errs towards saying less than it knows, never more.
                assertThat(stretch.ratio()).as(name).isBetween(0.25, 1.0);
                assertThat(stretch.within()).as(name).isGreaterThan(0.7);
            }
        });
    }

    @Test
    void theFigureEndsUpNearTheTruth() {
        Figure figure = figure(Kind.steady(), USUAL);
        double start = startingFiguresError(Kind.steady());

        // From the first weeks it's closer to each person's truth than their starting figure was,
        // by the second month about twice as close, and after that about four times.
        assertThat(figure.firstMonth().typical()).isLessThan(start);
        assertThat(figure.secondMonth().typical()).isLessThan(start * 0.55);
        assertThat(figure.later().typical()).isLessThan(start * 0.3);
    }

    @Test
    void aRestingBurnThatDriftsIsFollowed() {
        Honesty figure = figure(Kind.steady().drifting(40), USUAL).later();
        Honesty held = new Honesty();
        for (int who = 0; who < PEOPLE; who++) {
            Person person = person(who, Kind.steady().drifting(40));
            for (int n = 60; n < DAYS; n++) {
                held.add(STARTING_FIGURE - person.truth()[n], STARTING_FIGURE * 0.15);
            }
        }

        // A true resting burn that wanders 40 kcal a week is a long way from where it started by
        // the third month. The figure goes with it.
        assertThat(figure.typical()).isLessThan(held.typical() * 0.5);
    }

    @Test
    void aMonthlyCyclesWaterIsWhereASumIsTooSureAndTheFigureStillIsnt() {
        // Water that comes and goes over a month, 0.8 kg each way, can't be told from fat inside
        // the days one sum looks back over. That's the limit SPEC §5.3 states: the sum is out by
        // nearly twice what it says. If this ever comes down, so should the limit.
        Honesty sum = sums(Kind.steady().cycling(0.8, 28), USUAL);
        assertThat(sum.ratio()).isBetween(1.4, 2.3);

        // The figure takes sums over many phases of the cycle, so it stays honest and gets there.
        double start = startingFiguresError(Kind.steady());
        for (double days : new double[] {24, 28, 32, 35}) {
            Figure figure = figure(Kind.steady().cycling(0.8, days), USUAL);
            for (Honesty stretch : figure.all()) {
                assertThat(stretch.ratio()).as("a %s-day cycle", days).isLessThan(1.1);
            }
            assertThat(figure.later().typical()).as("a %s-day cycle", days).isLessThan(start * 0.8);
        }
    }

    @Test
    void lookingBackFourWeeksTakesInAWholeMonthlyCycle() {
        // Why the look-back is four weeks unless a person changes it: over two or three weeks a
        // monthly cycle's water is mostly rising or mostly falling, and over four it has done both.
        double two = figure(Kind.steady().cycling(0.8, 28), 14).later().typical();
        double three = figure(Kind.steady().cycling(0.8, 28), 21).later().typical();
        double four = figure(Kind.steady().cycling(0.8, 28), 28).later().typical();
        assertThat(four).isLessThan(three * 0.6);
        assertThat(three).isLessThan(two);

        // And it costs a steady person nothing.
        double steadyThree = figure(Kind.steady(), 21).later().typical();
        double steadyFour = figure(Kind.steady(), 28).later().typical();
        assertThat(steadyFour).isLessThan(steadyThree * 1.1);
    }

    @Test
    void startingToLogAsADietStartsIsntSetAgainstTheWeeksBefore() {
        // Thirty days of weigh-ins at a steady weight with nothing logged, then 500 kcal a day
        // less, logged from that day on. The weeks before weren't like the days logged, so the
        // weight change is read from the first logged day and not across them. Which way the sums
        // lean takes more people to see than the rest does.
        Honesty firstWeeks = new Honesty();
        for (int who = 0; who < 5 * PEOPLE; who++) {
            Person person = person(who, Kind.steady().startingADiet(30, 500, 0));
            run(person, USUAL).forEach((date, point) -> {
                int n = dayNumber(date);
                if (point.observed() == null) {
                    return;
                }
                assertThat(point.periodFrom()).isAfterOrEqualTo(day(30));
                if (n >= 33 && n < 58) {
                    firstWeeks.add(point.observed() - person.truth()[n], point.observedSd());
                }
            });
        }

        // Stretched over the flat weeks before, a week of logged days would read about 370 low:
        // one of its own give or takes. Read from the first logged day, the sums lean neither way.
        assertThat(firstWeeks.ratio()).isBetween(0.7, 1.2);
        assertThat(Math.abs(firstWeeks.lean())).isLessThan(0.1);
    }

    @Test
    void waterShedAsADietStartsIsAllowedFor() {
        // The same start, shedding 1.2 kg of water in the first days. Every sum with that water in
        // it reads high, and says so: its give or take is wide enough to hold the truth as often as
        // usual, and the figure isn't carried off.
        Honesty firstWeeks = new Honesty();
        for (int who = 0; who < PEOPLE; who++) {
            Person person = person(who, Kind.steady().startingADiet(30, 500, 1.2));
            run(person, USUAL).forEach((date, point) -> {
                int n = dayNumber(date);
                if (point.observed() != null && n >= 37 && n < 58) {
                    firstWeeks.add(point.observed() - person.truth()[n], point.observedSd());
                }
            });
        }
        Figure figure = figure(Kind.steady().startingADiet(30, 500, 1.2), USUAL);

        assertThat(firstWeeks.lean()).isGreaterThan(0.25);
        assertThat(firstWeeks.ratio()).isLessThan(1.25);
        assertThat(figure.firstMonth().typical()).isLessThan(startingFiguresError(Kind.steady()));
    }

    @ParameterizedTest
    @ValueSource(doubles = {5, -5})
    void aNewScaleIsntReadAsAWeightChange(double pct) {
        // From day 60 the scale reads 5% of body weight heavier, or lighter: no body does that
        // overnight, so the change is read either side of the jump and never across it. Each person
        // is set against themselves with no change of scale.
        Honesty sums = new Honesty();
        Honesty changed = new Honesty();
        Honesty same = new Honesty();
        for (int who = 0; who < PEOPLE; who++) {
            Person person = person(who, Kind.steady().changingScale(60, pct));
            NavigableMap<LocalDate, BmrPoint> with = run(person, USUAL);
            NavigableMap<LocalDate, BmrPoint> without = run(person(who, Kind.steady()), USUAL);
            for (int n = 60; n < 60 + 2 * USUAL; n++) {
                BmrPoint point = with.get(day(n));
                assertThat(point.held()).as("day %s", n).isFalse();
                // While two or more of the old scale's weigh-ins are still in the look-back.
                if (n > 60 && n < 60 + USUAL - 2) {
                    assertThat(point.segments()).as("day %s", n).hasSize(2);
                    sums.add(point.observed() - person.truth()[n], point.observedSd());
                }
                changed.add(point.estimate() - person.truth()[n], point.estimateSd());
                same.add(
                        without.get(day(n)).estimate() - person.truth()[n],
                        without.get(day(n)).estimateSd());
            }
        }

        // Read across the jump it would be 4.5 kg in four weeks at 90 kg: over 1,200 kcal a day.
        // Read either side, a sum is looser while the line is in two parts, says so, and leans
        // neither way; and the figure is as near the truth as it would have been.
        assertThat(sums.ratio()).isBetween(0.7, 1.25);
        assertThat(Math.abs(sums.lean())).isLessThan(0.3);
        assertThat(changed.typical()).isLessThan(same.typical() * 1.4);
        assertThat(changed.ratio()).isLessThan(1.0);
    }

    @Test
    void aStepSmallerThanAJumpCountsForLittle() {
        // A scale that reads 1.5% heavier is within what water does overnight, so it can't be told
        // from a real gain and is read as one while it's in the look-back: a sum about 400 kcal a
        // day low. The limit SPEC §5.3 states. A sum that far out counts for less, so a figure two
        // months of data have pinned moves about 100, inside its own give or take, and 180 for the
        // person it moves most.
        Honesty shift = new Honesty();
        Honesty after = new Honesty();
        double worst = 0;
        for (int who = 0; who < PEOPLE; who++) {
            NavigableMap<LocalDate, BmrPoint> same = run(person(who, Kind.steady()), USUAL);
            NavigableMap<LocalDate, BmrPoint> changed =
                    run(person(who, Kind.steady().changingScale(60, 1.5)), USUAL);
            for (int n = 60; n < DAYS; n++) {
                BmrPoint with = changed.get(day(n));
                double moved = with.estimate() - same.get(day(n)).estimate();
                (n < 60 + USUAL ? shift : after).add(moved, with.estimateSd());
                worst = Math.max(worst, Math.abs(moved));
            }
        }

        assertThat(shift.typical()).isLessThan(120);
        assertThat(worst).isLessThan(220);
        assertThat(shift.ratio()).isLessThan(1.0);
        // It's slow to come back: weeks after the step has left the look-back, most of it is still
        // there, wearing off at the pace the figure learns anything.
        assertThat(after.typical()).isLessThan(shift.typical());
    }

    @Test
    void howLongItTakesToBecomeAPersonsOwn() {
        // What the sheet tells people to expect. Weighing in and logging every day: an early read
        // in about a week and a half, and firm in about four weeks.
        int[] early = daysUntil(Kind.steady(), point -> point.confidence() != Confidence.STARTING);
        int[] firm = daysUntil(Kind.steady(), point -> point.confidence() == Confidence.FIRM);
        assertThat(early[0]).isGreaterThanOrEqualTo(6);
        assertThat(early[2]).isLessThanOrEqualTo(12);
        assertThat(firm[0]).isGreaterThanOrEqualTo(20);
        assertThat(firm[1]).isBetween(24, 31);
        assertThat(firm[2]).isLessThanOrEqualTo(36);

        // Logging one day in three takes about a week and a half longer to firm, and weekly
        // weigh-ins the same four weeks as daily ones.
        int[] sparseFirm = daysUntil(Kind.steady().loggingOneIn(3), point -> point.confidence() == Confidence.FIRM);
        int[] weeklyFirm = daysUntil(Kind.steady().weighingEvery(7), point -> point.confidence() == Confidence.FIRM);
        assertThat(sparseFirm[1]).isBetween(32, 42);
        assertThat(weeklyFirm[1]).isBetween(21, 35);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void timeAwayIsntFilledInFromTheDaysAround(boolean weighsIn) {
        // Three weeks away from day 60, logging nothing and eating 500 kcal a day more: about
        // 1.4 kg. Stood in for by the logged days around them, those weeks would turn that weight
        // into a resting burn about 370 lower for a month. A run of more than a week with nothing
        // logged is left out instead, so the sums after it lean neither way.
        Away away = away(Kind.steady().away(60, 81, 500, weighsIn), 81);

        assertThat(away.sums().ratio()).isBetween(0.7, 1.25);
        assertThat(Math.abs(away.sums().lean())).isLessThan(0.3);
        assertThat(away.figure().ratio()).isLessThan(1.0);
    }

    @Test
    void twoMonthsAwayLeaveTheFigureWhereItWas() {
        // Away from day 45 to day 105 with no weigh-ins either. The first weigh-in back has nothing
        // logged before it for two months, so there's no sum that day, and the sums that follow
        // are read from the days back.
        Away away = away(Kind.steady().away(45, 105, 300, false), 105);

        assertThat(away.noSum()).isEqualTo(PEOPLE);
        assertThat(away.sums().ratio()).isBetween(0.7, 1.25);
        assertThat(Math.abs(away.sums().lean())).isLessThan(0.3);
        assertThat(away.figure().ratio()).isLessThan(1.0);
    }

    @Test
    void aBreakOfUnderAWeekIsStoodInForAndThatsALimit() {
        // Six days not logged, eating 500 kcal a day more, can't be told from six days that were
        // like the rest, so they're taken to be: the sums that look back over them read low by
        // about half their give or take. The limit SPEC §5.3 states. The figure moves a little and
        // stays inside its own give or take. If this ever comes down, so should the limit.
        Away away = away(Kind.steady().away(60, 66, 500, true), 66);

        assertThat(away.sums().lean()).isBetween(-0.8, -0.3);
        assertThat(away.figure().ratio()).isLessThan(1.0);
        assertThat(away.figure().typical()).isLessThan(away.neverAway().typical() * 1.6);
    }

    @Test
    void lookingBackAWeekTheFigureLearnsMoreSlowlyAndSaysSo() {
        Figure week = figure(Kind.steady(), 7);
        Figure usual = figure(Kind.steady(), USUAL);

        // A week of weigh-ins pins a weight change loosely, so the figure learns more slowly from
        // them, and its give or take says as much: wider, and still honest.
        assertThat(week.later().typical()).isGreaterThan(usual.later().typical() * 1.5);
        for (Honesty stretch : week.all()) {
            assertThat(stretch.ratio()).isBetween(0.25, 1.0);
        }
    }

    /**
     * The weeks after time away: how honest the sums and the figure were, the figure of the same
     * people had they never gone, and how many had no sum on the day they came back.
     */
    private record Away(Honesty sums, Honesty figure, Honesty neverAway, int noSum) {}

    /** The {@link #USUAL} look-back and a week more after {@code back}, the first day back. */
    private Away away(Kind kind, int back) {
        Honesty sums = new Honesty();
        Honesty figure = new Honesty();
        Honesty neverAway = new Honesty();
        int noSum = 0;
        for (int who = 0; who < PEOPLE; who++) {
            Person person = person(who, kind);
            NavigableMap<LocalDate, BmrPoint> with = run(person, USUAL);
            NavigableMap<LocalDate, BmrPoint> without = run(person(who, Kind.steady()), USUAL);
            noSum += with.get(day(back)).observed() == null ? 1 : 0;
            for (int n = back; n < Math.min(DAYS, back + USUAL + 7); n++) {
                BmrPoint point = with.get(day(n));
                if (point.observed() != null) {
                    sums.add(point.observed() - person.truth()[n], point.observedSd());
                }
                figure.add(point.estimate() - person.truth()[n], point.estimateSd());
                neverAway.add(
                        without.get(day(n)).estimate() - person.truth()[n],
                        without.get(day(n)).estimateSd());
            }
        }
        return new Away(sums, figure, neverAway, noSum);
    }

    /** How honest the sums are for {@code kind}, once a person has a full look-back behind them. */
    private Honesty sums(Kind kind, int lookBack) {
        Honesty sum = new Honesty();
        for (int who = 0; who < PEOPLE; who++) {
            Person person = person(who, kind);
            run(person, lookBack).forEach((date, point) -> {
                int n = dayNumber(date);
                if (point.observed() != null && n >= kind.startsOn + lookBack + 5) {
                    sum.add(point.observed() - person.truth()[n], point.observedSd());
                }
            });
        }
        return sum;
    }

    /** How honest the figure is for {@code kind}, by how long the person has been logging. */
    private Figure figure(Kind kind, int lookBack) {
        Figure figure = new Figure();
        for (int who = 0; who < PEOPLE; who++) {
            Person person = person(who, kind);
            run(person, lookBack).forEach((date, point) -> {
                int since = dayNumber(date) - kind.startsOn;
                if (since < 7) {
                    return;
                }
                Honesty stretch = since < 30 ? figure.firstMonth() : since < 60 ? figure.secondMonth() : figure.later();
                stretch.add(point.estimate() - person.truth()[dayNumber(date)], point.estimateSd());
            });
        }
        return figure;
    }

    /** How far the starting figure is from these people's truth, typically, kcal. */
    private static double startingFiguresError(Kind kind) {
        Honesty start = new Honesty();
        for (int who = 0; who < PEOPLE; who++) {
            start.add(STARTING_FIGURE - person(who, kind).truth()[0], STARTING_FIGURE * 0.15);
        }
        return start.typical();
    }

    /**
     * The day, counted from the first logged one, each person's figure first is {@code reached}: the
     * day one in ten had by then, the middle person's, and nine in ten's.
     */
    private int[] daysUntil(Kind kind, Predicate<BmrPoint> reached) {
        List<Integer> days = new ArrayList<>();
        for (int who = 0; who < PEOPLE; who++) {
            int first = DAYS;
            for (Map.Entry<LocalDate, BmrPoint> entry :
                    run(person(who, kind), USUAL).entrySet()) {
                if (reached.test(entry.getValue())) {
                    first = dayNumber(entry.getKey()) - kind.startsOn;
                    break;
                }
            }
            days.add(first);
        }
        days.sort(null);
        return new int[] {days.get(PEOPLE / 10), days.get(PEOPLE / 2), days.get(PEOPLE - 1 - PEOPLE / 10)};
    }

    private static int dayNumber(LocalDate date) {
        return (int) ChronoUnit.DAYS.between(day(0), date);
    }

    /**
     * A simulated person over {@link #DAYS} days. The same {@code who} is the same body, eating and
     * moving the same, whatever the kind, so two kinds can be set against each other person by person.
     *
     * @param who which person: the seed
     */
    private static Person person(int who, Kind kind) {
        Random random = new Random(9_000L + who);
        Random logs = new Random(77_000L + who);
        double truth = STARTING_FIGURE * (1 + 0.10 * random.nextGaussian());
        double weight = 70 + 40 * random.nextDouble();
        // Water wanders about half a percent of body weight, and a day's carries into the next.
        double waterSwing = weight * 0.005;
        double water = waterSwing * random.nextGaussian();
        double phase = random.nextDouble() * 2 * Math.PI;
        double newScale = weight * kind.newScalePct / 100;
        // Someone already eating 400 less than they burn, unless the kind has them start part-way.
        double usualGap = kind.eatsLess == 0 ? -400 : 0;
        double[] truths = new double[DAYS];
        List<DayInput> days = new ArrayList<>();
        List<Reading> weighIns = new ArrayList<>();
        for (int n = 0; n < DAYS; n++) {
            truths[n] = truth;
            boolean started = n >= kind.startsOn;
            boolean away = n >= kind.awayFrom && n < kind.awayUntil;
            double eaten = truth
                    + 500
                    + usualGap
                    - (started ? kind.eatsLess : 0)
                    + (away ? kind.awayEatsMore : 0)
                    + 350 * random.nextGaussian();
            double active = Math.max(0, 500 + 200 * random.nextGaussian());
            double cycle = kind.cycleKg * Math.sin(2 * Math.PI * n / kind.cycleDays + phase);
            // Water shed as eating less starts: most of it in the first few days.
            double shed = started ? kind.shedsKg * (1 - Math.exp(-(n - kind.startsOn + 1) / 3.0)) : 0;
            double offset = kind.newScaleOn >= 0 && n >= kind.newScaleOn ? newScale : 0;
            double scale = weight + water + cycle - shed + offset + 0.1 * random.nextGaussian();
            boolean logsToday = logs.nextInt(kind.logsOneIn) == 0;
            if (n % kind.weighsEvery == 0 && (!away || kind.awayWeighsIn)) {
                weighIns.add(weighIn(n, scale));
            }
            if (started && logsToday && !away) {
                days.add(closed(n, eaten, active));
            }
            weight += (eaten - active - truth) / KCAL_PER_KG;
            water = kind.carried * water
                    + waterSwing * Math.sqrt(1 - kind.carried * kind.carried) * random.nextGaussian();
            truth += kind.driftAWeek / Math.sqrt(7) * random.nextGaussian();
        }
        return new Person(truths, days, weighIns);
    }

    private NavigableMap<LocalDate, BmrPoint> run(Person person, int lookBack) {
        EngineParams params =
                TestParams.with("bmr.startKcal", (int) STARTING_FIGURE).with(Map.of("bmr.windowDays", lookBack));
        NavigableMap<LocalDate, DayInput> byDate = new TreeMap<>();
        person.days().forEach(d -> byDate.put(d.date(), d));
        NavigableMap<LocalDate, Reading> measured = EnergyModel.measured(person.weighIns());
        BmrInputs inputs = new BmrInputs(
                byDate,
                new TreeMap<>(),
                new TreeSet<>(measured.keySet()),
                measured,
                new TreeSet<>(),
                BodyProfile.UNKNOWN,
                day(0),
                day(DAYS - 1));
        return bmr.estimate(inputs, params);
    }
}
