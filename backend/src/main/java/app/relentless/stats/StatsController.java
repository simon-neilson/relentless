package app.relentless.stats;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Stats", description = "Calculated figures, trends and Show the working (SPEC §5, FR-TRD)")
class StatsController {

    private static final String WINDOW_HELP = "last:30, last:30@2026-08-08, range:2026-01-01..2026-02-14, week,"
            + " week:2026-08-05, month, month:2026-08, since:2026-01-01 or all";

    private final StatsService stats;
    private final Explainer explainer;

    StatsController(StatsService stats, Explainer explainer) {
        this.stats = stats;
        this.explainer = explainer;
    }

    @GetMapping("/stats")
    @Operation(
            operationId = "getStat",
            summary = "One figure for a metric over a window",
            description = "Null when there's no data, never zero. Every figure reports coverage, provenance mix"
                    + " and the engine parameter set it used.")
    StatsApi.StatResponse stat(
            CurrentUser user,
            @Parameter(description = "Such as intake.kcal, weight.trend, measurement.waist, bmr.estimate") @RequestParam
                    String metric,
            @Parameter(description = WINDOW_HELP) @RequestParam String window,
            @Parameter(description = "sum, mean, median, min, max, count, first, last, delta, perWeek or slope")
                    @RequestParam(defaultValue = "mean")
                    String aggregation,
            @Parameter(description = "Include the daily values") @RequestParam(defaultValue = "false") boolean series) {
        return stats.stat(user.id(), metric, window, aggregation, series);
    }

    @GetMapping("/stats/days/{date}")
    @Operation(operationId = "getDayStats", summary = "A day's energy in, active burn, Estimated BMR and balance")
    StatsApi.DayResponse day(
            CurrentUser user, @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return stats.day(user.id(), date);
    }

    @GetMapping("/stats/explain")
    @Operation(
            operationId = "explainStat",
            summary = "Show the working for a calculated figure",
            description = "figure is bmr.estimate, energy.balance, energy.balanceSmoothed, weight.trend,"
                    + " measurement.<key>.trend, or aggregate (with metric, window and aggregation).")
    ExplainApi.Explanation explain(
            CurrentUser user,
            @RequestParam String figure,
            @Parameter(description = "The day of the figure; today when left out")
                    @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date,
            @RequestParam(required = false) String metric,
            @Parameter(description = WINDOW_HELP) @RequestParam(required = false) String window,
            @RequestParam(required = false) String aggregation) {
        return explainer.explain(user.id(), figure, date, metric, window, aggregation);
    }

    @GetMapping("/trends")
    @Operation(
            operationId = "getTrend",
            summary = "A metric's daily values and trend over a window, with new lows and highs")
    StatsApi.TrendResponse trend(
            CurrentUser user,
            @Parameter(description = "Such as weight.trend, measurement.waist or intake.kcal") @RequestParam
                    String metric,
            @Parameter(description = WINDOW_HELP) @RequestParam String window) {
        return stats.trend(user.id(), metric, window);
    }

    @GetMapping("/trends/body-energy")
    @Operation(
            operationId = "getBodyEnergyChart",
            summary = "The body and energy chart: weight and waist with trends, daily and smoothed deficit,"
                    + " Estimated BMR, the Start BMR line and targets (FR-TRD-05)")
    StatsApi.ChartResponse bodyEnergy(
            CurrentUser user, @Parameter(description = WINDOW_HELP) @RequestParam(defaultValue = "all") String window) {
        return stats.bodyEnergy(user.id(), window);
    }
}
