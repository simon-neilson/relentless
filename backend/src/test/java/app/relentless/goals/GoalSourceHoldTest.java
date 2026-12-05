package app.relentless.goals;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalsApi.GoalAction;
import app.relentless.goals.GoalsApi.GoalKind;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.GoalSourceHold;
import app.relentless.goals.GoalsApi.GoalStatus;
import app.relentless.metrics.MetricStatesApi.MetricAvailability;
import app.relentless.metrics.MetricStatesApi.MetricCause;
import app.relentless.metrics.MetricStatesApi.MetricStateView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A goal held by its metric's source (FR-MET-07), with made-up states. */
class GoalSourceHoldTest {

    private static final LocalDate DAY = LocalDate.of(2026, 6, 15);

    @Test
    void aMetricComingInLeavesTheGoalAlone() {
        GoalProgress goal = goal(GoalStatus.BEHIND, null);

        assertThat(GoalsService.held(goal, view(MetricAvailability.COMING_IN, null, null, null), DAY))
                .isSameAs(goal);
        assertThat(GoalsService.held(goal, null, DAY)).isSameAs(goal);
    }

    @Test
    void aMetricThatNeverHadASourceWaitsForDataAndIsNeverBehind() {
        GoalProgress held = GoalsService.held(
                goal(GoalStatus.OFF_TRACK, null),
                view(MetricAvailability.NO_SOURCE, MetricCause.NEVER, null, null),
                DAY);

        assertThat(held.status()).isEqualTo(GoalStatus.NO_DATA);
        assertThat(held.severity()).isZero();
        assertThat(held.actions()).isEmpty();
        assertThat(held.source().hold()).isEqualTo(GoalSourceHold.WAITING_FOR_DATA);
    }

    @Test
    void aMetricThatLostItsSourcePausesTheGoalFromTheDayItWentLate() {
        MetricStateView gone =
                view(MetricAvailability.NO_SOURCE, MetricCause.GONE, DAY.minusDays(20), DAY.minusDays(16));

        GoalProgress held = GoalsService.held(goal(GoalStatus.OFF_TRACK, null), gone, DAY);
        assertThat(held.status()).isEqualTo(GoalStatus.PAUSED);
        assertThat(held.source().hold()).isEqualTo(GoalSourceHold.PAUSED);
        assertThat(held.source().since()).isEqualTo(DAY.minusDays(16));

        // A day before it stopped is judged on what came in then.
        GoalProgress before = goal(GoalStatus.ON_TRACK, null);
        assertThat(GoalsService.held(before, gone, DAY.minusDays(18))).isSameAs(before);
    }

    @Test
    void anIgnoredMetricPausesTheGoalTheDayAfterItsLastData() {
        GoalProgress held = GoalsService.held(
                goal(GoalStatus.BEHIND, null),
                view(MetricAvailability.IGNORED, MetricCause.IGNORED, DAY.minusDays(3), null),
                DAY);

        assertThat(held.status()).isEqualTo(GoalStatus.PAUSED);
        assertThat(held.source().since()).isEqualTo(DAY.minusDays(2));
    }

    @Test
    void aLateMetricIsJudgedAsUsualAndMarked() {
        GoalProgress held = GoalsService.held(
                goal(GoalStatus.NO_DATA, null),
                view(MetricAvailability.LATE, MetricCause.STOPPED, DAY.minusDays(4), DAY.minusDays(1)),
                DAY);

        assertThat(held.status()).isEqualTo(GoalStatus.NO_DATA);
        assertThat(held.source().hold()).isEqualTo(GoalSourceHold.LATE);
    }

    @Test
    void aGoalThePersonPausedStaysAsItIs() {
        GoalProgress paused = goal(GoalStatus.PAUSED, DAY.minusDays(5));

        assertThat(GoalsService.held(
                        paused, view(MetricAvailability.NO_SOURCE, MetricCause.GONE, DAY.minusDays(30), null), DAY))
                .isSameAs(paused);
    }

    private static MetricStateView view(
            MetricAvailability state, MetricCause cause, LocalDate lastOn, LocalDate lateOn) {
        return new MetricStateView(
                "sleep.duration",
                "Sleep",
                state,
                cause,
                lastOn,
                lateOn,
                null,
                List.of(),
                false,
                List.of(),
                List.of(),
                null,
                null,
                2,
                false,
                null,
                null,
                null);
    }

    private static GoalProgress goal(GoalStatus status, LocalDate pausedOn) {
        return new GoalProgress(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Sleep",
                GoalKind.MEASURED,
                "sleep.duration",
                TargetComparator.AT_LEAST,
                BigDecimal.valueOf(7),
                null,
                "h",
                TargetCadence.DAILY,
                true,
                null,
                6.0,
                status,
                0.5,
                0.8,
                DAY,
                DAY,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                0,
                List.of(),
                "Sleep: at least 7 h a night",
                null,
                false,
                List.of(GoalAction.REPLAN),
                null,
                List.of(),
                pausedOn);
    }
}
