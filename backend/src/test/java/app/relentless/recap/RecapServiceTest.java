package app.relentless.recap;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalWeek;
import app.relentless.goals.GoalsApi.GoalKind;
import app.relentless.goals.GoalsApi.GoalMilestone;
import app.relentless.goals.GoalsApi.GoalMilestones;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.GoalStatus;
import app.relentless.goals.GoalsApi.MilestoneState;
import app.relentless.recap.RecapApi.RecapGoal;
import app.relentless.recap.RecapApi.RecapGoalFigure;
import app.relentless.recap.RecapApi.RecapMomentKind;
import app.relentless.recap.RecapApi.RecapNext;
import app.relentless.recap.RecapApi.RecapNextKind;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** How Your week tells a week (FR-COACH-11), from goals' weeks. Made-up figures. */
class RecapServiceTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);

    private static GoalProgress progress(
            String name, TargetCadence cadence, GoalKind kind, double target, double severity) {
        return progress(name, cadence, kind, target, severity, null);
    }

    private static GoalProgress progress(
            String name,
            TargetCadence cadence,
            GoalKind kind,
            double target,
            double severity,
            GoalMilestones milestones) {
        LocalDate end = MONDAY.plusDays(6);
        return new GoalProgress(
                UUID.randomUUID(),
                UUID.randomUUID(),
                name,
                kind,
                kind == GoalKind.HABIT ? null : "sessions.category-a.count",
                TargetComparator.AT_LEAST,
                BigDecimal.valueOf(target),
                null,
                "sessions",
                cadence,
                true,
                null,
                null,
                GoalStatus.ON_TRACK,
                severity,
                0,
                end,
                end,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                0,
                List.of(),
                name,
                milestones,
                false,
                List.of(),
                null,
                List.of(),
                null);
    }

    private static GoalWeek week(GoalProgress p, GoalStatus status, Double figure, int streakReached) {
        List<Double> values = new ArrayList<>(Arrays.asList(new Double[7]));
        return new GoalWeek(
                p,
                status,
                null,
                0,
                values,
                List.of(),
                figure,
                null,
                null,
                0,
                streakReached,
                false,
                false,
                false,
                false);
    }

    @Test
    void withNoGoalsTheLastCardOffersToSetThem() {
        assertThat(RecapService.next(List.of()).kind()).isEqualTo(RecapNextKind.SET_GOALS);
    }

    @Test
    void theGoalFurthestBehindSaysWhatNextWeekNeeds() {
        GoalWeek fine = week(
                progress("Steps", TargetCadence.DAILY, GoalKind.MEASURED, 8000, 0), GoalStatus.ON_TRACK, 9000.0, 0);
        GoalWeek near =
                week(progress("Stretch", TargetCadence.DAILY, GoalKind.HABIT, 1, 0.2), GoalStatus.BEHIND, 3.0, 0);
        GoalWeek far =
                week(progress("Workouts", TargetCadence.WEEKLY, GoalKind.MEASURED, 3, 0.4), GoalStatus.BEHIND, 2.0, 0);
        RecapNext next = RecapService.next(List.of(fine, near, far));
        assertThat(next.kind()).isEqualTo(RecapNextKind.WEEK_TARGET);
        assertThat(next.name()).isEqualTo("Workouts");
        assertThat(next.amount()).isEqualTo(3.0);
    }

    @Test
    void whenEveryGoalWentWellItSaysKeepGoing() {
        GoalWeek fine =
                week(progress("Steps", TargetCadence.DAILY, GoalKind.MEASURED, 8000, 0), GoalStatus.DONE, 9000.0, 0);
        assertThat(RecapService.next(List.of(fine)).kind()).isEqualTo(RecapNextKind.KEEP_GOING);
        GoalWeek none =
                week(progress("Steps", TargetCadence.DAILY, GoalKind.MEASURED, 8000, 0), GoalStatus.NO_DATA, null, 0);
        assertThat(RecapService.next(List.of(none)).kind()).isEqualTo(RecapNextKind.NOTHING_JUDGED);
    }

    @Test
    void aWeekWithoutDataIsNoDataNeverZero() {
        GoalWeek none =
                week(progress("Steps", TargetCadence.DAILY, GoalKind.MEASURED, 8000, 0), GoalStatus.NO_DATA, null, 0);
        RecapGoal card = RecapService.goal(none, MONDAY);
        assertThat(card.figure()).isEqualTo(RecapGoalFigure.NO_DATA);
        assertThat(card.value()).isNull();
        assertThat(card.days()).hasSize(7).allSatisfy(d -> {
            assertThat(d.value()).isNull();
            assertThat(d.met()).isNull();
        });
    }

    @Test
    void streaksReachedThisWeekAreMoments() {
        GoalWeek streak =
                week(progress("Stretch", TargetCadence.DAILY, GoalKind.HABIT, 1, 0), GoalStatus.DONE, 7.0, 10);
        GoalWeek plain =
                week(progress("Steps", TargetCadence.DAILY, GoalKind.MEASURED, 8000, 0), GoalStatus.DONE, 9000.0, 0);
        var moments = RecapService.moments(List.of(plain, streak), MONDAY);
        assertThat(moments).hasSize(1);
        assertThat(moments.getFirst().kind()).isEqualTo(RecapMomentKind.STREAK);
        assertThat(moments.getFirst().count()).isEqualTo(10);
    }

    private static GoalMilestones plan(LocalDate firstReached) {
        LocalDate start = MONDAY.minusWeeks(4);
        return new GoalMilestones(
                3,
                1,
                2,
                0.3,
                -0.5,
                1.2,
                100.0,
                start,
                List.of(
                        new GoalMilestone(1, 98.0, MONDAY.plusDays(6), MilestoneState.REACHED, firstReached, 2, false),
                        new GoalMilestone(2, 96.0, MONDAY.plusWeeks(4), MilestoneState.NEXT, null, null, false),
                        new GoalMilestone(3, 94.0, MONDAY.plusWeeks(8), MilestoneState.AHEAD, null, null, true)));
    }

    @Test
    void aMilestoneReachedThisWeekIsAMomentAndTheNextOneIsWhatComesNext() {
        GoalWeek level = week(
                progress("Weight", TargetCadence.BY_DATE, GoalKind.MEASURED, 94, 0, plan(MONDAY.plusDays(4))),
                GoalStatus.ON_TRACK,
                97.8,
                0);
        var moments = RecapService.moments(List.of(level), MONDAY);
        assertThat(moments).hasSize(1);
        assertThat(moments.getFirst().kind()).isEqualTo(RecapMomentKind.MILESTONE_REACHED);
        assertThat(moments.getFirst().count()).isEqualTo(1);
        assertThat(moments.getFirst().value()).isEqualTo(98.0);

        RecapNext next = RecapService.next(List.of(level));
        assertThat(next.kind()).isEqualTo(RecapNextKind.NEXT_MILESTONE);
        assertThat(next.amount()).isEqualTo(96.0);
        assertThat(next.due()).isEqualTo(MONDAY.plusWeeks(4));
    }

    @Test
    void aMilestoneReachedInAnEarlierWeekIsNotThisWeeksMoment() {
        GoalWeek level = week(
                progress("Weight", TargetCadence.BY_DATE, GoalKind.MEASURED, 94, 0, plan(MONDAY.minusDays(3))),
                GoalStatus.ON_TRACK,
                97.8,
                0);
        assertThat(RecapService.moments(List.of(level), MONDAY)).isEmpty();
    }

    @Test
    void theUsualIsTheMiddleOfThePersonsOwnFigures() {
        List<Double> sorted = List.of(1.0, 2.0, 3.0, 4.0, 5.0);
        assertThat(RecapService.percentile(sorted, 0.25)).isEqualTo(2.0);
        assertThat(RecapService.percentile(sorted, 0.5)).isEqualTo(3.0);
        assertThat(RecapService.percentile(sorted, 0.75)).isEqualTo(4.0);
    }
}
