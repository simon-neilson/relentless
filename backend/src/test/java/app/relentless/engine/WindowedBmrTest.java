package app.relentless.engine;

import static app.relentless.engine.Days.closed;
import static app.relentless.engine.Days.day;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.engine.BmrPoint.Gap;
import app.relentless.engine.BmrPoint.Plausibility;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Estimated BMR, {@code windowed} (SPEC §5.3), against hand-worked numbers. */
class WindowedBmrTest {

    /** The cases here are laid out for a look-back of 21 days, so they say so. */
    private static final EngineParams PARAMS = TestParams.with("bmr.startKcal", 2200, "bmr.windowDays", 21);

    private final WindowedBmr bmr = new WindowedBmr();

    @Test
    void theWorkedExampleFromTheSpec() {
        // 21 days averaging 2,300 kcal in and 700 active, trend weight falling 1.2 kg:
        // implied balance = 7,700 × −1.2 ÷ 21 = −440, so B_obs = 2,300 − 700 + 440 = 2,040.
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 21; n++) {
            days.add(closed(n, 2300, 700));
        }
        days.add(closed(22, 2300, 700));
        BmrPoint point = pointOn(day(21), days, linearTrend(0, 21, 100, 98.8), PARAMS);

        assertThat(point.windowFrom()).isEqualTo(day(1));
        assertThat(point.daysUsed()).isEqualTo(21);
        assertThat(point.coverage()).isCloseTo(1, within(1e-9));
        assertThat(point.weightChange()).isCloseTo(-1.2, within(1e-9));
        assertThat(point.impliedBalance()).isCloseTo(-440, within(1e-9));
        assertThat(point.observed()).isCloseTo(2040, within(1e-9));
        assertThat(point.lambda()).isEqualTo(1);
        assertThat(point.raw()).isCloseTo(2040, within(1e-9));
        assertThat(point.gap()).isEqualTo(Gap.NONE);
        assertThat(point.leaningOnPrior()).isFalse();
    }

    @Test
    void sparseDataLeansOnThePrior() {
        // 7 of 21 days logged: coverage 1/3, λ = (1/3) ÷ 0.7 = 0.476.
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 21; n += 3) {
            days.add(closed(n, 1500, 500));
        }
        BmrPoint point = pointOn(day(21), days, linearTrend(0, 21, 100, 100), PARAMS);

        double lambda = (7.0 / 21) / 0.7;
        assertThat(point.coverage()).isCloseTo(7.0 / 21, within(1e-9));
        assertThat(point.lambda()).isCloseTo(lambda, within(1e-9));
        assertThat(point.observed()).isCloseTo(1000, within(1e-9));
        // 1,000 is under the band (1,650 to 2,970), so it counts as 1,650.
        assertThat(point.observedUsed()).isCloseTo(1650, within(1e-9));
        assertThat(point.raw()).isCloseTo(lambda * 1650 + (1 - lambda) * 2200, within(1e-9));
        assertThat(point.leaningOnPrior()).isTrue();
    }

    @Test
    void provenanceWeightsTheDays() {
        // 14 precise days at 2,000 and 7 reconstructed days at 3,000 (weight 0.5):
        // coverage = (14 + 3.5) ÷ 21; Ī = (14 × 2000 + 3.5 × 3000) ÷ 17.5 = 2,200.
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 21; n++) {
            days.add(n <= 14 ? closed(n, 2000, 0) : Days.reconstructed(n, 3000, 0));
        }
        BmrPoint point = pointOn(day(21), days, linearTrend(0, 21, 100, 100), PARAMS);

        assertThat(point.weightSum()).isCloseTo(17.5, within(1e-9));
        assertThat(point.coverage()).isCloseTo(17.5 / 21, within(1e-9));
        assertThat(point.meanIntake()).isCloseTo(2200, within(1e-9));
        assertThat(point.mix().reconstructed()).isCloseTo(7.0 / 21, within(1e-9));

        BmrPoint estimatedHalf = pointOn(
                day(21),
                days,
                linearTrend(0, 21, 100, 100),
                PARAMS.with(java.util.Map.of("bmr.weightReconstructed", 1.0)));
        assertThat(estimatedHalf.meanIntake()).isCloseTo((14 * 2000 + 7 * 3000) / 21.0, within(1e-9));
    }

    @Test
    void openDaysAreLeftOut() {
        List<DayInput> days = List.of(closed(20, 2000, 500), Days.open(21, 400, 100));
        BmrPoint point = pointOn(day(21), days, linearTrend(0, 21, 100, 100), PARAMS);

        assertThat(point.daysUsed()).isEqualTo(1);
        assertThat(point.meanIntake()).isEqualTo(2000);
    }

    @Test
    void noWeighInsInTheWindowMeansNothingIsObserved() {
        List<DayInput> days = new ArrayList<>();
        for (int n = 30; n <= 50; n++) {
            days.add(closed(n, 1200, 300));
        }
        NavigableMap<LocalDate, Double> trend = new TreeMap<>();
        for (int n = 0; n <= 50; n++) {
            trend.put(day(n), 100.0); // held from one weigh-in on day 0
        }
        BmrInputs inputs = new BmrInputs(
                index(days), trend, new TreeSet<>(List.of(day(0))), BodyProfile.UNKNOWN, day(50), day(50));

        BmrPoint point = bmr.estimate(inputs, PARAMS).get(day(50));

        assertThat(point.gap()).isEqualTo(Gap.NO_WEIGH_INS);
        assertThat(point.observed()).isNull();
        assertThat(point.lambda()).isZero();
        assertThat(point.raw()).isEqualTo(2200);
    }

    @Test
    void weighInsStartingInsideTheWindowUseTheDaysTheyCover() {
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 21; n++) {
            days.add(closed(n, 2000, 0));
        }
        // Weigh-ins from day 11: 10 days, 1 kg down. Implied = 7,700 × −1 ÷ 10 = −770.
        BmrPoint point = pointOn(day(21), days, linearTrend(11, 21, 101, 100), PARAMS);

        assertThat(point.periodFrom()).isEqualTo(day(11));
        assertThat(point.periodDays()).isEqualTo(10);
        assertThat(point.observed()).isCloseTo(2770, within(1e-9));
    }

    @Test
    void smoothingStartsFromThePriorAndFollowsBeta() {
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 30; n++) {
            days.add(closed(n, 1800, 0));
        }
        NavigableMap<LocalDate, Double> trend = linearTrend(0, 30, 100, 100);
        BmrInputs inputs = new BmrInputs(index(days), trend, weighIns(0, 30), BodyProfile.UNKNOWN, day(1), day(3));

        NavigableMap<LocalDate, BmrPoint> points = bmr.estimate(inputs, PARAMS);

        double b1 = 2200 + 0.15 * (points.get(day(1)).raw() - 2200);
        assertThat(points.get(day(1)).previous()).isEqualTo(2200);
        assertThat(points.get(day(1)).estimate()).isCloseTo(b1, within(1e-9));
        double b2 = b1 + 0.15 * (points.get(day(2)).raw() - b1);
        assertThat(points.get(day(2)).estimate()).isCloseTo(b2, within(1e-9));
    }

    @Test
    void outsideTheBandIsFlaggedNotClamped() {
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 21; n++) {
            days.add(closed(n, 1000, 0));
        }
        EngineParams quick = PARAMS.with(java.util.Map.of("bmr.smoothingBeta", 1.0, "bmr.holdToBand", false));
        BmrPoint point = pointOn(day(21), days, linearTrend(0, 21, 100, 100), quick);

        assertThat(point.estimate()).isCloseTo(1000, within(1e-9));
        assertThat(point.bandLow()).isCloseTo(1650, within(1e-9));
        assertThat(point.bandHigh()).isCloseTo(2970, within(1e-9));
        assertThat(point.plausibility()).isEqualTo(Plausibility.BELOW_BAND);
        assertThat(point.held()).isFalse();
        assertThat(point.lowConfidence()).isTrue();
    }

    @Test
    void anOddWeekIsHeldToTheBandAndFlagged() {
        // 7 days of 2,250 in and 520 active while the trend rises 1.5 kg: 7,700 × 1.5 ÷ 7 = 1,650 a
        // day stored, so the sum is 80, far under the band. It counts as the band's edge.
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 7; n++) {
            days.add(closed(n, 2250, 520));
        }
        EngineParams week = PARAMS.with(java.util.Map.of("bmr.windowDays", 7, "bmr.smoothingBeta", 1.0));
        BmrPoint point = pointOn(day(7), days, linearTrend(0, 7, 100, 101.5), week);

        assertThat(point.observed()).isCloseTo(2250 - 520 - 7700 * 1.5 / 7, within(1e-6));
        assertThat(point.held()).isTrue();
        assertThat(point.observedUsed()).isCloseTo(1650, within(1e-9));
        assertThat(point.raw()).isCloseTo(1650, within(1e-9));
        assertThat(point.estimate()).isCloseTo(1650, within(1e-9));
        // In the band, but flagged because this week's sum wasn't.
        assertThat(point.plausibility()).isEqualTo(Plausibility.WITHIN_BAND);
        assertThat(point.lowConfidence()).isTrue();

        BmrPoint above = pointOn(day(7), days, linearTrend(0, 7, 100, 97), week);
        assertThat(above.observed()).isGreaterThan(2970);
        assertThat(above.observedUsed()).isCloseTo(2970, within(1e-9));
        assertThat(above.held()).isTrue();
    }

    @Test
    void aChangeOfDefinitionStartsTheWeightChangeAgain() {
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 21; n++) {
            days.add(closed(n, 2000, 0));
        }
        NavigableMap<LocalDate, Double> trend = linearTrend(0, 21, 100, 100);
        // A new definition from day 15 reads 3 kg higher: the trend restarts there.
        for (int n = 15; n <= 21; n++) {
            trend.put(day(n), 103.0);
        }
        NavigableSet<LocalDate> weighIns = new TreeSet<>(trend.keySet());
        NavigableSet<LocalDate> restarts = new TreeSet<>(List.of(day(15)));
        BmrInputs inputs = new BmrInputs(index(days), trend, weighIns, restarts, BodyProfile.UNKNOWN, day(21), day(21));

        BmrPoint point = bmr.estimate(inputs, PARAMS).get(day(21));

        assertThat(point.periodFrom()).isEqualTo(day(15));
        assertThat(point.weightChange()).isCloseTo(0, within(1e-9));
        assertThat(point.periodDays()).isEqualTo(6);
    }

    @Test
    void withoutAPriorTheObservedValueStandsAlone() {
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 5; n++) {
            days.add(closed(n, 2000, 0));
        }
        BmrPoint point = pointOn(day(21), days, linearTrend(0, 21, 100, 100), TestParams.with("bmr.windowDays", 21));

        assertThat(point.prior()).isNull();
        assertThat(point.lambda()).isEqualTo(1);
        assertThat(point.raw()).isEqualTo(2000);
        assertThat(point.plausibility()).isEqualTo(Plausibility.NO_PRIOR);
    }

    @Test
    void daysWithOnlyTheWatchsDataDontCount() {
        // Two weeks of watch data with no food logged, then a week logged in full. Only the logged
        // week is observed: the watch-only days add nothing to coverage and aren't read as 0 eaten,
        // which would have pulled B_obs far below the band.
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 14; n++) {
            days.add(Days.deviceOnly(n, 700));
        }
        for (int n = 15; n <= 21; n++) {
            days.add(closed(n, 2300, 700));
        }
        BmrPoint point = pointOn(day(21), days, linearTrend(0, 21, 100, 98.8), PARAMS);

        assertThat(point.daysUsed()).isEqualTo(7);
        assertThat(point.coverage()).isCloseTo(7.0 / 21, within(1e-9));
        assertThat(point.meanIntake()).isCloseTo(2300, within(1e-9));
        assertThat(point.meanActive()).isCloseTo(700, within(1e-9));
        assertThat(point.observed()).isCloseTo(2040, within(1e-9));
        assertThat(point.held()).isFalse();
        assertThat(point.lambda()).isCloseTo((7.0 / 21) / 0.7, within(1e-9));
    }

    @Test
    void aWindowOfOnlyWatchDataLeansWhollyOnThePrior() {
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 21; n++) {
            days.add(Days.deviceOnly(n, 700));
        }
        BmrPoint point = pointOn(day(21), days, linearTrend(0, 21, 100, 98.8), PARAMS);

        assertThat(point.daysUsed()).isZero();
        assertThat(point.coverage()).isZero();
        assertThat(point.gap()).isEqualTo(Gap.NO_COMPLETE_DAYS);
        assertThat(point.observed()).isNull();
        assertThat(point.held()).isFalse();
        assertThat(point.raw()).isEqualTo(2200);
        assertThat(point.lowConfidence()).isFalse();
    }

    @Test
    void aDayClosedByHandWithNothingLoggedCountsAsZero() {
        List<DayInput> days = new ArrayList<>();
        for (int n = 1; n <= 20; n++) {
            days.add(closed(n, 2300, 700));
        }
        days.add(Days.fasting(21, 700));
        BmrPoint point = pointOn(day(21), days, linearTrend(0, 21, 100, 98.8), PARAMS);

        assertThat(point.daysUsed()).isEqualTo(21);
        assertThat(point.meanIntake()).isCloseTo(2300.0 * 20 / 21, within(1e-9));
    }

    @Test
    void nothingAtAllGivesNoEstimate() {
        BmrPoint point = pointOn(day(21), List.of(), new TreeMap<>(), TestParams.defaults());

        assertThat(point.estimate()).isNull();
        assertThat(point.coverage()).isZero();
        assertThat(point.gap()).isEqualTo(Gap.NO_COMPLETE_DAYS);
        assertThat(point.plausibility()).isEqualTo(Plausibility.NO_ESTIMATE);
    }

    private BmrPoint pointOn(
            LocalDate day, List<DayInput> days, NavigableMap<LocalDate, Double> trend, EngineParams params) {
        NavigableSet<LocalDate> weighIns = new TreeSet<>(trend.keySet());
        BmrInputs inputs = new BmrInputs(index(days), trend, weighIns, BodyProfile.UNKNOWN, day, day);
        return bmr.estimate(inputs, params).get(day);
    }

    private static NavigableMap<LocalDate, DayInput> index(List<DayInput> days) {
        NavigableMap<LocalDate, DayInput> map = new TreeMap<>();
        days.forEach(d -> map.put(d.date(), d));
        return map;
    }

    private static NavigableSet<LocalDate> weighIns(int from, int to) {
        NavigableSet<LocalDate> dates = new TreeSet<>();
        for (int n = from; n <= to; n++) {
            dates.add(day(n));
        }
        return dates;
    }

    /** A trend falling or rising in a straight line from day {@code from} to day {@code to}. */
    private static NavigableMap<LocalDate, Double> linearTrend(int from, int to, double start, double end) {
        NavigableMap<LocalDate, Double> trend = new TreeMap<>();
        for (int n = from; n <= to; n++) {
            trend.put(day(n), start + (end - start) * (n - from) / (to - from));
        }
        return trend;
    }
}
