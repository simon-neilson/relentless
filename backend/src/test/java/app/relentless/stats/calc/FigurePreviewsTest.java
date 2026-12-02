package app.relentless.stats.calc;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.stats.MetricSeries;
import app.relentless.stats.StatsApi;
import app.relentless.stats.source.DailyValue;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FigurePreviewsTest {

    private static final LocalDate START = LocalDate.of(2026, 8, 1);

    @Test
    void theSwingIsTheMeanChangeBetweenNeighbouringDays() {
        MetricSeries series = series(day(0, 1800), day(1, 1900), day(2, 1850), day(4, 2400));

        // 100 and 50; the gap before day 4 isn't a step.
        assertThat(FigurePreviews.swing(series)).isEqualTo(75.0);
        assertThat(FigurePreviews.average(series)).isEqualTo((1800 + 1900 + 1850 + 2400) / 4.0);
    }

    @Test
    void anOpenDayIsLeftOut() {
        MetricSeries series = series(day(0, 1800), new DailyValue(START.plusDays(1), 900, null, false, true));

        assertThat(FigurePreviews.swing(series)).isNull();
        assertThat(FigurePreviews.average(series)).isEqualTo(1800.0);
    }

    @Test
    void onBudgetMeansMeetingTheTargetDeficit() {
        var onBudget = FigurePreviews.onBudget(
                List.of(new StatsApi.TargetView("Deficit", "energy.balance", "atMost", -500, "kcal")));

        assertThat(onBudget.test(-650.0)).isTrue();
        assertThat(onBudget.test(-400.0)).isFalse();
        assertThat(FigurePreviews.onBudget(List.of())).isNull();
    }

    @Test
    void figuresNameTheirMetric() {
        assertThat(FigurePreviews.metric("energy.active")).isEqualTo("activity.activeKcal");
        assertThat(FigurePreviews.metric("energy.intake")).isEqualTo("intake.kcal");
        assertThat(FigurePreviews.metric("bmr.estimate")).isEqualTo("bmr.estimate");
    }

    private static DailyValue day(int n, double value) {
        return new DailyValue(START.plusDays(n), value, null, false, false);
    }

    private static MetricSeries series(DailyValue... values) {
        return new MetricSeries("bmr.estimate", "Resting burn", "kcal", false, true, List.of(values), Map.of());
    }
}
