package app.relentless.goals;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalMaths.Days;
import app.relentless.goals.GoalMaths.Judgement;
import app.relentless.goals.GoalMaths.Spec;
import app.relentless.goals.GoalsApi.GoalStatus;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** How goals are judged (FR-GOAL-04), with made-up figures. */
class GoalMathsTest {

    // A Wednesday; the week starts on Monday the 23rd.
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);

    private static Spec spec(TargetComparator c, double target, TargetCadence cadence, boolean additive) {
        return new Spec(c, target, null, cadence, additive, LocalDate.of(2026, 1, 1), null, false);
    }

    private static Days days(TreeMap<LocalDate, Double> values) {
        return new Days(values, TODAY, DayOfWeek.MONDAY);
    }

    @Test
    void anAtLeastDailyGoalIsNotJudgedWhileTheDayIsOpen() {
        var values = new TreeMap<LocalDate, Double>();
        values.put(TODAY, 90.0);
        Judgement j =
                GoalMaths.judge(spec(TargetComparator.AT_LEAST, 150, TargetCadence.DAILY, true), days(values), TODAY);
        assertThat(j.status()).isEqualTo(GoalStatus.TO_GO);
        assertThat(j.progress()).isEqualTo(0.6);
    }

    @Test
    void aWholeReadingClosesTodaySoShortOfTargetIsBehindNotToGo() {
        var values = new TreeMap<LocalDate, Double>();
        values.put(TODAY, 7.0);
        Spec whole = new Spec(
                TargetComparator.AT_LEAST,
                8,
                null,
                TargetCadence.DAILY,
                false,
                LocalDate.of(2026, 1, 1),
                null,
                false,
                true);
        assertThat(GoalMaths.judge(whole, days(values), TODAY).status()).isEqualTo(GoalStatus.BEHIND);
        values.put(TODAY, 8.5);
        assertThat(GoalMaths.judge(whole, days(values), TODAY).status()).isEqualTo(GoalStatus.DONE);
    }

    @Test
    void aWholeReadingNotYetInLeavesTodayWithNoData() {
        Spec whole = new Spec(
                TargetComparator.AT_LEAST,
                8,
                null,
                TargetCadence.DAILY,
                false,
                LocalDate.of(2026, 1, 1),
                null,
                false,
                true);
        assertThat(GoalMaths.judge(whole, days(new TreeMap<>()), TODAY).status())
                .isEqualTo(GoalStatus.NO_DATA);
    }

    @Test
    void aClosedDayShortOfTargetRunsFromBehindToOffTrack() {
        var values = new TreeMap<LocalDate, Double>();
        LocalDate yesterday = TODAY.minusDays(1);
        values.put(yesterday, 140.0);
        Judgement close = GoalMaths.judge(
                spec(TargetComparator.AT_LEAST, 150, TargetCadence.DAILY, true), days(values), yesterday);
        assertThat(close.status()).isEqualTo(GoalStatus.BEHIND);
        values.put(yesterday, 40.0);
        Judgement far = GoalMaths.judge(
                spec(TargetComparator.AT_LEAST, 150, TargetCadence.DAILY, true), days(values), yesterday);
        assertThat(far.status()).isEqualTo(GoalStatus.OFF_TRACK);
        assertThat(far.severity()).isGreaterThan(close.severity());
    }

    @Test
    void aClosedDayWithNothingLoggedIsNoDataNotZero() {
        Judgement j = GoalMaths.judge(
                spec(TargetComparator.AT_LEAST, 150, TargetCadence.DAILY, true),
                days(new TreeMap<>()),
                TODAY.minusDays(2));
        assertThat(j.status()).isEqualTo(GoalStatus.NO_DATA);
        assertThat(j.value()).isNull();
    }

    @Test
    void anAtMostDailyGoalOverTheLimitIsOff() {
        var values = new TreeMap<LocalDate, Double>();
        values.put(TODAY, 4.0);
        Judgement j =
                GoalMaths.judge(spec(TargetComparator.AT_MOST, 2, TargetCadence.DAILY, true), days(values), TODAY);
        assertThat(j.status()).isEqualTo(GoalStatus.OFF_TRACK);
    }

    @Test
    void aWeeklyGoalIsJudgedOnPace() {
        // Wednesday, open: 2.5 days of 7 gone, so 4 sessions a week expects about 1.4.
        var values = new TreeMap<LocalDate, Double>();
        values.put(MONDAY, 1.0);
        values.put(MONDAY.plusDays(1), 1.0);
        Judgement onPace =
                GoalMaths.judge(spec(TargetComparator.AT_LEAST, 4, TargetCadence.WEEKLY, true), days(values), TODAY);
        assertThat(onPace.status()).isEqualTo(GoalStatus.ON_TRACK);
        assertThat(onPace.value()).isEqualTo(2.0);
        assertThat(onPace.from()).isEqualTo(MONDAY);

        Judgement behind = GoalMaths.judge(
                spec(TargetComparator.AT_LEAST, 4, TargetCadence.WEEKLY, true), days(new TreeMap<>()), TODAY);
        assertThat(behind.status()).isIn(GoalStatus.BEHIND, GoalStatus.OFF_TRACK);
    }

    @Test
    void aWeeklyExactCountStillCarriesItsPace() {
        // An exact count, such as 4 sessions a week, is a total, so Today's line says what's left
        // this week rather than a daily average.
        var values = new TreeMap<LocalDate, Double>();
        values.put(MONDAY, 1.0);
        values.put(MONDAY.plusDays(1), 2.0);
        Judgement j = GoalMaths.judge(spec(TargetComparator.EQUAL, 4, TargetCadence.WEEKLY, true), days(values), TODAY);
        assertThat(j.value()).isEqualTo(3.0);
        assertThat(j.expected()).isNotNull();
    }

    @Test
    void aWeeklyLimitAheadOfPaceIsBehindAndOverItIsOff() {
        var values = new TreeMap<LocalDate, Double>();
        values.put(MONDAY, 7.0);
        Judgement j =
                GoalMaths.judge(spec(TargetComparator.AT_MOST, 8, TargetCadence.WEEKLY, true), days(values), TODAY);
        assertThat(j.status()).isEqualTo(GoalStatus.BEHIND);
        values.put(TODAY, 3.0);
        Judgement over =
                GoalMaths.judge(spec(TargetComparator.AT_MOST, 8, TargetCadence.WEEKLY, true), days(values), TODAY);
        assertThat(over.status()).isEqualTo(GoalStatus.OFF_TRACK);
    }

    @Test
    void aByDateGoalFollowsTheLineFromTheStart() {
        LocalDate start = LocalDate.of(2026, 11, 1);
        Spec spec = new Spec(
                TargetComparator.AT_MOST, 90, null, TargetCadence.BY_DATE, false, start, start.plusDays(100), false);
        var values = new TreeMap<LocalDate, Double>();
        values.put(start, 100.0);
        // 24 days in, the line is at 97.6.
        values.put(TODAY.minusDays(1), 97.0);
        Judgement ahead = GoalMaths.judge(spec, days(values), TODAY);
        assertThat(ahead.status()).isEqualTo(GoalStatus.ON_TRACK);
        assertThat(ahead.start()).isEqualTo(100.0);
        assertThat(ahead.expected()).isEqualTo(97.6);
        assertThat(ahead.progress()).isEqualTo(0.3, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(ahead.neededPerWeek()).isNegative();

        values.put(TODAY.minusDays(1), 99.5);
        Judgement behind = GoalMaths.judge(spec, days(values), TODAY);
        assertThat(behind.status()).isIn(GoalStatus.BEHIND, GoalStatus.OFF_TRACK);
    }

    @Test
    void aDailyHabitMissedOnAClosedDayIsOffAndTheStreakCounts() {
        Spec habit = new Spec(
                TargetComparator.AT_LEAST, 1, null, TargetCadence.DAILY, true, LocalDate.of(2026, 1, 1), null, true);
        var values = new TreeMap<LocalDate, Double>();
        values.put(TODAY.minusDays(1), 1.0);
        values.put(TODAY.minusDays(2), 1.0);
        values.put(TODAY.minusDays(3), 1.0);
        assertThat(GoalMaths.judge(habit, days(values), TODAY).status()).isEqualTo(GoalStatus.TO_GO);
        assertThat(GoalMaths.streak(days(values), TODAY)).isEqualTo(3);
        assertThat(GoalMaths.judge(habit, days(values), TODAY.minusDays(4)).status())
                .isEqualTo(GoalStatus.OFF_TRACK);
        values.put(TODAY, 1.0);
        assertThat(GoalMaths.judge(habit, days(values), TODAY).status()).isEqualTo(GoalStatus.DONE);
        assertThat(GoalMaths.streak(days(values), TODAY)).isEqualTo(4);
    }

    @Test
    void historyHoldsTheSevenPeriodsBeforeOldestFirst() {
        Spec habit = new Spec(
                TargetComparator.AT_LEAST, 1, null, TargetCadence.DAILY, true, LocalDate.of(2026, 1, 1), null, true);
        var values = new TreeMap<LocalDate, Double>();
        values.put(TODAY.minusDays(1), 1.0);
        assertThat(GoalMaths.history(habit, days(values), TODAY))
                .hasSize(7)
                .endsWith(GoalStatus.DONE)
                .startsWith(GoalStatus.OFF_TRACK);
    }

    @Test
    void historyLeavesOutPeriodsBeforeTheGoalStarted() {
        Spec habit =
                new Spec(TargetComparator.AT_LEAST, 1, null, TargetCadence.DAILY, true, TODAY.minusDays(2), null, true);
        assertThat(GoalMaths.history(habit, days(new TreeMap<>()), TODAY)).hasSize(2);
    }

    /**
     * A weight trend from {@code from} to today, every day, running from {@code first} to {@code
     * last} in a straight line, as the timeline gives it between weigh-ins.
     */
    private static TreeMap<LocalDate, Double> trend(LocalDate from, double first, double last) {
        var values = new TreeMap<LocalDate, Double>();
        long span = java.time.temporal.ChronoUnit.DAYS.between(from, TODAY);
        for (long i = 0; i <= span; i++) {
            values.put(from.plusDays(i), first + (last - first) * i / span);
        }
        return values;
    }

    private static Days weighIns(TreeMap<LocalDate, Double> values, LocalDate... days) {
        return new Days(values, TODAY, DayOfWeek.MONDAY, new java.util.TreeSet<>(java.util.List.of(days)));
    }

    private static Spec ongoingWeight(TargetComparator c, LocalDate start) {
        return new Spec(c, 95, null, TargetCadence.ONGOING, false, start, null, false);
    }

    @Test
    void anOngoingLevelHeadingForItsTargetIsOnTrackAndFillsFromWhereItStarted() {
        // About 95, from 102 when it started 30 days ago, and coming down: weighed in weekly.
        LocalDate start = TODAY.minusDays(30);
        var values = trend(start, 102, 100.6);
        Days days = weighIns(
                values, start, TODAY.minusDays(23), TODAY.minusDays(16), TODAY.minusDays(9), TODAY.minusDays(2));
        Judgement j = GoalMaths.judge(ongoingWeight(TargetComparator.EQUAL, start), days, TODAY);
        assertThat(j.status()).isEqualTo(GoalStatus.ON_TRACK);
        assertThat(j.start()).isEqualTo(102.0);
        assertThat(j.change()).isNegative();
        assertThat(j.progress()).isBetween(0.15, 0.3);
    }

    @Test
    void anOngoingLevelHoldingSteadyIsBehindAndMovingAwayIsWorse() {
        LocalDate start = TODAY.minusDays(30);
        LocalDate[] weekly = {start, TODAY.minusDays(23), TODAY.minusDays(16), TODAY.minusDays(9), TODAY.minusDays(2)};
        Judgement steady = GoalMaths.judge(
                ongoingWeight(TargetComparator.AT_MOST, start), weighIns(trend(start, 101, 101), weekly), TODAY);
        assertThat(steady.status()).isEqualTo(GoalStatus.BEHIND);

        Judgement away = GoalMaths.judge(
                ongoingWeight(TargetComparator.AT_MOST, start), weighIns(trend(start, 99, 103), weekly), TODAY);
        assertThat(away.status()).isIn(GoalStatus.BEHIND, GoalStatus.OFF_TRACK);
        assertThat(away.change()).isPositive();
    }

    @Test
    void anOngoingLevelWithOneWeighInIsTooEarlyNotBehind() {
        LocalDate start = TODAY.minusDays(30);
        Judgement j = GoalMaths.judge(
                ongoingWeight(TargetComparator.EQUAL, start),
                weighIns(trend(start, 101, 100.8), TODAY.minusDays(1)),
                TODAY);
        assertThat(j.status()).isEqualTo(GoalStatus.TOO_EARLY);
        assertThat(j.value()).isNotNull();
        assertThat(j.change()).isNull();
    }

    @Test
    void aLevelWithNoWeighInInThePeriodIsNoDataEvenThoughTheTrendRunsOn() {
        LocalDate start = TODAY.minusDays(60);
        // Weighed in 30 and 10 days ago; the trend fills every day, but nothing was measured this week.
        Days days = weighIns(trend(start, 104, 100.8), TODAY.minusDays(30), TODAY.minusDays(10));
        assertThat(GoalMaths.judge(ongoingWeight(TargetComparator.EQUAL, start), days, TODAY)
                        .status())
                .isEqualTo(GoalStatus.NO_DATA);
        assertThat(GoalMaths.history(ongoingWeight(TargetComparator.EQUAL, start), days, TODAY))
                .filteredOn(s -> s == GoalStatus.NO_DATA)
                .hasSize(5);

        Spec byDate = new Spec(
                TargetComparator.AT_MOST, 95, null, TargetCadence.BY_DATE, false, start, TODAY.plusDays(100), false);
        assertThat(GoalMaths.judge(byDate, days, TODAY).status()).isEqualTo(GoalStatus.NO_DATA);
        assertThat(GoalMaths.judge(byDate, days, TODAY.minusDays(10)).status()).isNotEqualTo(GoalStatus.NO_DATA);
    }

    // --- Money months (FR-MON-10, FR-MON-11) ---

    private static Days month(TreeMap<LocalDate, Double> values, LocalDate judgedTo) {
        return new Days(values, TODAY, DayOfWeek.MONDAY, new java.util.TreeSet<>(values.keySet()), 15, 0.25, judgedTo);
    }

    private static TreeMap<LocalDate, Double> spent(LocalDate from, LocalDate to, double total) {
        var values = new TreeMap<LocalDate, Double>();
        long n = java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            values.put(d, total / n);
        }
        return values;
    }

    @Test
    void aMoneyMonthStartsOnTheChosenDay() {
        assertThat(GoalMaths.monthOf(TODAY, 15)).isEqualTo(LocalDate.of(2026, 11, 15));
        assertThat(GoalMaths.monthOf(LocalDate.of(2026, 11, 10), 15)).isEqualTo(LocalDate.of(2026, 10, 15));
        assertThat(GoalMaths.monthOf(TODAY, 1)).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(GoalMaths.monthOf(LocalDate.of(2026, 3, 1), 28)).isEqualTo(LocalDate.of(2026, 2, 28));
    }

    @Test
    void aMonthlyLimitAllowsSomeRoomEarlyForBills() {
        Spec limit = spec(TargetComparator.AT_MOST, 400, TargetCadence.MONTHLY, true);
        LocalDate from = LocalDate.of(2026, 11, 15);
        // 15 Nov to 14 Dec is 30 days; on the 25th, 10.5 of them are gone: a pace of $140, plus a
        // quarter of the $260 left, is $205.
        Judgement easy = GoalMaths.judge(limit, month(spent(from, TODAY, 190), null), TODAY);
        assertThat(easy.status()).isEqualTo(GoalStatus.ON_TRACK);
        assertThat(easy.expected()).isCloseTo(205, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(easy.from()).isEqualTo(from);
        assertThat(easy.to()).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(GoalMaths.judge(limit, month(spent(from, TODAY, 230), null), TODAY)
                        .status())
                .isEqualTo(GoalStatus.BEHIND);
        assertThat(GoalMaths.judge(limit, month(spent(from, TODAY, 410), null), TODAY)
                        .status())
                .isEqualTo(GoalStatus.OFF_TRACK);
    }

    @Test
    void aMonthIsJudgedOnlyToTheLastDayEveryAccountIsCoveredFor() {
        Spec limit = spec(TargetComparator.AT_MOST, 400, TargetCadence.MONTHLY, true);
        LocalDate from = LocalDate.of(2026, 11, 15);
        LocalDate covered = LocalDate.of(2026, 11, 20);
        // Covered to the 20th: 6 days of 30 gone, a pace of $80 plus a quarter of $320, $160.
        Judgement j = GoalMaths.judge(limit, month(spent(from, covered, 150), covered), TODAY);
        assertThat(j.status()).isEqualTo(GoalStatus.ON_TRACK);
        assertThat(j.value()).isCloseTo(150, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(j.expected()).isCloseTo(160, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(GoalMaths.judge(limit, month(spent(from, covered, 170), covered), TODAY)
                        .status())
                .isEqualTo(GoalStatus.BEHIND);

        // Nothing covered this month is no data, never a month with no spending.
        LocalDate before = LocalDate.of(2026, 11, 10);
        assertThat(GoalMaths.judge(limit, month(spent(from.minusMonths(1), before, 300), before), TODAY)
                        .status())
                .isEqualTo(GoalStatus.NO_DATA);
        Spec daily = spec(TargetComparator.AT_MOST, 20, TargetCadence.DAILY, true);
        assertThat(GoalMaths.judge(daily, month(new TreeMap<>(), before), TODAY.minusDays(1))
                        .status())
                .isEqualTo(GoalStatus.NO_DATA);
    }

    @Test
    void aMonthlyGoalsHistoryIsItsEarlierMonths() {
        Spec limit = new Spec(
                TargetComparator.AT_MOST,
                400,
                null,
                TargetCadence.MONTHLY,
                true,
                LocalDate.of(2026, 9, 15),
                null,
                false);
        var values = spent(LocalDate.of(2026, 9, 15), LocalDate.of(2026, 10, 14), 350);
        values.putAll(spent(LocalDate.of(2026, 10, 15), LocalDate.of(2026, 11, 14), 500));
        assertThat(GoalMaths.history(limit, month(values, null), TODAY))
                .containsExactly(GoalStatus.DONE, GoalStatus.OFF_TRACK);
    }
}
