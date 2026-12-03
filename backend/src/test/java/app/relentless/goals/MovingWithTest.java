package app.relentless.goals;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.engine.ProvenanceMix;
import app.relentless.goals.GoalsApi.GoalStatus;
import app.relentless.goals.GoalsApi.MovingVerdict;
import app.relentless.goals.MovingWith.Judged;
import app.relentless.goals.MovingWith.Way;
import app.relentless.stats.source.DailyValue;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;

/** What's moving with a goal (FR-GOAL-17), with made-up figures. */
class MovingWithTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private static final ProvenanceMix PRECISE = new ProvenanceMix(1, 0, 0);

    /** A value for each of the 84 days before today: day 0 is the oldest. */
    private static List<DailyValue> days(IntToDoubleFunction value) {
        List<DailyValue> values = new ArrayList<>();
        for (int day = 0; day < 84; day++) {
            values.add(new DailyValue(TODAY.minusDays(84 - day), value.applyAsDouble(day), PRECISE, false, false));
        }
        return values;
    }

    /** The usual 8 weeks wobble around 7,000 steps; the last 4 weeks are at {@code recent}. */
    private static List<DailyValue> steps(double recent) {
        return days(day -> day < 56 ? 7000 + (day / 7 % 2 == 0 ? 300 : -300) : recent);
    }

    @Test
    void aFigureWellAboveItsUsualSpreadInTheHelpfulDirectionIsHelping() {
        Judged j = MovingWith.judge(steps(8500), TODAY, Way.UP).orElseThrow();
        assertThat(j.verdict()).isEqualTo(MovingVerdict.HELPING);
        assertThat(j.recent()).isEqualTo(8500);
        assertThat(j.usual()).isEqualTo(7000);
        assertThat(j.size()).isEqualTo(1.0);
    }

    @Test
    void theSameMoveIsAWatchWhenTheGoalWantsItDown() {
        Judged j = MovingWith.judge(steps(8500), TODAY, Way.DOWN).orElseThrow();
        assertThat(j.verdict()).isEqualTo(MovingVerdict.WATCH);
        assertThat(j.size()).isEqualTo(-1.0);
    }

    @Test
    void aMoveInsideTheUsualSpreadIsUsual() {
        Judged j = MovingWith.judge(steps(7200), TODAY, Way.UP).orElseThrow();
        assertThat(j.verdict()).isEqualTo(MovingVerdict.USUAL);
        assertThat(j.size()).isBetween(0.0, 1.0 / 3);
    }

    @Test
    void tooFewRecentDaysLeavesTheFigureOut() {
        // Data on only 10 of the last 28 days: days without a figure are zero.
        List<DailyValue> values = days(day -> day < 56 || day % 3 == 0 ? 7000 : 0);
        assertThat(MovingWith.judge(values, TODAY, Way.UP)).isEmpty();
    }

    @Test
    void tooFewUsualDaysLeavesTheFigureOut() {
        List<DailyValue> values = days(day -> day < 50 ? 0 : 7000);
        assertThat(MovingWith.judge(values, TODAY, Way.UP)).isEmpty();
    }

    @Test
    void aFigureWithAGoalOfItsOwnTakesThatGoalsStatus() {
        assertThat(MovingWith.verdictOf(GoalStatus.ON_TRACK)).isEqualTo(MovingVerdict.HELPING);
        assertThat(MovingWith.verdictOf(GoalStatus.DONE)).isEqualTo(MovingVerdict.HELPING);
        assertThat(MovingWith.verdictOf(GoalStatus.BEHIND)).isEqualTo(MovingVerdict.WATCH);
        assertThat(MovingWith.verdictOf(GoalStatus.TOO_EARLY)).isEqualTo(MovingVerdict.USUAL);
    }

    @Test
    void foodFiguresAreKnownAsFood() {
        assertThat(MovingWith.isFood("energy.balance")).isTrue();
        assertThat(MovingWith.isFood("intake.protein")).isTrue();
        assertThat(MovingWith.isFood("alcohol.stdDrinks")).isTrue();
        assertThat(MovingWith.isFood("activity.steps")).isFalse();
    }

    @Test
    void theConfigurationLoadsAndMatchesEveryMeasurementTrend() {
        MovingWith moving = new MovingWith(null);
        assertThat(moving.related("weight.trend", Way.DOWN))
                .extracting(MovingWith.Related::metric)
                .startsWith("energy.balance");
        assertThat(moving.related("measurement.waist.trend", Way.DOWN)).isNotEmpty();
        assertThat(moving.related("activity.steps", Way.DOWN)).isEmpty();
        assertThat(Optional.of(moving.related("sleep.duration", Way.UP)))
                .hasValueSatisfying(r -> assertThat(r).isNotEmpty());
    }
}
