package app.relentless.context.targets;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.stats.source.Target;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class StatsTargetsTest {

    @Test
    void targetKeysMapToStatsMetrics() {
        assertThat(StatsTargets.statsMetric("protein_g")).contains("intake.protein");
        assertThat(StatsTargets.statsMetric("Energy_kcal")).contains("intake.kcal");
        assertThat(StatsTargets.statsMetric("weight_kg")).contains("weight.trend");
        assertThat(StatsTargets.statsMetric("intake.fibre")).contains("intake.fibre");
        assertThat(StatsTargets.statsMetric("hip_cm")).contains("measurement.hip");
        assertThat(StatsTargets.statsMetric("water_ml")).isEmpty();
        assertThat(StatsTargets.statsMetric(null)).isEmpty();
    }

    @Test
    void aDeficitIsTheBalanceWithItsSignFlipped() {
        assertThat(StatsTargets.statsMetric("deficit_kcal")).contains("energy.balance");
        assertThat(StatsTargets.statsMetric("daily_deficit")).contains("energy.balance");
        assertThat(StatsTargets.statsMetric("energy.balanceSmoothed")).contains("energy.balanceSmoothed");

        assertThat(StatsTargets.deficit(deficit(TargetComparator.AT_LEAST, "500", null)))
                .containsExactly(new Target("Daily deficit", "energy.balance", "atMost", -500, "kcal"));
        // Typed as a negative number, it means the same.
        assertThat(StatsTargets.deficit(deficit(TargetComparator.EQUAL, "-400", null)))
                .containsExactly(new Target("Daily deficit", "energy.balance", "about", -400, "kcal"));
        assertThat(StatsTargets.deficit(deficit(TargetComparator.BETWEEN, "500", "750")))
                .containsExactly(
                        new Target("Daily deficit", "energy.balance", "atMost", -500, "kcal"),
                        new Target("Daily deficit", "energy.balance", "atLeast", -750, "kcal"));
    }

    private static TargetsApi.Target deficit(TargetComparator comparator, String value, String high) {
        return new TargetsApi.Target(
                null,
                null,
                "nutrition",
                "Nutrition",
                "Daily deficit",
                "deficit_kcal",
                comparator,
                new BigDecimal(value),
                high == null ? null : new BigDecimal(high),
                "kcal",
                TargetCadence.DAILY,
                null,
                null,
                "Made up for the test.",
                TargetStatus.CONFIRMED,
                TargetOrigin.USER,
                1,
                false,
                "",
                Instant.EPOCH);
    }
}
