package app.relentless.goals;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalsApi.GoalKind;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.GoalStatus;
import app.relentless.goals.GoalsApi.TodayLine;
import app.relentless.goals.GoalsApi.TodayLineFix;
import app.relentless.goals.GoalsApi.TodayLineItem;
import app.relentless.goals.GoalsApi.TodayLineKind;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Today's line (FR-GOAL-13), with made-up goals. */
class TodayLinesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 6, 15);

    @Test
    void noGoalsOffersToSetThem() {
        TodayLine line = TodayLines.of(List.of());

        assertThat(line.kind()).isEqualTo(TodayLineKind.NO_GOALS);
        assertThat(line.items()).isEmpty();
    }

    @Test
    void goalsHiddenFromTodayOrPausedDontCount() {
        GoalProgress hidden = steps(GoalStatus.BEHIND, 0.3, 3000.0).hidden();
        GoalProgress paused = steps(GoalStatus.PAUSED, 0, null).build();

        assertThat(TodayLines.of(List.of(hidden, paused)).kind()).isEqualTo(TodayLineKind.NO_GOALS);
    }

    @Test
    void namesTheWorstTwoFirstWithWhatWouldPutThemRight() {
        GoalProgress stepsToGo =
                steps(GoalStatus.TO_GO, 0, 5600.0).progress(0.7).build();
        GoalProgress protein = goal("Protein", TargetCadence.DAILY, TargetComparator.AT_LEAST, 150, "g")
                .status(GoalStatus.BEHIND, 0.2)
                .value(120.0)
                .build();
        GoalProgress alcohol = goal("Alcohol", TargetCadence.WEEKLY, TargetComparator.AT_MOST, 7, "drinks")
                .status(GoalStatus.OFF_TRACK, 0.8)
                .value(11.0)
                .expected(5.0)
                .build();

        TodayLine line = TodayLines.of(List.of(stepsToGo, protein, alcohol));

        assertThat(line.kind()).isEqualTo(TodayLineKind.ATTENTION);
        assertThat(line.total()).isEqualTo(3);
        assertThat(line.items())
                .extracting(TodayLineItem::name, TodayLineItem::fix, TodayLineItem::amount)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Alcohol", TodayLineFix.OVER_THIS_WEEK, 4.0),
                        org.assertj.core.groups.Tuple.tuple("Protein", TodayLineFix.SHORT_FINAL, 30.0));
    }

    @Test
    void aGoalStillToGoSaysHowMuchIsLeftToday() {
        TodayLine line =
                TodayLines.of(List.of(steps(GoalStatus.TO_GO, 0, 5600.0).build()));

        assertThat(line.items()).singleElement().satisfies(item -> {
            assertThat(item.fix()).isEqualTo(TodayLineFix.SHORT_TODAY);
            assertThat(item.amount()).isEqualTo(2400.0);
            assertThat(item.unit()).isEqualTo("steps");
        });
    }

    @Test
    void aClosedDayShortOfItsTargetIsFinalNotStillToGo() {
        GoalProgress closed = goal("Rest", TargetCadence.DAILY, TargetComparator.AT_LEAST, 8, "h")
                .status(GoalStatus.BEHIND, 0.2)
                .value(7.0)
                .build();

        TodayLineItem item = TodayLines.of(List.of(closed)).items().getFirst();

        assertThat(item.fix()).isEqualTo(TodayLineFix.SHORT_FINAL);
        assertThat(item.amount()).isEqualTo(1.0);
    }

    @Test
    void aWeeksAverageSaysHowFarUnderItIsADay() {
        GoalProgress sleep = goal("Sleep", TargetCadence.WEEKLY, TargetComparator.AT_LEAST, 8, "h")
                .status(GoalStatus.BEHIND, 0.1)
                .value(7.25)
                .build();

        TodayLineItem item = TodayLines.of(List.of(sleep)).items().getFirst();

        assertThat(item.fix()).isEqualTo(TodayLineFix.UNDER_A_DAY_THIS_WEEK);
        assertThat(item.amount()).isEqualTo(0.75);
    }

    @Test
    void aWeeksExactCountSaysWhatsLeftThisWeek() {
        GoalProgress sessions = goal("Train", TargetCadence.WEEKLY, TargetComparator.EQUAL, 4, "sessions")
                .status(GoalStatus.TO_GO, 0)
                .value(3.0)
                .expected(1.4)
                .build();

        assertThat(TodayLines.of(List.of(sessions)).items()).singleElement().satisfies(item -> {
            assertThat(item.fix()).isEqualTo(TodayLineFix.SHORT_THIS_WEEK);
            assertThat(item.amount()).isEqualTo(1.0);
        });
    }

    @Test
    void aByDateGoalSaysHowFarItIsFromTheLine() {
        GoalProgress weight = goal("Weight", TargetCadence.BY_DATE, TargetComparator.AT_MOST, 80, "kg")
                .status(GoalStatus.BEHIND, 0.2)
                .value(85.0)
                .expected(84.7)
                .due(LocalDate.of(2026, 9, 1))
                .build();

        TodayLineItem item = TodayLines.of(List.of(weight)).items().getFirst();

        assertThat(item.fix()).isEqualTo(TodayLineFix.ABOVE_LINE);
        assertThat(item.amount()).isCloseTo(0.3, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(item.due()).isEqualTo(LocalDate.of(2026, 9, 1));
    }

    @Test
    void anUntickedHabitAsksForItsTick() {
        GoalProgress habit = goal("Stretch", TargetCadence.DAILY, TargetComparator.AT_LEAST, 1, "times")
                .habit(false)
                .status(GoalStatus.TO_GO, 0)
                .build();

        assertThat(TodayLines.of(List.of(habit)).items().getFirst().fix()).isEqualTo(TodayLineFix.TICK_TODAY);
    }

    @Test
    void allOnTrackSaysSoWithTheCountAndWhatsMissingOnce() {
        GoalProgress done = steps(GoalStatus.DONE, 0, 9000.0).build();
        GoalProgress onTrack = goal("Resting heart rate", TargetCadence.ONGOING, TargetComparator.AT_MOST, 60, "bpm")
                .status(GoalStatus.ON_TRACK, 0)
                .value(58.0)
                .build();
        GoalProgress noData = goal("Waist", TargetCadence.BY_DATE, TargetComparator.AT_MOST, 90, "cm")
                .status(GoalStatus.NO_DATA, 0)
                .build();
        GoalProgress tooEarly = goal("Weight", TargetCadence.BY_DATE, TargetComparator.AT_MOST, 80, "kg")
                .status(GoalStatus.TOO_EARLY, 0)
                .value(85.0)
                .build();

        TodayLine line = TodayLines.of(List.of(done, onTrack, noData, tooEarly));

        assertThat(line.kind()).isEqualTo(TodayLineKind.ON_TRACK);
        assertThat(line.total()).isEqualTo(4);
        assertThat(line.onTrack()).isEqualTo(2);
        assertThat(line.missing().name()).isEqualTo("Waist");
        assertThat(line.missing().fix()).isEqualTo(TodayLineFix.NO_DATA);
    }

    @Test
    void nothingJudgedYetSaysWhatsMissing() {
        GoalProgress tooEarly = goal("Weight", TargetCadence.BY_DATE, TargetComparator.AT_MOST, 80, "kg")
                .status(GoalStatus.TOO_EARLY, 0)
                .build();

        TodayLine line = TodayLines.of(List.of(tooEarly));

        assertThat(line.kind()).isEqualTo(TodayLineKind.WAITING);
        assertThat(line.missing().fix()).isEqualTo(TodayLineFix.TOO_EARLY);
    }

    private static Builder steps(GoalStatus status, double severity, Double value) {
        return goal("Steps", TargetCadence.DAILY, TargetComparator.AT_LEAST, 8000, "steps")
                .status(status, severity)
                .value(value);
    }

    private static Builder goal(
            String name, TargetCadence cadence, TargetComparator comparator, double target, String unit) {
        return new Builder(name, cadence, comparator, target, unit);
    }

    private static final class Builder {
        private final String name;
        private final TargetCadence cadence;
        private final TargetComparator comparator;
        private final double target;
        private final String unit;
        private GoalKind kind = GoalKind.MEASURED;
        private Boolean ticked;
        private GoalStatus status = GoalStatus.ON_TRACK;
        private double severity;
        private double progress;
        private Double value;
        private Double expected;
        private LocalDate due;
        private boolean showOnToday = true;

        Builder(String name, TargetCadence cadence, TargetComparator comparator, double target, String unit) {
            this.name = name;
            this.cadence = cadence;
            this.comparator = comparator;
            this.target = target;
            this.unit = unit;
        }

        Builder status(GoalStatus status, double severity) {
            this.status = status;
            this.severity = severity;
            return this;
        }

        Builder value(Double value) {
            this.value = value;
            return this;
        }

        Builder progress(double progress) {
            this.progress = progress;
            return this;
        }

        Builder expected(Double expected) {
            this.expected = expected;
            return this;
        }

        Builder due(LocalDate due) {
            this.due = due;
            return this;
        }

        Builder habit(boolean ticked) {
            this.kind = GoalKind.HABIT;
            this.ticked = ticked;
            return this;
        }

        GoalProgress hidden() {
            showOnToday = false;
            return build();
        }

        GoalProgress build() {
            return new GoalProgress(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    name,
                    kind,
                    kind == GoalKind.HABIT ? null : "metric." + name.toLowerCase(),
                    comparator,
                    BigDecimal.valueOf(target),
                    null,
                    unit,
                    cadence,
                    showOnToday,
                    null,
                    value,
                    status,
                    severity,
                    progress,
                    DAY,
                    DAY,
                    expected,
                    null,
                    null,
                    due,
                    null,
                    null,
                    ticked,
                    0,
                    List.of(),
                    name,
                    null,
                    false,
                    List.of(),
                    null,
                    List.of(),
                    null);
        }
    }
}
