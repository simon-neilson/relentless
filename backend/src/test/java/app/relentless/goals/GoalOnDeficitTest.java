package app.relentless.goals;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalMaths.Days;
import app.relentless.goals.GoalMaths.Judgement;
import app.relentless.goals.GoalMaths.OnDeficit;
import app.relentless.goals.GoalMaths.Spec;
import app.relentless.goals.GoalsApi.GoalStatus;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** A weight goal judged on the day's deficit while weigh-ins are few (FR-GOAL-04, D75), with made-up figures. */
class GoalOnDeficitTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);

    private static OnDeficit deficit(double kcal) {
        var deficits = new TreeMap<LocalDate, Double>();
        deficits.put(TODAY, kcal);
        return new OnDeficit(deficits, 7700, 100);
    }

    /** One weigh-in today, so an ongoing goal can't tell which way it's heading. */
    private static Judgement ongoing(double weight, double target) {
        var values = new TreeMap<LocalDate, Double>();
        values.put(TODAY, weight);
        Spec spec = new Spec(
                TargetComparator.EQUAL, target, null, TargetCadence.ONGOING, false, TODAY.minusDays(3), null, false);
        Days days = new Days(values, TODAY, DayOfWeek.MONDAY, new TreeSet<>(values.keySet()));
        Judgement j = GoalMaths.judge(spec, days, TODAY);
        assertThat(j.status()).isEqualTo(GoalStatus.TOO_EARLY);
        return j;
    }

    private static Spec ongoingSpec(double target) {
        return new Spec(
                TargetComparator.EQUAL, target, null, TargetCadence.ONGOING, false, TODAY.minusDays(3), null, false);
    }

    @Test
    void anOngoingGoalIsOnTrackWhileTheDeficitMovesTowardTheTarget() {
        Judgement j = GoalMaths.onDeficit(ongoingSpec(80), ongoing(90, 80), TODAY, deficit(500));
        assertThat(j.status()).isEqualTo(GoalStatus.ON_TRACK);
        assertThat(j.onDeficit()).isTrue();
    }

    @Test
    void anOngoingGoalNearZeroIsBehindAndASurplusIsOffTrack() {
        assertThat(GoalMaths.onDeficit(ongoingSpec(80), ongoing(90, 80), TODAY, deficit(50))
                        .status())
                .isEqualTo(GoalStatus.BEHIND);
        assertThat(GoalMaths.onDeficit(ongoingSpec(80), ongoing(90, 80), TODAY, deficit(-800))
                        .status())
                .isEqualTo(GoalStatus.OFF_TRACK);
    }

    @Test
    void aGoalToGainReadsASurplusAsTowardIt() {
        assertThat(GoalMaths.onDeficit(ongoingSpec(70), ongoing(60, 70), TODAY, deficit(-400))
                        .status())
                .isEqualTo(GoalStatus.ON_TRACK);
    }

    @Test
    void aDayWithNoFoodLoggedAssumesNothing() {
        Judgement early = ongoing(90, 80);
        Judgement j = GoalMaths.onDeficit(ongoingSpec(80), early, TODAY, new OnDeficit(new TreeMap<>(), 7700, 100));
        assertThat(j).isSameAs(early);
    }

    @Test
    void aByDateGoalIsOnTrackWhenTheDeficitKeepsPaceToTheDate() {
        // 2 kg to lose in 30 days at 7,700 kcal a kg needs about 513 kcal a day.
        LocalDate started = TODAY.minusDays(2);
        Spec spec = new Spec(
                TargetComparator.AT_MOST, 88, null, TargetCadence.BY_DATE, false, started, TODAY.plusDays(30), false);
        var values = new TreeMap<LocalDate, Double>();
        values.put(started, 89.5);
        values.put(TODAY, 90.0);
        Days days = new Days(values, TODAY, DayOfWeek.MONDAY, new TreeSet<>(values.keySet()));
        Judgement early = GoalMaths.judge(spec, days, TODAY);
        assertThat(early.status()).isEqualTo(GoalStatus.TOO_EARLY);

        assertThat(GoalMaths.onDeficit(spec, early, TODAY, deficit(600)).status())
                .isEqualTo(GoalStatus.ON_TRACK);
        assertThat(GoalMaths.onDeficit(spec, early, TODAY, deficit(400)).status())
                .isEqualTo(GoalStatus.BEHIND);
        assertThat(GoalMaths.onDeficit(spec, early, TODAY, deficit(100)).status())
                .isEqualTo(GoalStatus.OFF_TRACK);
    }

    @Test
    void anotherJudgementIsLeftAsItWas() {
        Judgement done = new Judgement(80.0, GoalStatus.DONE, 0, 1, TODAY, TODAY, null, null, null);
        assertThat(GoalMaths.onDeficit(ongoingSpec(80), done, TODAY, deficit(500)))
                .isSameAs(done);
    }
}
