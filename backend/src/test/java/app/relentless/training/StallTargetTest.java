package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class StallTargetTest {

    private static ReportApi.BestSet set(String load, int reps) {
        BigDecimal kg = new BigDecimal(load);
        return new ReportApi.BestSet(
                LocalDate.of(2026, 1, 1),
                kg,
                kg,
                reps,
                TrainingMaths.e1rm(kg, reps, 12),
                null,
                null,
                kg,
                WeightUnit.KG);
    }

    @Test
    void theFewestRepsAtTheLatestLoadThatBeatTheBest() {
        // 100 × 6 is an e1RM of 120; 90 kg needs 11 reps (123) to pass it, 10 only ties.
        ReportApi.StallTarget target = ReportService.stallTarget(set("100", 6), set("90", 8), 12);

        assertThat(target.loadEntered()).isEqualByComparingTo("90");
        assertThat(target.reps()).isEqualTo(11);
    }

    @Test
    void oneMoreRepAtTheBestsLoadWhenTheLatestLoadWouldTakeTooMany() {
        ReportApi.StallTarget target = ReportService.stallTarget(set("100", 6), set("60", 8), 12);

        assertThat(target.loadEntered()).isEqualByComparingTo("100");
        assertThat(target.reps()).isEqualTo(7);
    }

    @Test
    void noTargetWithoutAnEstimate() {
        assertThat(ReportService.stallTarget(null, set("60", 8), 12)).isNull();
        assertThat(ReportService.stallTarget(set("100", 12), set("40", 12), 12)).isNull();
    }
}
