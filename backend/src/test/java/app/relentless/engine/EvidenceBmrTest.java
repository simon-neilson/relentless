package app.relentless.engine;

import static app.relentless.engine.Days.closed;
import static app.relentless.engine.Days.day;
import static app.relentless.engine.Days.weighIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.engine.BmrPoint.Confidence;
import app.relentless.engine.BmrPoint.Gap;
import app.relentless.engine.BmrPoint.Plausibility;
import app.relentless.engine.BmrPoint.WeightSource;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Estimated BMR, {@code evidence} (SPEC §5.3), against hand-worked numbers. Every figure is made up.
 *
 * <p>With a starting figure of 2,200 the figure's own ± starts at 15% of it, 330 kcal.
 */
class EvidenceBmrTest {

    private static final EngineParams PARAMS = TestParams.with("bmr.startKcal", 2200);
    private static final double START_VARIANCE = 330.0 * 330.0;
    private final EvidenceBmr bmr = new EvidenceBmr();

    @Test
    void theWorkedExampleFromTheSpec() {
        // Weigh-ins on days 1, 11 and 21 fall in a straight line from 100 to 98.8 kg: 0.06 kg a day,
        // which is 7,700 × 0.06 = 462 kcal a day. The 20 days between them average 2,300 eaten and 700
        // active, so the sum is 2,300 − 700 + 462 = 2,062.
        List<Reading> weighIns = List.of(weighIn(1, 100), weighIn(11, 99.4), weighIn(21, 98.8));
        BmrPoint point = pointOn(21, logged(1, 21, 2300, 700), weighIns, PARAMS);

        assertThat(point.weightSource()).isEqualTo(WeightSource.WEIGH_INS);
        assertThat(point.periodFrom()).isEqualTo(day(1));
        assertThat(point.periodTo()).isEqualTo(day(21));
        assertThat(point.periodDays()).isEqualTo(20);
        assertThat(point.weighIns()).isEqualTo(3);
        assertThat(point.daysUsed()).isEqualTo(20);
        assertThat(point.coverage()).isCloseTo(1, within(1e-9));
        assertThat(point.weightStart()).isCloseTo(100, within(1e-9));
        assertThat(point.weightEnd()).isCloseTo(98.8, within(1e-9));
        assertThat(point.weightChange()).isCloseTo(-1.2, within(1e-9));
        assertThat(point.impliedBalance()).isCloseTo(-462, within(1e-9));
        assertThat(point.observed()).isCloseTo(2062, within(1e-9));
        assertThat(point.gap()).isEqualTo(Gap.NONE);

        // A weigh-in swings 0.5% of 99.4 kg, so the change between the first and last can be out by
        // √2 times that. Over the 20 days between them that's 7,700 × √2 × 0.497 ÷ 20: about 271
        // kcal a day.
        double swing = 99.4 * 0.005;
        double sumSd = 7700 * Math.sqrt(2) * swing / 20;
        assertThat(point.weighInSwing()).isCloseTo(swing, within(1e-9));
        assertThat(point.observedSd()).isCloseTo(sumSd, within(1e-9));
        assertThat(point.observedSd()).isCloseTo(270.6, within(0.1));

        // The figure starts at 2,200 ± 330. The sum's days are shared with the days around it, so
        // its weight is divided by the 20 days: the figure moves about 7% of the way.
        double share = START_VARIANCE / (START_VARIANCE + sumSd * sumSd * 20);
        assertThat(point.previous()).isEqualTo(2200);
        assertThat(point.lambda()).isCloseTo(share, within(1e-12));
        assertThat(point.lambda()).isCloseTo(0.069, within(0.001));
        assertThat(point.estimate()).isCloseTo(2200 + share * (2062 - 2200), within(1e-9));
        assertThat(point.estimateSd()).isCloseTo(Math.sqrt((1 - share) * START_VARIANCE), within(1e-9));
        assertThat(point.held()).isFalse();
        assertThat(point.observedUsed()).isEqualTo(point.observed());
        assertThat(point.raw()).isNull();
        assertThat(point.confidence()).isEqualTo(Confidence.EARLY);
        assertThat(point.leaningOnPrior()).isFalse();
        assertThat(point.plausibility()).isEqualTo(Plausibility.WITHIN_BAND);
    }

    @Test
    void weighInsCloseTogetherMoveItLittleAndOnesFarApartMoveItALot() {
        List<DayInput> days = logged(1, 21, 2300, 700);
        BmrPoint close = pointOn(21, days, List.of(weighIn(19, 100), weighIn(21, 100)), PARAMS);
        BmrPoint apart = pointOn(21, days, daily(1, 21, 100, 0), PARAMS);

        // Two days apart: 7,700 × √2 × 0.5 ÷ 2 is about 2,700 kcal either way.
        assertThat(close.observed()).isCloseTo(1600, within(1e-9));
        assertThat(close.observedSd()).isCloseTo(7700 * Math.sqrt(2) * 0.5 / 2, within(1e-9));
        assertThat(close.lambda()).isLessThan(0.01);
        assertThat(Math.abs(close.estimate() - 2200)).isLessThan(5);
        assertThat(close.confidence()).isEqualTo(Confidence.EARLY);

        // Three weeks apart: about 270 kcal either way, and it counts nine times as much.
        assertThat(apart.observed()).isCloseTo(1600, within(1e-9));
        assertThat(apart.observedSd()).isCloseTo(7700 * Math.sqrt(2) * 0.5 / 20, within(1e-9));
        assertThat(apart.observedSd()).isCloseTo(272.2, within(0.1));
        assertThat(apart.lambda()).isGreaterThan(0.06);
        assertThat(apart.lambda()).isGreaterThan(9 * close.lambda());
        assertThat(apart.estimate()).isLessThan(close.estimate());
    }

    @Test
    void weighInsBetweenTheFirstAndLastDontNarrowTheMargin() {
        // Water moves neighbouring days together, so twenty-one weigh-ins over 20 days pin the change
        // no tighter than the two at the ends would: it's how far apart they are that counts.
        List<DayInput> days = logged(1, 21, 2300, 700);
        BmrPoint ends = pointOn(21, days, List.of(weighIn(1, 100), weighIn(21, 100)), PARAMS);
        BmrPoint every = pointOn(21, days, daily(1, 21, 100, 0), PARAMS);

        assertThat(every.weighIns()).isEqualTo(21);
        assertThat(ends.weighIns()).isEqualTo(2);
        assertThat(every.observedSdWeighIns()).isCloseTo(ends.observedSdWeighIns(), within(1e-9));
        assertThat(every.estimate()).isCloseTo(ends.estimate(), within(1e-9));
    }

    @Test
    void theSmoothedWeightIsNeverUsedAndIsFlaggedWhenItSitsAwayFromTheWeighIns() {
        // Four weigh-ins around 105 kg, while the smoothed weight is still near an old reading of 100
        // and climbing 0.4 kg a day to catch up.
        List<Reading> weighIns =
                List.of(weighIn(18, 105.0), weighIn(19, 105.3), weighIn(20, 104.9), weighIn(21, 105.2));
        NavigableMap<LocalDate, Double> stale = new TreeMap<>();
        NavigableMap<LocalDate, Double> caughtUp = new TreeMap<>();
        for (int n = 1; n <= 21; n++) {
            stale.put(day(n), 100.0 + Math.max(0, n - 17) * 0.4);
            caughtUp.put(day(n), 105.1);
        }
        List<DayInput> days = logged(1, 21, 2400, 500);

        BmrPoint point = pointOn(21, days, weighIns, stale, PARAMS);

        // The change is the weigh-ins' own: the line through them rises 0.02 kg a day.
        assertThat(point.periodFrom()).isEqualTo(day(18));
        assertThat(point.weighIns()).isEqualTo(4);
        assertThat(point.weightChange()).isCloseTo(0.06, within(1e-9));
        assertThat(point.observed()).isCloseTo(2400 - 500 - 7700 * 0.02, within(1e-9));
        // The smoothed weight rose 1.2 kg over the same days, and sits 4.1 kg under them on average.
        assertThat(point.trend().change()).isCloseTo(1.2, within(1e-9));
        assertThat(point.trend().now()).isCloseTo(101.6, within(1e-9));
        assertThat(point.trend().gap()).isCloseTo(105.1 - 101.0, within(1e-9));
        assertThat(point.trend().off()).isTrue();

        // A smoothed weight that has caught up changes nothing in the figure, and isn't flagged.
        BmrPoint same = pointOn(21, days, weighIns, caughtUp, PARAMS);
        assertThat(same.estimate()).isEqualTo(point.estimate());
        assertThat(same.observed()).isEqualTo(point.observed());
        assertThat(same.trend().off()).isFalse();
    }

    @Test
    void theSmoothedWeightIsNotFlaggedOnTwoWeighInsOrWhenTheySitEitherSideOfIt() {
        NavigableMap<LocalDate, Double> trend = new TreeMap<>();
        for (int n = 1; n <= 21; n++) {
            trend.put(day(n), 100.0);
        }
        List<DayInput> days = logged(1, 21, 2400, 500);

        BmrPoint two = pointOn(21, days, List.of(weighIn(20, 105), weighIn(21, 105)), trend, PARAMS);
        assertThat(two.trend().gap()).isCloseTo(5, within(1e-9));
        assertThat(two.trend().off()).isFalse();

        BmrPoint eitherSide =
                pointOn(21, days, List.of(weighIn(19, 101), weighIn(20, 99), weighIn(21, 101)), trend, PARAMS);
        assertThat(eitherSide.trend().off()).isFalse();
    }

    @Test
    void daysFilledInLaterAreNotCounted() {
        // Ten days logged at the time and ten filled in later at a very different figure: only the
        // ten count, at half the period.
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 20; n++) {
            days.add(n % 2 == 0 ? closed(n, 2300, 700) : Days.reconstructed(n, 4000, 700));
        }
        BmrPoint point = pointOn(21, days, List.of(weighIn(1, 100), weighIn(21, 100)), PARAMS);

        assertThat(point.daysUsed()).isEqualTo(10);
        assertThat(point.weightSum()).isCloseTo(10, within(1e-9));
        assertThat(point.coverage()).isCloseTo(0.5, within(1e-9));
        assertThat(point.meanIntake()).isCloseTo(2300, within(1e-9));
        assertThat(point.observed()).isCloseTo(1600, within(1e-9));
        assertThat(point.mix().reconstructed()).isZero();

        // Whatever bmr.weightReconstructed says: a filled-in day is worked out from the figure itself.
        BmrPoint full = pointOn(
                21,
                days,
                List.of(weighIn(1, 100), weighIn(21, 100)),
                PARAMS.with(Map.of("bmr.weightReconstructed", 1.0)));
        assertThat(full.meanIntake()).isCloseTo(2300, within(1e-9));
    }

    @Test
    void aDayPartlyFilledInLaterCountsForTheShareLoggedAtTheTime() {
        DayInput mixed = new DayInput(day(1), DayStatus.CLOSED, 2000.0, new ProvenanceMix(1500, 0, 500), null, null);
        DayInput filled = Days.reconstructed(2, 2000, 0);
        DayInput open = Days.open(3, 2000, 0);

        assertThat(mixed.evidenceWeight(PARAMS)).isCloseTo(0.75, within(1e-9));
        assertThat(filled.evidenceWeight(PARAMS)).isZero();
        assertThat(open.evidenceWeight(PARAMS)).isZero();
        assertThat(closed(4, 2000, 0).evidenceWeight(PARAMS)).isEqualTo(1);
        // The earlier method still counts a filled-in day, at bmr.weightReconstructed.
        assertThat(filled.weight(PARAMS)).isCloseTo(0.5, within(1e-9));
    }

    @Test
    void fewLoggedDaysBetweenTheWeighInsWidenTheSumsMargin() {
        List<Reading> weighIns = List.of(weighIn(1, 100), weighIn(21, 100));
        BmrPoint full = pointOn(21, logged(1, 21, 2300, 700), weighIns, PARAMS);
        // 5 of the 20 days logged. They read the same, but 5 days stand loosely for 20: a day's
        // eating swings 25% of the figure, 550 kcal, so their mean may be 550 × √(1/5 − 1/20) = 213
        // out from the mean of all 20.
        BmrPoint sparse = pointOn(21, logged(1, 6, 2300, 700), weighIns, PARAMS);

        assertThat(full.observedSdDays()).isZero();
        assertThat(full.observedSd()).isCloseTo(full.observedSdWeighIns(), within(1e-9));

        assertThat(sparse.daysUsed()).isEqualTo(5);
        assertThat(sparse.coverage()).isCloseTo(0.25, within(1e-9));
        assertThat(sparse.observed()).isCloseTo(full.observed(), within(1e-9));
        assertThat(sparse.observedSdWeighIns()).isCloseTo(full.observedSdWeighIns(), within(1e-9));
        assertThat(sparse.observedSdDays()).isCloseTo(550 * Math.sqrt(1 / 5.0 - 1 / 20.0), within(1e-9));
        assertThat(sparse.observedSdDays()).isCloseTo(213.0, within(0.1));
        assertThat(sparse.observedSd())
                .isCloseTo(Math.hypot(sparse.observedSdWeighIns(), sparse.observedSdDays()), within(1e-9));
        double noise = sparse.observedSd() * sparse.observedSd() * 20;
        assertThat(sparse.lambda()).isCloseTo(START_VARIANCE / (START_VARIANCE + noise), within(1e-12));
        assertThat(sparse.lambda()).isLessThan(full.lambda());
    }

    @Test
    void oneLoggedDayStandsForManyOnlyLoosely() {
        // Two weigh-ins 60 days apart pin the weight change tightly, but one logged day can't say
        // what was eaten over 60: the sum is good to about a whole day's swing, 550 kcal.
        List<Reading> weighIns = List.of(weighIn(1, 100), weighIn(61, 100));
        EngineParams long90 = PARAMS.with(Map.of("bmr.windowDays", 90));
        BmrPoint point = pointOn(61, logged(60, 61, 2300, 700), weighIns, long90);

        assertThat(point.daysUsed()).isEqualTo(1);
        assertThat(point.observedSdWeighIns()).isLessThan(100);
        assertThat(point.observedSdDays()).isCloseTo(550 * Math.sqrt(1 - 1 / 60.0), within(1e-9));
        assertThat(point.observedSd()).isGreaterThan(540);
        assertThat(point.lambda()).isLessThan(0.01);
    }

    @Test
    void aFarOutSumFromFewLoggedDaysIsHeldByTheWeighInsMarginNotItsOwn() {
        // A figure months of data have pinned, then a stretch with 4 light days logged out of 20.
        // The days' own margin is wide, but a sum this far out is more likely days logged in part
        // than chance, so what it's held against is the figure's ± and the weigh-ins'.
        List<DayInput> days = new ArrayList<>(logged(1, 121, 2900, 700));
        for (int n = 121; n < 141; n += 5) {
            days.add(closed(n, 1500, 700));
        }
        NavigableMap<LocalDate, BmrPoint> points = run(1, 141, days, daily(1, 141, 100, 0), new TreeMap<>(), PARAMS);
        BmrPoint before = points.get(day(120));
        BmrPoint after = points.get(day(141));

        assertThat(before.estimate()).isCloseTo(2200, within(1.0));
        assertThat(after.daysUsed()).isEqualTo(4);
        assertThat(after.observed()).isCloseTo(800, within(1e-6));
        assertThat(after.held()).isTrue();
        // Three weeks of sums 1,400 under it move it less than 100.
        assertThat(after.estimate()).isGreaterThan(2100);
    }

    @Test
    void aChangeFasterThanFatAloneGoesCountsForLess() {
        // Down 3.5 kg in two weeks, from 100 kg. Fat alone goes about 1% of body weight a week: over
        // these 14 days that's 98.25 × 1% × 2 = 1.965 kg, so at least 1.535 kg of it is water. The
        // sum prices every kilo as fat, so that water reads as 7,700 × 1.535 ÷ 14 = 844 kcal a day
        // of resting burn that isn't there.
        BmrPoint point = pointOn(15, logged(1, 15, 1800, 400), daily(1, 15, 100, -0.25), PARAMS);

        assertThat(point.weightChange()).isCloseTo(-3.5, within(1e-9));
        assertThat(point.fastestChange()).isCloseTo(1.965, within(1e-9));
        assertThat(point.fastChange().from()).isEqualTo(day(1));
        assertThat(point.fastChange().to()).isEqualTo(day(15));
        assertThat(point.fastChange().change()).isCloseTo(-3.5, within(1e-9));
        assertThat(point.fastChange().fastest()).isCloseTo(1.965, within(1e-9));
        assertThat(point.fastChange().beyond()).isCloseTo(1.535, within(1e-9));
        assertThat(point.observedSdFast()).isCloseTo(7700 * (3.5 - 1.965) / 14, within(1e-6));
        assertThat(point.observedSdFast()).isCloseTo(844.3, within(0.1));
        assertThat(point.observedSdDays()).isZero();
        assertThat(point.observedSd())
                .isCloseTo(Math.hypot(point.observedSdWeighIns(), point.observedSdFast()), within(1e-9));

        // It's the margin that's wider: the sum is never changed.
        assertThat(point.observed()).isCloseTo(1800 - 400 + 7700 * 0.25, within(1e-6));
        assertThat(point.observedUsed()).isEqualTo(point.observed());

        // How far out it has to be to count for less still is measured as before, against the
        // figure's ± and the weigh-ins' alone. So these days move the figure under a fifth as far
        // as the weigh-ins' margin on its own would have let them.
        double weighIns = point.observedSdWeighIns() * point.observedSdWeighIns();
        double reach = 2 * Math.sqrt(START_VARIANCE + weighIns);
        double away = point.observed() - 2200;
        double cut = (reach / away) * (reach / away);
        double noise = point.observedSd() * point.observedSd() * 14;
        assertThat(away).isGreaterThan(reach);
        assertThat(point.held()).isFalse();
        assertThat(point.lambda()).isCloseTo(START_VARIANCE / (START_VARIANCE + noise) * cut, within(1e-12));
        assertThat(point.lambda()).isLessThan(START_VARIANCE / (START_VARIANCE + weighIns * 14) * cut / 5);
    }

    @Test
    void aChangeFatAloneCouldMakeHasNoSuchMargin() {
        // Down 0.9 kg a week from 100 kg: a hard diet, and still under 1% a week, so every kilo of it
        // could be fat.
        BmrPoint steady = pointOn(15, logged(1, 15, 1800, 400), daily(1, 15, 100, -0.9 / 7), PARAMS);

        assertThat(Math.abs(steady.weightChange())).isLessThan(steady.fastestChange());
        assertThat(steady.fastChange().beyond()).isZero();
        assertThat(steady.observedSdFast()).isZero();
        assertThat(steady.observedSd()).isCloseTo(steady.observedSdWeighIns(), within(1e-9));

        // Going up is the same: 3 kg on in a week is 1.985 kg more than the 1.015 fat alone goes.
        BmrPoint up = pointOn(8, logged(1, 8, 2600, 400), List.of(weighIn(1, 100), weighIn(8, 103)), PARAMS);

        assertThat(up.fastestChange()).isCloseTo(1.015, within(1e-9));
        assertThat(up.observedSdFast()).isCloseTo(7700 * (3 - 1.015) / 7, within(1e-6));
    }

    @Test
    void waterShedAsADietStartsDoesntRunAwayWithTheFigure() {
        // A made-up person whose resting burn is the starting figure, 2,200. They start eating 550
        // kcal a day under what they burn, which takes 0.5 kg of fat a week, and in the first
        // fortnight shed 3 kg of water as well. Every sum with that water in it reads high: three
        // weeks in, by over 900 kcal a day.
        List<Reading> weighIns = new ArrayList<>();
        for (int n = 1; n <= 70; n++) {
            double fat = (n - 1) * 550.0 / 7700;
            double water = 3.0 * (1 - Math.exp(-(n - 1) / 5.0));
            weighIns.add(weighIn(n, 100 - fat - water));
        }
        NavigableMap<LocalDate, BmrPoint> points =
                run(1, 70, logged(1, 71, 2000, 350), weighIns, new TreeMap<>(), PARAMS);

        BmrPoint threeWeeks = points.get(day(21));
        assertThat(threeWeeks.observed()).isGreaterThan(3100);
        assertThat(threeWeeks.observedSdFast()).isGreaterThan(2 * threeWeeks.observedSdWeighIns());

        // A week later the days looked back over have slowed to under 1% a week, with some of the
        // water still in them: they read 230 high. The fast change still counts, from the look-back
        // that showed the most of it among those sharing more than half their days with this one:
        // day 1 to day 18, 3.75 kg where fat alone goes 2.36.
        BmrPoint fourWeeks = points.get(day(28));
        assertThat(Math.abs(fourWeeks.weightChange())).isLessThan(fourWeeks.fastestChange());
        assertThat(fourWeeks.observed()).isCloseTo(2433, within(1.0));
        assertThat(fourWeeks.fastChange().from()).isEqualTo(day(1));
        assertThat(fourWeeks.fastChange().to()).isEqualTo(day(18));
        assertThat(fourWeeks.fastChange().beyond()).isCloseTo(1.39, within(0.01));
        assertThat(fourWeeks.observedSdFast())
                .isCloseTo(7700 * fourWeeks.fastChange().beyond() / 20, within(1e-6));

        // So the figure lets little of it in: it gets about 150 above where it started, where the
        // weigh-ins' margin alone would have taken it past 2,800. Once the fast change is behind the
        // days looked back over they count in full again, and by then they say 2,200.
        double highest =
                points.values().stream().mapToDouble(BmrPoint::estimate).max().orElseThrow();
        assertThat(highest).isBetween(2300.0, 2375.0);
        BmrPoint settled = points.get(day(43));
        assertThat(settled.observedSdFast()).isZero();
        assertThat(settled.observed()).isCloseTo(2200, within(15.0));
        assertThat(points.get(day(70)).estimate()).isBetween(2200.0, highest - 75);
    }

    @Test
    void aFastChangeIsReadAsItWouldBeTodaySoAWeighInSinceLeftOutDoesntCount() {
        // Level at 100 kg, then 106 typed for 100 on day 30. That day it's the latest weigh-in, with
        // nothing after it to judge it by, so the line tilts and the change reads fast. From the next
        // weigh-in on it's a stray, and no look-back since counts it: nothing fast is left to see.
        List<Reading> weighIns = new ArrayList<>(daily(1, 29, 100, 0));
        weighIns.add(weighIn(30, 106));
        weighIns.addAll(daily(31, 40, 100, 0));
        NavigableMap<LocalDate, BmrPoint> points = run(
                1, 40, logged(1, 41, 2300, 700), weighIns, new TreeMap<>(), PARAMS.with(Map.of("bmr.windowDays", 10)));

        assertThat(points.get(day(30)).observedSdFast()).isGreaterThan(0);
        for (int n = 31; n <= 40; n++) {
            assertThat(points.get(day(n)).observedSdFast()).isZero();
        }
    }

    @Test
    void oneWeighInInTheWindowReachesBackToTheOneBefore() {
        // Looking back 7 days from day 21 finds only that day's weigh-in, so the one before it, on
        // day 10, is used too: 11 days and 1.1 kg down.
        EngineParams week = PARAMS.with(Map.of("bmr.windowDays", 7));
        List<Reading> weighIns = List.of(weighIn(3, 102), weighIn(10, 101.1), weighIn(21, 100));
        BmrPoint point = pointOn(21, logged(1, 22, 2000, 300), weighIns, week);

        assertThat(point.windowFrom()).isEqualTo(day(15));
        assertThat(point.periodFrom()).isEqualTo(day(10));
        assertThat(point.periodTo()).isEqualTo(day(21));
        assertThat(point.periodDays()).isEqualTo(11);
        assertThat(point.weighIns()).isEqualTo(2);
        assertThat(point.daysUsed()).isEqualTo(11);
        assertThat(point.observed()).isCloseTo(2000 - 300 + 770, within(1e-9));
        assertThat(point.gap()).isEqualTo(Gap.NONE);
    }

    @Test
    void oneWeighInEverIsAWeightNotAChange() {
        BmrPoint point = pointOn(21, logged(1, 22, 2000, 300), List.of(weighIn(20, 100)), PARAMS);

        assertThat(point.gap()).isEqualTo(Gap.ONE_WEIGH_IN);
        assertThat(point.observed()).isNull();
        assertThat(point.periodFrom()).isNull();
        assertThat(point.weighIns()).isZero();
        assertThat(point.estimate()).isEqualTo(2200);
        assertThat(point.estimateSd()).isCloseTo(330, within(1e-9));
        assertThat(point.lambda()).isZero();
        assertThat(point.confidence()).isEqualTo(Confidence.STARTING);
        assertThat(point.leaningOnPrior()).isTrue();
    }

    @Test
    void noFoodLoggedBetweenTheWeighInsMeansNoSum() {
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 21; n++) {
            days.add(Days.deviceOnly(n, 700));
        }
        BmrPoint point = pointOn(21, days, daily(1, 21, 100, 0), PARAMS);

        assertThat(point.gap()).isEqualTo(Gap.NO_COMPLETE_DAYS);
        assertThat(point.observed()).isNull();
        assertThat(point.weighIns()).isEqualTo(21);
        assertThat(point.weightChange()).isCloseTo(0, within(1e-9));
        assertThat(point.estimate()).isEqualTo(2200);
        assertThat(point.confidence()).isEqualTo(Confidence.STARTING);
    }

    @Test
    void withNoWeighInsToLookBackOverTheFigureHoldsAndLoosens() {
        // Three weeks of weigh-ins and logging, then nine days with neither, looking back 7 days.
        EngineParams week = PARAMS.with(Map.of("bmr.windowDays", 7));
        NavigableMap<LocalDate, BmrPoint> points =
                run(1, 30, logged(1, 22, 2300, 700), daily(1, 21, 100, 0), new TreeMap<>(), week);

        BmrPoint last = points.get(day(21));
        BmrPoint quiet = points.get(day(30));
        assertThat(last.gap()).isEqualTo(Gap.NONE);
        assertThat(last.estimate()).isLessThan(2200);
        // Day 27 still sees day 21's weigh-in, and reaches back to day 20's. From day 28 there's none.
        assertThat(points.get(day(27)).gap()).isEqualTo(Gap.NONE);
        assertThat(points.get(day(28)).gap()).isEqualTo(Gap.NO_WEIGH_INS);
        assertThat(quiet.gap()).isEqualTo(Gap.NO_WEIGH_INS);
        assertThat(quiet.lambda()).isZero();
        // It stays where the data left it: nothing pulls it back to the starting figure.
        assertThat(quiet.estimate()).isEqualTo(points.get(day(27)).estimate());
        assertThat(quiet.previous()).isEqualTo(quiet.estimate());
        // And it's a little less sure each day: 40 kcal a week, squared and added.
        double before = points.get(day(29)).estimateSd();
        assertThat(quiet.estimateSd()).isCloseTo(Math.sqrt(before * before + 1600.0 / 7), within(1e-9));
        assertThat(quiet.confidence()).isNotEqualTo(Confidence.STARTING);
        assertThat(quiet.leaningOnPrior()).isFalse();
    }

    @Test
    void steadyDataPinsItAndALongGapMakesItAnEarlyReadAgain() {
        // Made up so the true resting burn is 1,900: 2,400 eaten, 500 active, weight steady.
        NavigableMap<LocalDate, BmrPoint> points =
                run(1, 800, logged(1, 91, 2400, 500), daily(1, 90, 100, 0), new TreeMap<>(), PARAMS);

        BmrPoint pinned = points.get(day(90));
        assertThat(pinned.observed()).isCloseTo(1900, within(1e-9));
        assertThat(pinned.estimate()).isCloseTo(1900, within(40.0));
        assertThat(pinned.estimateSd()).isLessThan(220);
        assertThat(pinned.confidence()).isEqualTo(Confidence.FIRM);
        assertThat(points.get(day(5)).confidence()).isEqualTo(Confidence.EARLY);

        // Two years with nothing: the figure is where the last weigh-ins left it, as unsure as a
        // starting figure and no more, and it's an early read, not the starting figure.
        BmrPoint left = points.get(day(111));
        BmrPoint back = points.get(day(800));
        assertThat(left.gap()).isEqualTo(Gap.NO_WEIGH_INS);
        assertThat(back.estimate()).isEqualTo(left.estimate());
        assertThat(back.estimate()).isCloseTo(1900, within(40.0));
        assertThat(back.estimateSd()).isCloseTo(330, within(1e-9));
        assertThat(back.confidence()).isEqualTo(Confidence.EARLY);
        assertThat(back.leaningOnPrior()).isFalse();
    }

    @Test
    void aSlipIsLeftOutOfTheLine() {
        // Twenty steady weigh-ins at 100 kg, with 10 typed for 100 on day 11.
        List<Reading> clean = daily(1, 21, 100, 0);
        List<Reading> slipped = new ArrayList<>(clean);
        slipped.set(10, weighIn(11, 10));
        List<DayInput> days = logged(1, 22, 2300, 700);

        EvidenceBmr.WeighIns read = EvidenceBmr.weighIns(EnergyModel.measured(slipped), day(21), PARAMS);
        assertThat(read.used()).hasSize(20);
        assertThat(read.slips()).extracting(Reading::date).containsExactly(day(11));

        // The line is the one through the other twenty, so the sum is what it was.
        BmrPoint point = pointOn(21, days, slipped, PARAMS);
        assertThat(point.weighIns()).isEqualTo(20);
        assertThat(point.weightChange()).isCloseTo(0, within(1e-9));
        assertThat(point.observed()).isCloseTo(1600, within(1e-9));
        assertThat(point.held()).isFalse();
        assertThat(point.estimate()).isCloseTo(pointOn(21, days, clean, PARAMS).estimate(), within(0.5));
    }

    @Test
    void aStrayIsLeftOutOfTheLine() {
        // Steady at 100 kg, with 109 typed for 100 on day 18: too close to be a slip, and at that end
        // of the line it would tilt it by a third of a kilo a week.
        List<Reading> clean = daily(1, 21, 100, 0);
        List<Reading> strayed = new ArrayList<>(clean);
        strayed.set(17, weighIn(18, 109));
        List<DayInput> days = logged(1, 22, 2300, 700);

        EvidenceBmr.WeighIns read = EvidenceBmr.weighIns(EnergyModel.measured(strayed), day(21), PARAMS);
        assertThat(read.used()).hasSize(20);
        assertThat(read.slips()).isEmpty();
        assertThat(read.strays()).hasSize(1);
        assertThat(read.strays().getFirst().reading().date()).isEqualTo(day(18));
        assertThat(read.strays().getFirst().off()).isCloseTo(9, within(1e-9));

        BmrPoint point = pointOn(21, days, strayed, PARAMS);
        assertThat(point.weighIns()).isEqualTo(20);
        assertThat(point.weightChange()).isCloseTo(0, within(1e-9));
        assertThat(point.observed()).isCloseTo(1600, within(1e-9));
        assertThat(point.estimate()).isCloseTo(pointOn(21, days, clean, PARAMS).estimate(), within(0.5));
    }

    @Test
    void theLatestWeighInIsNotAStrayUntilOneAfterItSaysSo() {
        // 104 after twenty days at 100. On the day there's no telling a stray from a real change, so
        // it's used, and the sum far from the figure counts for less.
        List<Reading> weighIns = new ArrayList<>(daily(1, 20, 100, 0));
        weighIns.add(weighIn(21, 104));
        List<DayInput> days = logged(1, 23, 2300, 700);
        assertThat(EvidenceBmr.weighIns(EnergyModel.measured(weighIns), day(21), PARAMS)
                        .strays())
                .isEmpty();
        assertThat(pointOn(21, days, weighIns, PARAMS).weighIns()).isEqualTo(21);

        // Back at 100 the next day: the 104 stood alone, and it's left out from then on. The day
        // before is worked out from what was known that day, so it stays as it was.
        List<Reading> back = new ArrayList<>(weighIns);
        back.add(weighIn(22, 100));
        EvidenceBmr.WeighIns read = EvidenceBmr.weighIns(EnergyModel.measured(back), day(22), PARAMS);
        assertThat(read.strays()).extracting(stray -> stray.reading().date()).containsExactly(day(21));
        assertThat(read.used()).hasSize(20);
        NavigableMap<LocalDate, BmrPoint> points = run(21, 22, days, back, new TreeMap<>(), PARAMS);
        assertThat(points.get(day(21)).weighIns()).isEqualTo(21);
        assertThat(points.get(day(22)).weighIns()).isEqualTo(20);
        assertThat(points.get(day(22)).observed()).isCloseTo(1600, within(1e-9));

        // Still 104 the next day: a change the weigh-in after it shares, a new scale or a real one,
        // so every weigh-in is used.
        List<Reading> stayed = new ArrayList<>(weighIns);
        stayed.add(weighIn(22, 104));
        assertThat(EvidenceBmr.weighIns(EnergyModel.measured(stayed), day(22), PARAMS)
                        .strays())
                .isEmpty();
    }

    @Test
    void aStrayIsJudgedByTheWeighInsEitherSideWhereverTheyAre() {
        // Looking back a week, the stray is the oldest weigh-in in view: the one before it, outside
        // the week, still shows it up.
        EngineParams week = PARAMS.with(Map.of("bmr.windowDays", 7));
        List<Reading> weighIns = new ArrayList<>(daily(1, 30, 80, 0));
        weighIns.set(23, weighIn(24, 75.5));
        EvidenceBmr.WeighIns read = EvidenceBmr.weighIns(EnergyModel.measured(weighIns), day(30), week);
        assertThat(read.strays()).extracting(stray -> stray.reading().date()).containsExactly(day(24));
        assertThat(read.used()).extracting(Reading::date).first().isEqualTo(day(25));

        // Weighing in once a week, the one weigh-in in view reaches back for another, past a stray.
        List<Reading> weekly = List.of(weighIn(1, 80), weighIn(8, 88.2), weighIn(15, 79.8));
        assertThat(EvidenceBmr.weighIns(EnergyModel.measured(weekly), day(15), week)
                        .used())
                .extracting(Reading::date)
                .containsExactly(day(1), day(15));
    }

    @Test
    void aRealChangeIsNeverTakenForAStray() {
        // Dropping a kilo a week: each weigh-in is below the one before and above the one after.
        List<Reading> falling = List.of(weighIn(1, 100), weighIn(8, 99), weighIn(15, 98), weighIn(22, 97));
        assertThat(EvidenceBmr.weighIns(EnergyModel.measured(falling), day(22), PARAMS)
                        .strays())
                .isEmpty();

        // Up 3 kg and back with a month either side: weight can really move that far in a month,
        // so the middle one stands. A week either side it couldn't, and it's a stray.
        EngineParams quarter = PARAMS.with(Map.of("bmr.windowDays", 90));
        List<Reading> slow = List.of(weighIn(1, 100), weighIn(31, 103), weighIn(61, 100));
        assertThat(EvidenceBmr.weighIns(EnergyModel.measured(slow), day(61), quarter)
                        .strays())
                .isEmpty();
        List<Reading> quick = List.of(weighIn(1, 100), weighIn(8, 104), weighIn(15, 100));
        assertThat(EvidenceBmr.weighIns(EnergyModel.measured(quick), day(15), quarter)
                        .strays())
                .hasSize(1);

        // A weigh-in under another definition is no neighbour: nothing is compared across the change.
        List<Reading> redefined =
                List.of(weighIn(1, 100), new Reading(day(8), null, 104, 1, Provenance.PRECISE), weighIn(15, 100));
        assertThat(EvidenceBmr.weighIns(EnergyModel.measured(redefined), day(15), quarter)
                        .strays())
                .isEmpty();
    }

    @Test
    void aRealChangeIsNeverTakenForASlip() {
        // Losing 1.5% of body weight a week for 90 days, far faster than anyone should: the ends
        // sit 10% either side of the middle, and every weigh-in is used.
        EngineParams quarter = PARAMS.with(Map.of("bmr.windowDays", 90));
        List<Reading> weighIns = daily(1, 90, 120, -0.26);

        EvidenceBmr.WeighIns read = EvidenceBmr.weighIns(EnergyModel.measured(weighIns), day(90), quarter);

        assertThat(read.used()).hasSize(90);
        assertThat(read.slips()).isEmpty();
    }

    @Test
    void twoWeighInsCannotTellWhichIsTheSlipSoTheSumHardlyCounts() {
        // 100 kg, then 10 typed for 100 the next day: with only two there's no telling which is
        // wrong, so both are used. The sum is absurd, and counts for almost nothing.
        List<Reading> weighIns = List.of(weighIn(20, 100), weighIn(21, 10));
        NavigableMap<LocalDate, BmrPoint> points =
                run(20, 21, logged(1, 22, 2300, 700), weighIns, new TreeMap<>(), PARAMS);
        BmrPoint point = points.get(day(21));

        assertThat(point.weighIns()).isEqualTo(2);
        assertThat(point.observed()).isCloseTo(2300 - 700 + 7700 * 90, within(1e-6));
        assertThat(point.held()).isTrue();
        // The sum itself is never changed. Its share is cut by (twice its usual distance from the
        // figure ÷ how far out it is)², so the further out it is the less it moves the figure. That
        // distance is the figure's ± and the weigh-ins'; 90 kg in a day is also far more than fat
        // alone goes, which widens the sum's own margin and cuts its share again.
        assertThat(point.observedUsed()).isEqualTo(point.observed());
        assertThat(point.observedSdFast()).isGreaterThan(point.observedSdWeighIns());
        double reach = 2 * Math.sqrt(START_VARIANCE + point.observedSdWeighIns() * point.observedSdWeighIns());
        double away = point.observed() - 2200;
        double share = START_VARIANCE / (START_VARIANCE + point.observedSd() * point.observedSd());
        assertThat(point.lambda()).isCloseTo(share * (reach / away) * (reach / away), within(1e-15));
        assertThat(point.estimate()).isCloseTo(2200 + point.lambda() * away, within(1e-9));
        assertThat(point.estimate() - 2200).isBetween(0.0, 5.0);
        // The figure isn't flagged: it's the sum that's off, and the working says so.
        assertThat(point.lowConfidence()).isFalse();

        BmrPoint unguarded = run(
                        20,
                        21,
                        logged(1, 22, 2300, 700),
                        weighIns,
                        new TreeMap<>(),
                        PARAMS.with(Map.of("bmr.holdToBand", false)))
                .get(day(21));
        // With that turned off it's the sum's own margin alone that keeps it from counting.
        assertThat(unguarded.held()).isFalse();
        assertThat(unguarded.lambda()).isCloseTo(share, within(1e-15));
        assertThat(unguarded.lambda()).isGreaterThan(point.lambda());
    }

    @Test
    void aRunOfDaysLoggedOnlyInPartMovesAPinnedFigureSlowly() {
        // Ninety good days pin it near 1,900. Then three weeks logged about 1,200 kcal short each
        // day: by the end every sum says 700, too far out to be right.
        List<DayInput> days = logged(1, 91, 2400, 500);
        days.addAll(logged(91, 112, 1200, 500));
        NavigableMap<LocalDate, BmrPoint> points = run(1, 111, days, daily(1, 111, 100, 0), new TreeMap<>(), PARAMS);

        BmrPoint pinned = points.get(day(90));
        BmrPoint after = points.get(day(111));
        assertThat(after.observed()).isCloseTo(700, within(1e-9));
        assertThat(after.held()).isTrue();
        // Three weeks on it has moved under a fifth of the way, and it's still inside the expected
        // range.
        double moved = pinned.estimate() - after.estimate();
        assertThat(moved).isBetween(0.0, 200.0);
        assertThat(after.plausibility()).isEqualTo(Plausibility.WITHIN_BAND);

        NavigableMap<LocalDate, BmrPoint> unguarded =
                run(1, 111, days, daily(1, 111, 100, 0), new TreeMap<>(), PARAMS.with(Map.of("bmr.holdToBand", false)));
        assertThat(pinned.estimate() - unguarded.get(day(111)).estimate()).isGreaterThan(moved + 40);
    }

    @Test
    void outsideTheExpectedRangeIsFlaggedNotClamped() {
        // Months of data that say 1,300, far under a starting figure of 2,200 (range 1,650 to 2,970).
        NavigableMap<LocalDate, BmrPoint> points =
                run(1, 200, logged(1, 201, 1800, 500), daily(1, 200, 100, 0), new TreeMap<>(), PARAMS);

        BmrPoint point = points.get(day(200));
        assertThat(point.estimate()).isLessThan(1650);
        assertThat(point.bandLow()).isCloseTo(1650, within(1e-9));
        assertThat(point.plausibility()).isEqualTo(Plausibility.BELOW_BAND);
        assertThat(point.lowConfidence()).isTrue();
    }

    @Test
    void withNoStartingFigureTheFirstSumPinnedTightlyEnoughStands() {
        // Flat weigh-ins 20 days apart pin the sum to about ±272, under a quarter of its 1,600, so it
        // stands.
        BmrPoint point = pointOn(21, logged(1, 21, 2300, 700), daily(1, 21, 100, 0), TestParams.defaults());

        assertThat(point.prior()).isNull();
        assertThat(point.previous()).isNull();
        assertThat(point.lambda()).isEqualTo(1);
        assertThat(point.estimate()).isCloseTo(1600, within(1e-9));
        assertThat(point.estimateSd()).isCloseTo(point.observedSd(), within(1e-9));
        assertThat(point.estimateSd()).isCloseTo(272.2, within(0.1));
        assertThat(point.plausibility()).isEqualTo(Plausibility.NO_PRIOR);
        assertThat(point.bandLow()).isNull();
        // Not yet within a tenth of the figure, so it's an early read.
        assertThat(point.confidence()).isEqualTo(Confidence.EARLY);
    }

    @Test
    void withNoStartingFigureALooseFirstSumDoesntBecomeTheFigure() {
        // Three days in, a little water on the scale reads as a sum thousands of kcal out. With
        // nothing to weigh it against it would be the figure, so it waits.
        List<Reading> weighIns = List.of(weighIn(1, 100), weighIn(2, 100.6), weighIn(3, 99.9), weighIn(4, 100.8));
        NavigableMap<LocalDate, BmrPoint> points =
                run(1, 4, logged(1, 4, 2300, 700), weighIns, new TreeMap<>(), TestParams.defaults());
        BmrPoint point = points.get(day(4));

        assertThat(point.observed()).isNotNull();
        assertThat(point.observedSd()).isGreaterThan(Math.abs(point.observed()) * EvidenceBmr.FIRST_SUM_SHARE);
        assertThat(point.estimate()).isNull();
        assertThat(point.estimateSd()).isNull();
        assertThat(point.confidence()).isNull();
        assertThat(point.lambda()).isZero();
        assertThat(point.gap()).isEqualTo(Gap.NONE);
        assertThat(point.plausibility()).isEqualTo(Plausibility.NO_ESTIMATE);
    }

    @Test
    void withNoStartingFigureLaterSumsRefineTheFirstThatStood() {
        NavigableMap<LocalDate, BmrPoint> points =
                run(1, 60, logged(1, 60, 2300, 700), daily(1, 60, 100, 0), new TreeMap<>(), TestParams.defaults());

        LocalDate first = points.values().stream()
                .filter(p -> p.estimate() != null)
                .findFirst()
                .orElseThrow()
                .date();
        // Two weeks between the first and last weigh-in before a sum is pinned to a quarter of itself.
        assertThat(first).isEqualTo(day(15));
        assertThat(points.get(first).lambda()).isEqualTo(1);
        BmrPoint later = points.get(day(60));
        assertThat(later.previous()).isNotNull();
        assertThat(later.lambda()).isBetween(0.0, 1.0);
        assertThat(later.estimate()).isCloseTo(1600, within(1e-6));
        assertThat(later.estimateSd()).isLessThan(points.get(first).estimateSd());
    }

    @Test
    void nothingAtAllGivesNoEstimate() {
        BmrPoint point = pointOn(21, List.of(), List.of(), TestParams.defaults());

        assertThat(point.estimate()).isNull();
        assertThat(point.estimateSd()).isNull();
        assertThat(point.confidence()).isNull();
        assertThat(point.gap()).isEqualTo(Gap.NO_WEIGH_INS);
        assertThat(point.plausibility()).isEqualTo(Plausibility.NO_ESTIMATE);
        assertThat(point.leaningOnPrior()).isFalse();
    }

    @Test
    void readingsAreComparedOnlyWithinTheLatestDefinition() {
        // A new definition from day 15 reads 3 kg higher: only its seven weigh-ins are used.
        List<Reading> weighIns = new ArrayList<>();
        for (int n = 1; n <= 21; n++) {
            weighIns.add(new Reading(day(n), null, n < 15 ? 100 : 103, n < 15 ? 0 : 1, Provenance.PRECISE));
        }
        BmrPoint point = pointOn(21, logged(1, 21, 2000, 0), weighIns, PARAMS);

        assertThat(point.periodFrom()).isEqualTo(day(15));
        assertThat(point.weighIns()).isEqualTo(7);
        assertThat(point.weightChange()).isCloseTo(0, within(1e-9));
        assertThat(point.observed()).isCloseTo(2000, within(1e-9));

        // And a single weigh-in under a new definition doesn't reach back across the change.
        List<Reading> one = new ArrayList<>(weighIns.subList(0, 14));
        one.add(new Reading(day(21), null, 103, 1, Provenance.PRECISE));
        assertThat(pointOn(21, logged(1, 21, 2000, 0), one, PARAMS).gap()).isEqualTo(Gap.ONE_WEIGH_IN);
    }

    @Test
    void weighInsFilledInFromRecallAreNotMeasured() {
        List<Reading> weighIns =
                List.of(weighIn(1, 100), new Reading(day(11), null, 90, 0, Provenance.RECONSTRUCTED), weighIn(21, 100));

        NavigableMap<LocalDate, Reading> measured = EnergyModel.measured(weighIns);

        assertThat(measured.keySet()).containsExactly(day(1), day(21));
        assertThat(EvidenceBmr.weighIns(measured, day(21), PARAMS).used())
                .extracting(Reading::date)
                .containsExactly(day(1), day(21));
    }

    @ParameterizedTest
    @ValueSource(ints = {7, 10, 14, 21, 28})
    void theSumFindsTheTrueFigureWhateverTheLookBack(int lookBack) {
        // A made-up person whose resting burn is 1,950: eating 2,600 and burning 400 through
        // activity leaves 250 kcal a day, so their weight rises 250 ÷ 7,700 kg a day.
        EngineParams params = PARAMS.with(Map.of("bmr.windowDays", lookBack));
        BmrPoint point = pointOn(40, logged(1, 41, 2600, 400), daily(1, 40, 80, 250.0 / 7700), params);

        assertThat(point.weighIns()).isEqualTo(lookBack);
        assertThat(point.periodDays()).isEqualTo(lookBack - 1);
        assertThat(point.impliedBalance()).isCloseTo(250, within(1e-6));
        assertThat(point.observed()).isCloseTo(1950, within(1e-6));
        // The longer it looks back, the tighter the sum is pinned.
        assertThat(point.observedSd())
                .isCloseTo(7700 * Math.sqrt(2) * point.weighInSwing() / (lookBack - 1), within(1e-6));
    }

    @Test
    void aLongerLookBackPinsTheFigureTighter() {
        List<DayInput> days = logged(1, 121, 2400, 500);
        List<Reading> weighIns = daily(1, 120, 100, 0);
        BmrPoint week = run(1, 120, days, weighIns, new TreeMap<>(), PARAMS.with(Map.of("bmr.windowDays", 7)))
                .get(day(120));
        BmrPoint threeWeeks =
                run(1, 120, days, weighIns, new TreeMap<>(), PARAMS).get(day(120));

        assertThat(week.observedSd()).isGreaterThan(3 * threeWeeks.observedSd());
        assertThat(week.estimateSd()).isGreaterThan(threeWeeks.estimateSd());
        assertThat(threeWeeks.confidence()).isEqualTo(Confidence.FIRM);
    }

    private static List<DayInput> logged(int from, int toExclusive, double intake, double active) {
        List<DayInput> days = new ArrayList<>();
        for (int n = from; n < toExclusive; n++) {
            days.add(closed(n, intake, active));
        }
        return days;
    }

    /** A weigh-in a day from {@code from} to {@code to}, changing {@code perDay} kg each day. */
    private static List<Reading> daily(int from, int to, double start, double perDay) {
        List<Reading> weighIns = new ArrayList<>();
        for (int n = from; n <= to; n++) {
            weighIns.add(weighIn(n, start + perDay * (n - from)));
        }
        return weighIns;
    }

    private BmrPoint pointOn(int n, List<DayInput> days, List<Reading> weighIns, EngineParams params) {
        return pointOn(n, days, weighIns, new TreeMap<>(), params);
    }

    private BmrPoint pointOn(
            int n,
            List<DayInput> days,
            List<Reading> weighIns,
            NavigableMap<LocalDate, Double> trend,
            EngineParams params) {
        return run(n, n, days, weighIns, trend, params).get(day(n));
    }

    private NavigableMap<LocalDate, BmrPoint> run(
            int from,
            int to,
            List<DayInput> days,
            List<Reading> weighIns,
            NavigableMap<LocalDate, Double> trend,
            EngineParams params) {
        NavigableMap<LocalDate, DayInput> byDate = new TreeMap<>();
        days.forEach(d -> byDate.put(d.date(), d));
        NavigableMap<LocalDate, Reading> measured = EnergyModel.measured(weighIns);
        BmrInputs inputs = new BmrInputs(
                byDate,
                trend,
                new TreeSet<>(measured.keySet()),
                measured,
                new TreeSet<>(),
                BodyProfile.UNKNOWN,
                day(from),
                day(to));
        return bmr.estimate(inputs, params);
    }
}
