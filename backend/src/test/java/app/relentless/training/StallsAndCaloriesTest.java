package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Stalls and session calories (SPEC §5.6). */
class StallsAndCaloriesTest {

    @Test
    void aStallIsTheRunOfLatestWeeksWithNoNewBest() {
        assertThat(Stalls.weeksWithoutImprovement(List.of())).isZero();
        assertThat(Stalls.weeksWithoutImprovement(List.of(week("100", "2000")))).isZero();
        // Bench: 2,382 then 2,163 (down) then 2,284 (still below 2,382), e1RM flat.
        assertThat(Stalls.weeksWithoutImprovement(
                        List.of(week("120", "2382"), week("120", "2163"), week("120", "2284"))))
                .isEqualTo(2);
        // A better e1RM alone ends the stall, even with less volume.
        assertThat(Stalls.weeksWithoutImprovement(
                        List.of(week("120", "2382"), week("120", "2163"), week("121", "2000"))))
                .isZero();
        // Weeks with no e1RM (high reps only) still compare on volume.
        assertThat(Stalls.weeksWithoutImprovement(List.of(week(null, "600"), week(null, "650"))))
                .isZero();
    }

    @Test
    void caloriesUseTheDefaultRateUntilEnoughWatchSessionsExist() {
        List<SessionCalories.Recorded> two =
                List.of(new SessionCalories.Recorded(60, 540), new SessionCalories.Recorded(50, 450));
        assertThat(SessionCalories.learnedRate(two)).isNull();
        // 58 minutes at the default 6 kcal a minute.
        assertThat(SessionCalories.estimate(58, new BigDecimal("6"))).isEqualTo(348);

        List<SessionCalories.Recorded> three = List.of(
                new SessionCalories.Recorded(60, 540),
                new SessionCalories.Recorded(50, 450),
                new SessionCalories.Recorded(55, 495),
                new SessionCalories.Recorded(0, 300));
        BigDecimal rate = SessionCalories.learnedRate(three);
        assertThat(rate).isEqualByComparingTo("9");
        assertThat(SessionCalories.estimate(58, rate)).isEqualTo(522);
    }

    private static Stalls.Week week(String e1rm, String volume) {
        return new Stalls.Week(e1rm == null ? null : new BigDecimal(e1rm), new BigDecimal(volume));
    }
}
