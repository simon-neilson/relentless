package app.relentless.recap;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalWeek;
import app.relentless.goals.GoalsApi.GoalKind;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.GoalStatus;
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
                null,
                false);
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
        var moments = RecapService.moments(List.of(plain, streak));
        assertThat(moments).hasSize(1);
        assertThat(moments.getFirst().kind()).isEqualTo(RecapMomentKind.STREAK);
        assertThat(moments.getFirst().count()).isEqualTo(10);
    }

    @Test
    void theUsualIsTheMiddleOfThePersonsOwnFigures() {
        List<Double> sorted = List.of(1.0, 2.0, 3.0, 4.0, 5.0);
        assertThat(RecapService.percentile(sorted, 0.25)).isEqualTo(2.0);
        assertThat(RecapService.percentile(sorted, 0.5)).isEqualTo(3.0);
        assertThat(RecapService.percentile(sorted, 0.75)).isEqualTo(4.0);
    }
}
