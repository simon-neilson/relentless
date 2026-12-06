package app.relentless.goals;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalMaths.Days;
import app.relentless.goals.GoalMaths.Spec;
import app.relentless.goals.GoalsApi.GoalStatus;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** How a goal went over a week, for Your week (FR-COACH-11). Made-up figures. */
class GoalWeeksTest {

    // The week under test runs Monday 23 to Sunday 29 November; today is the Wednesday after.
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);
    private static final LocalDate STARTED = LocalDate.of(2026, 10, 1);

    private static GoalsService.Prepared prepared(Spec spec, TreeMap<LocalDate, Double> values, boolean habit) {
        Days days = new Days(values, TODAY, DayOfWeek.MONDAY, new TreeSet<>(values.keySet()));
        return new GoalsService.Prepared(
                null, null, habit, habit ? null : "activity.steps", true, false, STARTED, spec, days);
    }

    private static GoalWeek week(GoalsService.Prepared p) {
        LocalDate end = MONDAY.plusDays(6);
        GoalMaths.Judgement j = GoalMaths.judge(p.spec(), p.days(), end);
        GoalsApi.GoalProgress progress = new GoalsApi.GoalProgress(
                null,
                null,
                "A goal",
                GoalsApi.GoalKind.MEASURED,
                null,
                p.spec().comparator(),
                null,
                null,
                "",
                p.spec().cadence(),
                true,
                null,
                j.value(),
                j.status(),
                0,
                0,
                end,
                end,
                j.expected(),
                null,
                null,
                p.spec().due(),
                null,
                null,
                null,
                0,
                java.util.List.of(),
                "",
                null,
                false,
                java.util.List.of(),
                null,
                java.util.List.of(),
                null);
        return GoalWeeks.of(p, progress, MONDAY);
    }

    @Test
    void aDailyGoalCountsTheDaysMetAndIsOnTrackWhenMetOnMost() {
        Spec spec = new Spec(TargetComparator.AT_LEAST, 8000, null, TargetCadence.DAILY, true, STARTED, null, false);
        var values = new TreeMap<LocalDate, Double>();
        double[] steps = {9400, 8600, 7100, 10200, 8300, 12400, 8900};
        for (int i = 0; i < 7; i++) {
            values.put(MONDAY.plusDays(i), steps[i]);
        }
        GoalWeek w = week(prepared(spec, values, false));
        assertThat(w.daysMet()).isEqualTo(6);
        assertThat(w.daysJudged()).isEqualTo(7);
        assertThat(w.weekStatus()).isEqualTo(GoalStatus.ON_TRACK);
        assertThat(w.dayStatuses().get(2)).isIn(GoalStatus.BEHIND, GoalStatus.OFF_TRACK);
        // Thursday to Sunday in a row: a streak of 3 was reached during the week.
        assertThat(w.streak()).isEqualTo(4);
        assertThat(w.streakReached()).isEqualTo(3);
    }

    @Test
    void daysWithNoDataAreNotJudgedAndNeverCountAsMissed() {
        Spec spec = new Spec(TargetComparator.AT_LEAST, 8000, null, TargetCadence.DAILY, true, STARTED, null, false);
        var values = new TreeMap<LocalDate, Double>();
        values.put(MONDAY, 9000.0);
        values.put(MONDAY.plusDays(1), 3000.0);
        GoalWeek w = week(prepared(spec, values, false));
        assertThat(w.daysJudged()).isEqualTo(2);
        assertThat(w.daysMet()).isEqualTo(1);
        assertThat(w.weekStatus()).isEqualTo(GoalStatus.BEHIND);
        assertThat(w.dayValues().get(3)).isNull();
        assertThat(w.dayStatuses().get(3)).isEqualTo(GoalStatus.NO_DATA);
    }

    @Test
    void aWeekWithNothingRecordedIsNoData() {
        Spec spec = new Spec(TargetComparator.AT_LEAST, 8000, null, TargetCadence.DAILY, true, STARTED, null, false);
        GoalWeek w = week(prepared(spec, new TreeMap<>(), false));
        assertThat(w.weekStatus()).isEqualTo(GoalStatus.NO_DATA);
        assertThat(w.judged()).isFalse();
    }

    @Test
    void aWeeklyGoalTakesTheWeeksOwnStatusAndCountsWeeksInARow() {
        Spec spec = new Spec(TargetComparator.AT_LEAST, 3, null, TargetCadence.WEEKLY, true, STARTED, null, false);
        var values = new TreeMap<LocalDate, Double>();
        for (int week = 0; week < 3; week++) {
            LocalDate monday = MONDAY.minusWeeks(week);
            values.put(monday, 1.0);
            values.put(monday.plusDays(2), 1.0);
            values.put(monday.plusDays(4), 1.0);
        }
        GoalWeek w = week(prepared(spec, values, false));
        assertThat(w.weekStatus()).isEqualTo(GoalStatus.DONE);
        assertThat(w.weekFigure()).isEqualTo(3.0);
        assertThat(w.streak()).isEqualTo(3);
        assertThat(w.streakReached()).isEqualTo(3);
    }

    @Test
    void aWeeklyGoalShortOfTargetIsBehindNotFailed() {
        Spec spec = new Spec(TargetComparator.AT_LEAST, 3, null, TargetCadence.WEEKLY, true, STARTED, null, false);
        var values = new TreeMap<LocalDate, Double>();
        values.put(MONDAY.plusDays(1), 1.0);
        values.put(MONDAY.plusDays(5), 1.0);
        GoalWeek w = week(prepared(spec, values, false));
        assertThat(w.weekStatus()).isIn(GoalStatus.BEHIND, GoalStatus.OFF_TRACK);
        assertThat(w.weekFigure()).isEqualTo(2.0);
        assertThat(w.streak()).isZero();
    }

    @Test
    void aWeeklyGoalsChartHasEachWeeksFigureWithTheWeekUnderWayLast() {
        Spec spec = new Spec(TargetComparator.AT_LEAST, 3, null, TargetCadence.WEEKLY, true, STARTED, null, false);
        var values = new TreeMap<LocalDate, Double>();
        values.put(MONDAY, 1.0);
        values.put(MONDAY.plusDays(3), 2.0);
        values.put(TODAY, 1.0);
        // From a Thursday two weeks before the week under test, to a day after today.
        var weeks = GoalWeeks.chart(prepared(spec, values, false), MONDAY.minusDays(11), TODAY.plusDays(9));
        assertThat(weeks)
                .extracting(GoalsApi.GoalChartWeek::start)
                .containsExactly(MONDAY.minusWeeks(2), MONDAY.minusWeeks(1), MONDAY, MONDAY.plusWeeks(1));
        assertThat(weeks).extracting(GoalsApi.GoalChartWeek::value).containsExactly(0.0, 0.0, 3.0, 1.0);
        assertThat(weeks).extracting(GoalsApi.GoalChartWeek::underWay).containsExactly(false, false, false, true);
    }

    @Test
    void onlyAWeeklyGoalHasAChartOfWeeks() {
        Spec spec = new Spec(TargetComparator.AT_LEAST, 8000, null, TargetCadence.DAILY, true, STARTED, null, false);
        var values = new TreeMap<LocalDate, Double>();
        values.put(MONDAY, 9000.0);
        assertThat(GoalWeeks.chart(prepared(spec, values, false), MONDAY, TODAY))
                .isEmpty();
    }

    @Test
    void aLevelHeadingDownMarksANewLowAndHowFarAheadOfTheLine() {
        LocalDate due = LocalDate.of(2027, 6, 1);
        Spec spec = new Spec(TargetComparator.AT_MOST, 95, null, TargetCadence.BY_DATE, false, STARTED, due, false);
        var values = new TreeMap<LocalDate, Double>();
        double weight = 100.0;
        for (LocalDate d = STARTED; !d.isAfter(MONDAY.plusDays(6)); d = d.plusDays(1)) {
            values.put(d, weight);
            weight -= 0.04;
        }
        GoalWeek w = week(prepared(spec, values, false));
        assertThat(w.newLow()).isTrue();
        assertThat(w.newHigh()).isFalse();
        assertThat(w.change()).isEqualTo(-0.3);
        assertThat(w.aheadOfLine()).isPositive();
        assertThat(w.weekStatus()).isEqualTo(GoalStatus.ON_TRACK);
        assertThat(w.reached()).isFalse();
    }

    @Test
    void aBestWeekNeedsTwoWeeksToBeatAndBeatsThemAll() {
        Spec spec = new Spec(
                TargetComparator.AT_LEAST, 8000, null, TargetCadence.DAILY, true, MONDAY.minusWeeks(2), null, false);
        var values = new TreeMap<LocalDate, Double>();
        for (int i = 0; i < 21; i++) {
            LocalDate d = MONDAY.minusWeeks(2).plusDays(i);
            values.put(d, i < 14 ? 7000.0 : 9000.0);
        }
        Days days = new Days(values, TODAY, DayOfWeek.MONDAY);
        var p = new GoalsService.Prepared(
                null, null, false, "activity.steps", true, false, MONDAY.minusWeeks(2), spec, days);
        assertThat(week(p).bestWeek()).isTrue();

        var oneWeek = new GoalsService.Prepared(
                null, null, false, "activity.steps", true, false, MONDAY.minusWeeks(1), spec, days);
        assertThat(week(oneWeek).bestWeek()).isFalse();
    }

    @Test
    void aHabitCountsTickedDays() {
        Spec spec = new Spec(TargetComparator.AT_LEAST, 1, null, TargetCadence.DAILY, true, STARTED, null, true);
        var values = new TreeMap<LocalDate, Double>();
        for (int i = 0; i < 5; i++) {
            values.put(MONDAY.plusDays(i), 1.0);
        }
        GoalWeek w = week(prepared(spec, values, true));
        assertThat(w.daysMet()).isEqualTo(5);
        assertThat(w.daysJudged()).isEqualTo(7);
        assertThat(w.weekFigure()).isEqualTo(5.0);
        assertThat(w.dayValues().get(6)).isEqualTo(0.0);
        assertThat(w.streakReached()).isEqualTo(5);
        assertThat(w.streak()).isZero();
    }
}
