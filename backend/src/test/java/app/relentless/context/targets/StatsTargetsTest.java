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
    void mealsAndMovementAreMeasures() {
        // FR-GOAL-12: by the prompt's keys, and by plain names typed in.
        assertThat(StatsTargets.statsMetric("meals")).contains("meals.count");
        assertThat(StatsTargets.statsMetric("breakfast_days")).contains("meals.breakfast");
        assertThat(StatsTargets.statsMetric("eat_breakfast")).contains("meals.breakfast");
        assertThat(StatsTargets.statsMetric("regular_meals")).contains("meals.count");
        assertThat(StatsTargets.statsMetric("dinner")).contains("meals.dinner");
        // FR-ACT-06.
        assertThat(StatsTargets.statsMetric("active_minutes")).contains("activity.activeMinutes");
        assertThat(StatsTargets.statsMetric("weekly_active_minutes")).contains("activity.activeMinutes");
        assertThat(StatsTargets.statsMetric("active_hours")).contains("activity.activeHours");
        assertThat(StatsTargets.statsMetric("longest_still_hours")).contains("activity.longestStillHours");
        assertThat(StatsTargets.statsMetric("runs")).contains("runs.count");
        assertThat(StatsTargets.statsMetric("run_km")).contains("runs.distanceKm");
        assertThat(StatsTargets.statsMetric("longest_run_km")).contains("runs.longestKm");
        assertThat(StatsTargets.statsMetric("sport_minutes")).contains("sport.minutes");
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
