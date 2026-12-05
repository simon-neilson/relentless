package app.relentless.engine;

import static app.relentless.engine.Days.closed;
import static app.relentless.engine.Days.day;
import static app.relentless.engine.Days.weighIn;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.engine.BmrPoint.Plausibility;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Scale;

/**
 * Properties of estimated BMR, {@code evidence} (SPEC §5.3), over made-up people: what must hold
 * for anyone, whatever their logs look like. {@link EvidenceBmrSimulatedPeopleTest} checks how
 * close the figure gets to a known truth; this checks the rules the figure keeps on the way.
 */
class EvidenceBmrPropertiesTest {

    private static final int DAYS = 90;
    private static final double STARTING_FIGURE = 2000;

    private final EvidenceBmr bmr = new EvidenceBmr();

    /**
     * A day's sum moves the figure toward it, never away and never past it, and the figure's ± is
     * a real number: whoever the person, however they log, and with holding far-out sums on or off.
     */
    @Property(tries = 200)
    void aSumMovesTheFigureTowardItAndNeverPastIt(
            @ForAll long seed,
            @ForAll @DoubleRange(min = 0.6, max = 1.4) double truthShare,
            @ForAll @IntRange(min = 1, max = 4) int weighsEvery,
            @ForAll @IntRange(min = 1, max = 3) int logsOneIn,
            @ForAll boolean holdToBand) {
        Person person = noisy(seed, STARTING_FIGURE * truthShare, weighsEvery, logsOneIn);
        EngineParams params = TestParams.with("bmr.startKcal", (int) STARTING_FIGURE, "bmr.holdToBand", holdToBand);

        for (BmrPoint point : bmr.estimate(person.inputs(), params).values()) {
            assertThat(point.lambda()).isBetween(0.0, 1.0);
            if (point.estimate() == null) {
                continue;
            }
            assertThat(point.estimateSd()).isNotNull();
            assertThat(Double.isFinite(point.estimateSd()) && point.estimateSd() >= 0)
                    .as("the ± on %s", point.date())
                    .isTrue();
            if (point.previous() != null && point.observed() != null) {
                double low = Math.min(point.previous(), point.observed());
                double high = Math.max(point.previous(), point.observed());
                assertThat(point.estimate())
                        .as("the figure on %s", point.date())
                        .isBetween(low - 1e-9, high + 1e-9);
            }
        }
    }

    /** The same logs give the same figures, every time and from a fresh method. */
    @Property(tries = 50)
    void theSameLogsGiveTheSameFigures(
            @ForAll long seed,
            @ForAll @DoubleRange(min = 0.7, max = 1.3) double truthShare,
            @ForAll @IntRange(min = 1, max = 4) int weighsEvery) {
        Person person = noisy(seed, STARTING_FIGURE * truthShare, weighsEvery, 1);

        NavigableMap<LocalDate, BmrPoint> first = bmr.estimate(person.inputs(), params());
        NavigableMap<LocalDate, BmrPoint> again = new EvidenceBmr().estimate(person.inputs(), params());

        assertThat(again).isEqualTo(first);
    }

    /**
     * Someone whose true resting burn is near the starting figure, who logs honestly, never sees a
     * figure outside the plausible band (SPEC §5.3): the band is for logs that don't add up.
     */
    @Property(tries = 100)
    void anHonestLoggerNearTheStartingFigureStaysInsideTheBand(
            @ForAll long seed,
            @ForAll @DoubleRange(min = 0.9, max = 1.1) double truthShare,
            @ForAll @IntRange(min = 1, max = 3) int weighsEvery) {
        Person person = noisy(seed, STARTING_FIGURE * truthShare, weighsEvery, 1);

        for (BmrPoint point : bmr.estimate(person.inputs(), params()).values()) {
            assertThat(point.plausibility())
                    .as("on %s, figure %s", point.date(), point.estimate())
                    .isIn(Plausibility.WITHIN_BAND, Plausibility.NO_ESTIMATE);
        }
    }

    /**
     * On the same eating, weight that falls faster means more was burned, so the figure ends higher;
     * and eating more on the same weigh-ins means the same. Kept to sums near the starting figure,
     * where none is far enough out to be held back.
     */
    @Property(tries = 100)
    void theFigureMovesTheWayTheLogsSay(
            @ForAll @DoubleRange(min = 60, max = 110) double startKg,
            @ForAll @DoubleRange(min = -0.03, max = 0.0) @Scale(3) double kgADay,
            @ForAll @DoubleRange(min = 0.002, max = 0.02) @Scale(3) double faster,
            @ForAll @DoubleRange(min = 10, max = 120) double more) {
        double eaten = 2300;
        double active = 400;

        double usual = finalFigure(clean(startKg, kgADay, eaten, active));
        double fallingFaster = finalFigure(clean(startKg, kgADay - faster, eaten, active));
        double eatingMore = finalFigure(clean(startKg, kgADay, eaten + more, active));

        assertThat(fallingFaster).isGreaterThan(usual);
        assertThat(eatingMore).isGreaterThan(usual);
        // Each kg a day the weight falls is 7,700 kcal a day the sum adds; the figure moves by a share of it.
        assertThat(fallingFaster - usual).isLessThanOrEqualTo(7700 * faster + 1e-6);
        assertThat(eatingMore - usual).isLessThanOrEqualTo(more + 1e-6);
    }

    private double finalFigure(Person person) {
        BmrPoint last = bmr.estimate(person.inputs(), params()).lastEntry().getValue();
        assertThat(last.estimate()).isNotNull();
        return last.estimate();
    }

    private static EngineParams params() {
        return TestParams.with("bmr.startKcal", (int) STARTING_FIGURE);
    }

    private record Person(List<DayInput> days, List<Reading> weighIns) {
        BmrInputs inputs() {
            NavigableMap<LocalDate, DayInput> byDate = new TreeMap<>();
            days.forEach(d -> byDate.put(d.date(), d));
            NavigableMap<LocalDate, Reading> measured = EnergyModel.measured(weighIns);
            return new BmrInputs(
                    byDate,
                    new TreeMap<>(),
                    new TreeSet<>(measured.keySet()),
                    measured,
                    new TreeSet<>(),
                    BodyProfile.UNKNOWN,
                    day(0),
                    day(DAYS - 1));
        }
    }

    /**
     * Someone whose eating and moving swing from day to day, with a scale that scatters a little
     * and water that wanders, and whose weight follows from it at 7,700 kcal a kg.
     */
    private static Person noisy(long seed, double truth, int weighsEvery, int logsOneIn) {
        Random random = new Random(seed);
        double weight = 60 + 50 * random.nextDouble();
        double water = 0;
        List<DayInput> days = new ArrayList<>();
        List<Reading> weighIns = new ArrayList<>();
        for (int n = 0; n < DAYS; n++) {
            double eaten = Math.max(0, truth + 100 + 350 * random.nextGaussian());
            double active = Math.max(0, 500 + 200 * random.nextGaussian());
            if (n % weighsEvery == 0) {
                weighIns.add(weighIn(n, weight + water + 0.1 * random.nextGaussian()));
            }
            if (random.nextInt(logsOneIn) == 0) {
                days.add(closed(n, eaten, active));
            }
            weight += (eaten - active - truth) / 7700;
            water = 0.6 * water + weight * 0.004 * random.nextGaussian();
        }
        return new Person(days, weighIns);
    }

    /** Someone who eats and moves the same every day, logs it all, and whose weight runs straight. */
    private static Person clean(double startKg, double kgADay, double eaten, double active) {
        List<DayInput> days = new ArrayList<>();
        List<Reading> weighIns = new ArrayList<>();
        for (int n = 0; n < DAYS; n++) {
            days.add(closed(n, eaten, active));
            weighIns.add(weighIn(n, startKg + kgADay * n));
        }
        return new Person(days, weighIns);
    }
}
