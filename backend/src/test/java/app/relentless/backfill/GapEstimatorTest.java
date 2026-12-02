package app.relentless.backfill;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.backfill.GapEstimator.ActivityBasis;
import app.relentless.backfill.GapEstimator.DayEstimate;
import app.relentless.backfill.GapEstimator.DayFacts;
import app.relentless.backfill.GapEstimator.Gap;
import app.relentless.backfill.GapEstimator.Inputs;
import app.relentless.backfill.GapEstimator.Nutrition;
import app.relentless.backfill.GapEstimator.Params;
import app.relentless.backfill.GapEstimator.WeighIn;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** Backfilled estimates from a weight change across a gap (FR-BACK-08), with made-up figures. */
class GapEstimatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
    private static final LocalDate FIRST_USE = LocalDate.of(2026, 10, 1);
    private static final Params PARAMS = new Params(90, 3, 14, 1000, 0.5, 28, 7700, 10, 3);

    /** 150 g protein, 200 g carbs, 60 g fat: 1,940 kcal. */
    private static final Nutrition USUAL = new Nutrition(150, 200, 60, 50, 0, 0);

    private final NavigableMap<LocalDate, DayFacts> days = new TreeMap<>();
    private final List<WeighIn> weighIns = new ArrayList<>();

    /** Every day logged from first use to today, at 2,000 BMR, 400 active and a 300 kcal deficit. */
    private GapEstimatorTest everyDayLogged() {
        for (LocalDate d = FIRST_USE; !d.isAfter(TODAY); d = d.plusDays(1)) {
            days.put(d, new DayFacts(1940.0, USUAL, 400.0, 8000.0, 2000.0, -300.0));
        }
        return this;
    }

    /** Takes food off a run of days; their activity and the rest stay. */
    private GapEstimatorTest noFood(LocalDate from, LocalDate to) {
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            days.put(d, new DayFacts(null, null, null, null, 2000.0, null));
        }
        return this;
    }

    private GapEstimatorTest weigh(LocalDate date, double kg) {
        weighIns.add(new WeighIn(date, kg));
        weighIns.sort(java.util.Comparator.comparing(WeighIn::date));
        return this;
    }

    private List<Gap> gaps() {
        return GapEstimator.gaps(new Inputs(TODAY, FIRST_USE, days, weighIns, PARAMS));
    }

    /** Backfill history: the whole history, and weigh-ins up to 30 days from a gap (FR-BACK-09). */
    private List<Gap> historyGaps() {
        Params wide = new Params(400, 3, 14, 1000, 0.5, 28, 7700, 10, 30);
        return GapEstimator.gaps(new Inputs(TODAY, null, days, weighIns, wide));
    }

    private static LocalDate nov(int day) {
        return LocalDate.of(2026, 11, day);
    }

    @Test
    void aSevenDayGapBlendsTheWeightChangeWithTheRecentAverageAndFillsEachDay() {
        everyDayLogged().noFood(nov(20), nov(26)).weigh(nov(19), 100.0).weigh(nov(27), 99.2);

        List<Gap> gaps = gaps();

        assertThat(gaps).hasSize(1);
        Gap gap = gaps.getFirst();
        assertThat(gap.from()).isEqualTo(nov(20));
        assertThat(gap.to()).isEqualTo(nov(26));
        // −0.8 kg over 8 days is −0.1 kg a day: a deficit of 770 kcal a day by weight alone.
        assertThat(gap.weight().kgPerDay()).isCloseTo(-0.1, within(1e-9));
        assertThat(gap.weightBalance()).isCloseTo(-770, within(1e-6));
        // A 7-day gap trusts weight half; the other half is the recent −300.
        assertThat(gap.trust()).isEqualTo(0.5);
        assertThat(gap.balance()).isCloseTo(-535, within(1e-6));
        assertThat(gap.capped()).isFalse();
        assertThat(gap.days().getFirst().foodWorking().get(1)).startsWith("A 7-day gap uses 50% weight change");

        DayEstimate day = gap.days().getFirst();
        // Nothing recorded, so the usual 400 active kcal and 8,000 steps.
        assertThat(day.activityBasis()).isEqualTo(ActivityBasis.TYPICAL);
        assertThat(day.burn()).isEqualTo(2400);
        assertThat(day.target()).isCloseTo(1865, within(1e-6));
        assertThat(day.activity().steps()).isEqualTo(8000);
        assertThat(day.activity().activeKcal()).isEqualByComparingTo("400");
        // Calories follow from the macros, which keep the usual split.
        assertThat(day.food().kcal().doubleValue()).isCloseTo(1865, within(2.0));
        double protein = day.food().proteinG().doubleValue();
        double carbs = day.food().carbsG().doubleValue();
        assertThat(protein / carbs).isCloseTo(150.0 / 200, within(0.01));
        assertThat(day.food().sugarG()).isNotNull();
        assertThat(day.food().fibreG()).isNull();
        assertThat(gap.days()).hasSize(7);
    }

    @Test
    void aGapDayGetsEverydayMovementOnlyWithNoSessionsBurn() {
        // Made-up figures. Four days a week of sessions burning 500 kcal on top of 400 everyday kcal.
        for (LocalDate d = FIRST_USE; !d.isAfter(TODAY); d = d.plusDays(1)) {
            boolean session = d.getDayOfWeek().getValue() <= 4;
            days.put(
                    d,
                    new DayFacts(
                            1940.0, USUAL, session ? 900.0 : 400.0, 8000.0, 2000.0, -300.0, session ? 500.0 : null));
        }
        noFood(nov(20), nov(26)).weigh(nov(19), 100.0).weigh(nov(27), 99.2);

        Gap gap = gaps().getFirst();

        // The usual day is steps and everyday burn only: no session is assumed on a gap day (FR-TRN-45).
        assertThat(gap.typicalActiveKcal()).isCloseTo(400, within(1e-9));
        DayEstimate day = gap.days().getFirst();
        assertThat(day.activityBasis()).isEqualTo(ActivityBasis.TYPICAL);
        assertThat(day.activity().activeKcal()).isEqualByComparingTo("400");
        assertThat(day.activity().steps()).isEqualTo(8000);
        assertThat(day.burn()).isEqualTo(2400);
        assertThat(day.activityWorking().getFirst())
                .contains("everyday movement")
                .contains("workouts left out");
    }

    @Test
    void aSessionsBurnLargerThanTheDaysActiveFigureLeavesZeroNotLess() {
        assertThat(new DayFacts(null, null, 300.0, null, null, null, 450.0).everydayKcal())
                .isZero();
        assertThat(new DayFacts(null, null, null, null, null, null, 450.0).everydayKcal())
                .isNull();
        assertThat(new DayFacts(null, null, 300.0, null, null, null).everydayKcal())
                .isEqualTo(300.0);
    }

    @Test
    void recordedActivityIsKeptAndOnlyTheMissingPartIsEstimated() {
        everyDayLogged().noFood(nov(20), nov(26)).weigh(nov(19), 100.0).weigh(nov(27), 99.2);
        // A gym day the watch recorded, and a day with a little food logged.
        days.put(nov(22), new DayFacts(null, null, 900.0, 15000.0, 2000.0, null));
        days.put(nov(24), new DayFacts(500.0, new Nutrition(30, 60, 15, 10, 0, 0), null, null, 2000.0, null));

        Gap gap = gaps().getFirst();

        DayEstimate gym = gap.days().get(2);
        assertThat(gym.activityBasis()).isEqualTo(ActivityBasis.RECORDED);
        assertThat(gym.activity()).isNull();
        assertThat(gym.burn()).isEqualTo(2900);
        assertThat(gym.food().kcal().doubleValue()).isCloseTo(2365, within(2.0));

        DayEstimate partial = gap.days().get(4);
        assertThat(partial.loggedKcal()).isEqualTo(500);
        assertThat(partial.food().kcal().doubleValue()).isCloseTo(1365, within(2.0));
        assertThat(String.join(" ", partial.foodWorking())).contains("500 kcal was logged, so 1,365 kcal is estimated");
    }

    @Test
    void allWeighInsAroundTheGapAreFittedSoOneHeavyMorningDoesntDecideIt() {
        everyDayLogged().noFood(nov(20), nov(26));
        weigh(nov(17), 100.2).weigh(nov(18), 100.1).weigh(nov(19), 100.0);
        // A salty dinner: the first morning after reads 1 kg heavy, then it settles.
        weigh(nov(27), 100.2).weigh(nov(28), 99.1).weigh(nov(29), 99.0);

        Gap gap = gaps().getFirst();

        assertThat(gap.weight().weighIns()).isEqualTo(6);
        // Still a loss, though the first morning after was heavier than the last before.
        assertThat(gap.weight().kgPerDay()).isNegative();
    }

    @Test
    void aLongGapTrustsTheWeightFullyAndTheBalanceIsCapped() {
        everyDayLogged().noFood(nov(1), nov(20)).weigh(nov(1), 104.0).weigh(nov(21), 100.0);

        Gap gap = gaps().getFirst();

        // −4 kg in 20 days is 1,540 kcal a day, more than the cap.
        assertThat(gap.trust()).isEqualTo(1.0);
        assertThat(gap.weightBalance()).isCloseTo(-1540, within(1e-6));
        assertThat(gap.balance()).isEqualTo(-1000);
        assertThat(gap.capped()).isTrue();
        assertThat(String.join(" ", gap.days().getFirst().foodWorking())).contains("the most it assumes");
    }

    @Test
    void aGapNeedsAWeighInOnEachSide() {
        everyDayLogged().noFood(nov(20), nov(26)).weigh(nov(10), 100.0).weigh(nov(27), 99.2);

        assertThat(gaps()).isEmpty();
    }

    @Test
    void aGapNeedsALoggedDayAfterIt() {
        everyDayLogged().noFood(nov(20), nov(30)).weigh(nov(19), 100.0).weigh(nov(30), 99.2);

        assertThat(gaps()).isEmpty();
    }

    @Test
    void nothingBeforeFirstUseIsAGap() {
        everyDayLogged();
        days.headMap(FIRST_USE, false).clear();
        weigh(FIRST_USE.minusDays(5), 101).weigh(FIRST_USE.plusDays(1), 100.5);

        assertThat(gaps()).isEmpty();
    }

    @Test
    void aDayWithEnoughFoodLoggedIsntAGap() {
        everyDayLogged();
        days.put(nov(20), new DayFacts(1200.0, USUAL, null, null, 2000.0, null));
        weigh(nov(19), 100.0).weigh(nov(21), 99.9);

        assertThat(gaps()).isEmpty();
    }

    @Test
    void withTooFewLoggedDaysTheStandardSplitIsUsed() {
        noFood(FIRST_USE, nov(26));
        days.put(nov(19), new DayFacts(1940.0, USUAL, 400.0, 8000.0, 2000.0, -300.0));
        days.put(nov(27), new DayFacts(1940.0, USUAL, 400.0, 8000.0, 2000.0, -300.0));
        weigh(nov(19), 100.0).weigh(nov(27), 99.2);

        Gap gap = gaps().getFirst();

        assertThat(gap.split().daysUsed()).isZero();
        DayEstimate day = gap.days().getFirst();
        // 25% protein of the estimate.
        assertThat(day.food().proteinG().doubleValue() * 4 / day.food().kcal().doubleValue())
                .isCloseTo(0.25, within(0.01));
        assertThat(String.join(" ", day.foodWorking())).contains("standard split");
    }

    @Test
    void theSplitComesFromTheLastLoggedDaysNotJustTheCalendarWindow() {
        // Made-up figures. A month of usual days, then a sparse month with only three
        // high-protein days logged, then the gap.
        everyDayLogged().noFood(LocalDate.of(2026, 10, 20), nov(26));
        Nutrition highProtein = new Nutrition(250, 100, 60, 20, 0, 0);
        for (int day : new int[] {15, 17, 19}) {
            days.put(nov(day), new DayFacts(1940.0, highProtein, 400.0, 8000.0, 2000.0, -300.0));
        }
        weigh(nov(19), 100.0).weigh(nov(27), 99.2);

        Gap gap = gaps().stream()
                .filter(g -> g.from().equals(nov(20)))
                .findFirst()
                .orElseThrow();

        // Every logged day, up to 28: the three high-protein days and the 19 usual ones from first use.
        assertThat(gap.split().daysUsed()).isEqualTo(22);
        DayEstimate day = gap.days().getFirst();
        double protein = day.food().proteinG().doubleValue();
        double carbs = day.food().carbsG().doubleValue();
        double expected = (3 * 250 + 19 * 150) / (double) (3 * 100 + 19 * 200);
        assertThat(protein / carbs).isCloseTo(expected, within(0.01));
        assertThat(String.join(" ", day.foodWorking())).contains("your last 22 logged days");
    }

    @Test
    void newestGapComesFirstAndEveryWorkingLineFitsAnEntry() {
        everyDayLogged()
                .noFood(nov(5), nov(8))
                .noFood(nov(20), nov(26))
                .weigh(nov(4), 101.0)
                .weigh(nov(9), 100.6)
                .weigh(nov(19), 100.0)
                .weigh(nov(27), 99.2);

        List<Gap> gaps = gaps();

        assertThat(gaps).extracting(Gap::from).containsExactly(nov(20), nov(5));
        for (Gap gap : gaps) {
            for (DayEstimate day : gap.days()) {
                assertThat(day.foodWorking())
                        .hasSizeLessThanOrEqualTo(10)
                        .allSatisfy(line -> assertThat(line).hasSizeLessThanOrEqualTo(200));
                assertThat(day.activityWorking())
                        .allSatisfy(line -> assertThat(line).hasSizeLessThanOrEqualTo(200));
            }
        }
    }

    @Test
    void forTheHistoryTheNearestWeighInsUpToTheLimitBoundAGap() {
        everyDayLogged().noFood(nov(10), nov(19));
        // Weighed only every few weeks, as an old spreadsheet might be.
        weigh(LocalDate.of(2026, 10, 20), 101.0).weigh(nov(3), 100.6).weigh(nov(28), 99.4);

        assertThat(gaps()).as("the Log's prompt keeps to 3 days").isEmpty();

        Gap gap = historyGaps().getFirst();

        assertThat(gap.from()).isEqualTo(nov(10));
        assertThat(gap.to()).isEqualTo(nov(19));
        // Only the nearest weigh-in on each side widens the fit, not the one in October.
        assertThat(gap.weight().weighIns()).isEqualTo(2);
        assertThat(gap.weight().first()).isEqualTo(nov(3));
        assertThat(gap.weight().last()).isEqualTo(nov(28));
        assertThat(gap.weight().kgPerDay()).isCloseTo(-1.2 / 25, within(1e-9));
    }

    @Test
    void forTheHistoryAWeighInBeyondTheLimitStillLeavesNoGap() {
        everyDayLogged()
                .noFood(nov(10), nov(19))
                .weigh(LocalDate.of(2026, 10, 1), 101.0)
                .weigh(nov(21), 100.0);

        assertThat(historyGaps()).isEmpty();
    }

    @Test
    void forTheHistoryDaysBeforeFirstUseAreGapsToo() {
        everyDayLogged();
        days.headMap(FIRST_USE, false).clear();
        for (LocalDate d = LocalDate.of(2026, 8, 1); d.isBefore(LocalDate.of(2026, 9, 1)); d = d.plusDays(1)) {
            days.put(d, new DayFacts(1940.0, USUAL, 400.0, 8000.0, 2000.0, -300.0));
        }
        weigh(LocalDate.of(2026, 8, 30), 102.0).weigh(LocalDate.of(2026, 10, 2), 101.0);

        assertThat(gaps()).isEmpty();
        Gap gap = historyGaps().getFirst();
        assertThat(gap.from()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(gap.to()).isEqualTo(LocalDate.of(2026, 9, 30));
    }
}
