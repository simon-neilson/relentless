package app.relentless.goals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalsApi.GoalKind;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.GoalStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The figures the server works out for a goal's row, so the phone and the web don't each work them
 * out (docs/RULES.md): where a by-date goal's pace mark sits, and whether the row shows "3 / 5".
 * Made-up figures.
 */
class GoalFiguresTest {

    private static final LocalDate DAY = LocalDate.of(2026, 6, 15);

    @Test
    void aByDateGoalsPaceMarkIsTheShareOfTheWayItsLineHasCome() {
        GoalProgress waist = goal(GoalKind.MEASURED, TargetCadence.BY_DATE, GoalStatus.BEHIND, 97.0, 100.0, 96.0);
        assertThat(waist.paceShare()).isCloseTo(0.4, within(1e-9));
    }

    @Test
    void thePaceMarkStaysOnTheBar() {
        assertThat(goal(GoalKind.MEASURED, TargetCadence.BY_DATE, GoalStatus.BEHIND, 97.0, 100.0, 101.0)
                        .paceShare())
                .isZero();
        assertThat(goal(GoalKind.MEASURED, TargetCadence.BY_DATE, GoalStatus.BEHIND, 97.0, 100.0, 80.0)
                        .paceShare())
                .isEqualTo(1.0);
    }

    @Test
    void onlyAByDateGoalWithAStartHasAPaceMark() {
        assertThat(goal(GoalKind.MEASURED, TargetCadence.DAILY, GoalStatus.ON_TRACK, 5.0, null, null)
                        .paceShare())
                .isNull();
        assertThat(goal(GoalKind.MEASURED, TargetCadence.BY_DATE, GoalStatus.ON_TRACK, 97.0, null, 96.0)
                        .paceShare())
                .isNull();
        assertThat(goal(GoalKind.MEASURED, TargetCadence.BY_DATE, GoalStatus.ON_TRACK, 97.0, 90.0, 96.0)
                        .paceShare())
                .as("a start already at the target")
                .isNull();
    }

    @Test
    void aMeasuredGoalCountedByThePeriodShowsItsFigureOverItsTarget() {
        for (TargetCadence cadence : List.of(TargetCadence.DAILY, TargetCadence.WEEKLY, TargetCadence.MONTHLY)) {
            assertThat(goal(GoalKind.MEASURED, cadence, GoalStatus.TO_GO, 3.0, null, null)
                            .showsCount())
                    .as(cadence.name())
                    .isTrue();
        }
    }

    @Test
    void habitsDatedGoalsPausedGoalsAndGoalsWithNoFigureDont() {
        assertThat(goal(GoalKind.HABIT, TargetCadence.DAILY, GoalStatus.TO_GO, 1.0, null, null)
                        .showsCount())
                .isFalse();
        assertThat(goal(GoalKind.MEASURED, TargetCadence.BY_DATE, GoalStatus.ON_TRACK, 97.0, 100.0, 96.0)
                        .showsCount())
                .isFalse();
        assertThat(goal(GoalKind.MEASURED, TargetCadence.WEEKLY, GoalStatus.PAUSED, 3.0, null, null)
                        .showsCount())
                .isFalse();
        assertThat(goal(GoalKind.MEASURED, TargetCadence.WEEKLY, GoalStatus.NO_DATA, null, null, null)
                        .showsCount())
                .isFalse();
    }

    private static GoalProgress goal(
            GoalKind kind, TargetCadence cadence, GoalStatus status, Double value, Double start, Double expected) {
        return new GoalProgress(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Waist",
                kind,
                "body.waist",
                TargetComparator.AT_MOST,
                BigDecimal.valueOf(90),
                null,
                "cm",
                cadence,
                true,
                null,
                value,
                status,
                0.5,
                0.3,
                DAY,
                DAY,
                expected,
                start,
                null,
                null,
                null,
                null,
                null,
                0,
                List.of(),
                "Waist: at most 90 cm",
                null,
                false,
                List.of(),
                null,
                List.of(),
                null,
                false);
    }
}
