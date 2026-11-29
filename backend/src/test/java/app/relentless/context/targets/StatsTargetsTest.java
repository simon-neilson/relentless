package app.relentless.context.targets;

import static org.assertj.core.api.Assertions.assertThat;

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
}
