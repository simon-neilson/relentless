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

    @Test
    void anOngoingLevelShortOfItsTargetFillsFromWhereItStarted() {
        // Weight at most 95, from 102 when it started; 100.6 now is a fifth of the way.
        LocalDate start = TODAY.minusDays(30);
        Spec spec = new Spec(TargetComparator.AT_MOST, 95, null, TargetCadence.ONGOING, false, start, null, false);
        var values = new TreeMap<LocalDate, Double>();
        values.put(start, 102.0);
        for (int i = 0; i < 7; i++) {
            values.put(TODAY.minusDays(i), 100.6);
        }
        Judgement j = GoalMaths.judge(spec, days(values), TODAY);
        assertThat(j.status()).isIn(GoalStatus.BEHIND, GoalStatus.OFF_TRACK);
        assertThat(j.start()).isEqualTo(102.0);
        assertThat(j.progress()).isEqualTo(0.2, org.assertj.core.data.Offset.offset(1e-9));
    }
}
