package app.relentless.goals;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.goals.GoalsApi.MilestoneState;
import java.time.LocalDate;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Planning and judging milestones (FR-GOAL-18, FR-GOAL-19), with made-up figures. */
class MilestonesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    @Test
    void sixMonthsIsSixMilestonesOnTheStraightLineEndingAtTheGoal() {
        Milestones.Plan plan = Milestones.plan(104.0, TODAY, 95.0, TODAY.plusWeeks(26), 4, 12, 0.1);

        assertThat(plan.points()).hasSize(6);
        assertThat(plan.points().getLast()).isEqualTo(new Milestones.Point(95.0, TODAY.plusWeeks(26)));
        assertThat(plan.points().getFirst().value()).isEqualTo(102.5);
        assertThat(plan.points().get(1).value()).isEqualTo(101.0);
        assertThat(plan.points().getFirst().due()).isEqualTo(TODAY.plusDays(30));
    }

    @Test
    void aPlanHasAtLeastTwoAndAtMostTheMaximum() {
        assertThat(Milestones.plan(104.0, TODAY, 95.0, TODAY.plusWeeks(5), 4, 12, 0.1)
                        .points())
                .hasSize(2);
        assertThat(Milestones.plan(140.0, TODAY, 95.0, TODAY.plusWeeks(104), 2, 12, 0.1)
                        .points())
                .hasSize(12);
    }

    @Test
    void stepsTooSmallToRoundApartAreLeftOut() {
        Milestones.Plan plan = Milestones.plan(60.0, TODAY, 58.0, TODAY.plusWeeks(26), 2, 12, 1);

        assertThat(plan.points()).extracting(Milestones.Point::value).containsExactly(59.0, 58.0);
    }

    @Test
    void milestonesMustBeInOrderApartAndShortOfTheTarget() {
        LocalDate due = TODAY.plusWeeks(26);
        assertThat(Milestones.problem(
                        List.of(
                                new Milestones.Point(102, TODAY.plusWeeks(4)),
                                new Milestones.Point(100, TODAY.plusWeeks(8))),
                        104,
                        95,
                        due,
                        TODAY))
                .isNull();
        assertThat(Milestones.problem(
                        List.of(
                                new Milestones.Point(100, TODAY.plusWeeks(4)),
                                new Milestones.Point(102, TODAY.plusWeeks(8))),
                        104,
                        95,
                        due,
                        TODAY))
                .contains("toward the target");
        assertThat(Milestones.problem(List.of(new Milestones.Point(94, TODAY.plusWeeks(4))), 104, 95, due, TODAY))
                .contains("short of");
        assertThat(Milestones.problem(
                        List.of(
                                new Milestones.Point(102, TODAY.plusWeeks(4)),
                                new Milestones.Point(101, TODAY.plusWeeks(4).plusDays(3))),
                        104,
                        95,
                        due,
                        TODAY))
                .contains("a week apart");
        assertThat(Milestones.problem(List.of(new Milestones.Point(102, due.minusDays(3))), 104, 95, due, TODAY))
                .contains("before the goal's date");
    }

    @Test
    void aPassedByMilestoneDoesntHoldARePlanToItsFigure() {
        // Passed by at 102.5 while the figure went up to 103: the re-plan steps on from 103.
        assertThat(Milestones.problem(
                        List.of(
                                new Milestones.Point(102.5, TODAY.minusDays(5)),
                                new Milestones.Point(102.8, TODAY.plusWeeks(4))),
                        103,
                        95,
                        TODAY.plusWeeks(20),
                        TODAY))
                .isNull();
    }

    @Test
    void aMilestoneIsReachedOnlyOnADayWithARealReading() {
        var values = new TreeMap<LocalDate, Double>();
        var readings = new TreeSet<LocalDate>();
        // A trend that crosses 102.5 between weigh-ins, then a weigh-in below it.
        values.put(TODAY.plusDays(20), 102.8);
        readings.add(TODAY.plusDays(20));
        values.put(TODAY.plusDays(21), 102.4);
        values.put(TODAY.plusDays(23), 102.3);
        readings.add(TODAY.plusDays(23));
        List<Milestones.Saved> saved = List.of(
                new Milestones.Saved(102.5, TODAY.plusDays(30), TODAY),
                new Milestones.Saved(101.0, TODAY.plusDays(60), TODAY));
        Milestones.Point goal = new Milestones.Point(95, TODAY.plusWeeks(26));

        List<Milestones.Standing> s =
                Milestones.standings(saved, goal, TODAY, true, values, readings, TODAY.plusDays(24));

        assertThat(s.get(0).state()).isEqualTo(MilestoneState.REACHED);
        assertThat(s.get(0).reachedOn()).isEqualTo(TODAY.plusDays(23));
        assertThat(s.get(0).daysEarly()).isEqualTo(7);
        assertThat(s.get(1).state()).isEqualTo(MilestoneState.NEXT);
        assertThat(s.get(2).state()).isEqualTo(MilestoneState.AHEAD);
        assertThat(s.get(2).last()).isTrue();

        Milestones.Point[] stretch = Milestones.stretch(new Milestones.Point(104, TODAY), s);
        assertThat(stretch[0].value()).isEqualTo(102.5);
        assertThat(stretch[1].value()).isEqualTo(101.0);
    }

    @Test
    void aMilestoneWhoseDatePassesIsPassedByAndReachedLateIfTheFigureGetsThere() {
        var values = new TreeMap<LocalDate, Double>();
        var readings = new TreeSet<LocalDate>();
        values.put(TODAY.plusDays(29), 103.0);
        readings.add(TODAY.plusDays(29));
        List<Milestones.Saved> saved = List.of(
                new Milestones.Saved(102.5, TODAY.plusDays(30), TODAY),
                new Milestones.Saved(101.0, TODAY.plusDays(60), TODAY));
        Milestones.Point goal = new Milestones.Point(95, TODAY.plusWeeks(26));

        List<Milestones.Standing> passed =
                Milestones.standings(saved, goal, TODAY, true, values, readings, TODAY.plusDays(35));
        assertThat(passed.get(0).state()).isEqualTo(MilestoneState.PASSED);
        assertThat(passed.get(1).state()).isEqualTo(MilestoneState.NEXT);

        values.put(TODAY.plusDays(36), 102.4);
        readings.add(TODAY.plusDays(36));
        List<Milestones.Standing> late =
                Milestones.standings(saved, goal, TODAY, true, values, readings, TODAY.plusDays(37));
        assertThat(late.get(0).state()).isEqualTo(MilestoneState.REACHED);
        assertThat(late.get(0).daysEarly()).isEqualTo(-6);
    }

    @Test
    void aReadingBeforeAMilestoneWasPlannedDoesntReachIt() {
        var values = new TreeMap<LocalDate, Double>();
        var readings = new TreeSet<LocalDate>();
        values.put(TODAY.minusDays(3), 100.0);
        readings.add(TODAY.minusDays(3));
        List<Milestones.Standing> s = Milestones.standings(
                List.of(new Milestones.Saved(102.5, TODAY.plusDays(30), TODAY)),
                new Milestones.Point(95, TODAY.plusWeeks(26)),
                TODAY,
                true,
                values,
                readings,
                TODAY);
        assertThat(s.get(0).state()).isEqualTo(MilestoneState.NEXT);
    }

    @Test
    void anOngoingGoalIsOfferedPacesFromTheOwnRateOrSpansOfTheGap() {
        List<Milestones.Pace> own = Milestones.paces(104, 95, -0.4, TODAY, 8);
        assertThat(own).hasSize(3);
        assertThat(own).filteredOn(Milestones.Pace::own).hasSize(1);
        assertThat(own.get(1).due()).isEqualTo(TODAY.plusWeeks(23));

        List<Milestones.Pace> away = Milestones.paces(104, 95, 0.2, TODAY, 8);
        assertThat(away)
                .extracting(Milestones.Pace::due)
                .containsExactly(TODAY.plusWeeks(12), TODAY.plusWeeks(26), TODAY.plusWeeks(52));
        assertThat(away.getFirst().perWeek()).isNegative();
    }
}
