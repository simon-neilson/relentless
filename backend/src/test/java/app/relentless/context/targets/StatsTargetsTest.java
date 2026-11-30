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

    /** A target the person adds is keyed by the name they typed, so plain names count too. */
    @Test
    void plainNamesMapToStatsMetrics() {
        assertThat(StatsTargets.statsMetric("protein")).contains("intake.protein");
        assertThat(StatsTargets.statsMetric("daily_protein")).contains("intake.protein");
        assertThat(StatsTargets.statsMetric("protein_target")).contains("intake.protein");
        assertThat(StatsTargets.statsMetric("minimum_protein_per_day")).contains("intake.protein");
        assertThat(StatsTargets.statsMetric("daily_protein_grams")).contains("intake.protein");
        assertThat(StatsTargets.statsMetric("carbs")).contains("intake.carbs");
        assertThat(StatsTargets.statsMetric("fiber")).contains("intake.fibre");
        assertThat(StatsTargets.statsMetric("daily_calories")).contains("intake.kcal");
        assertThat(StatsTargets.statsMetric("steps_a_day")).contains("activity.steps");
        assertThat(StatsTargets.statsMetric("step_count")).contains("activity.steps");
        assertThat(StatsTargets.statsMetric("body_weight_kg")).contains("weight.trend");
        assertThat(StatsTargets.statsMetric("resting_heart_rate")).contains("heart.resting");
        // A unit-suffixed measurement still reads as that measurement.
        assertThat(StatsTargets.statsMetric("hip_cm")).contains("measurement.hip");
        // Something else that mentions a macro isn't that macro.
        assertThat(StatsTargets.statsMetric("protein_per_meal")).isEmpty();
        assertThat(StatsTargets.statsMetric("protein_shakes")).isEmpty();
        assertThat(StatsTargets.statsMetric("daily")).isEmpty();
    }
}
