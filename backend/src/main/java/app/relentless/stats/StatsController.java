package app.relentless.stats;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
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
    private final EstimateService estimates;
    private final YourNormal normal;
    private final WorkingUnits units;

    StatsController(
            StatsService stats, Explainer explainer, EstimateService estimates, YourNormal normal, WorkingUnits units) {
        this.stats = stats;
        this.explainer = explainer;
        this.estimates = estimates;
        this.normal = normal;
        this.units = units;
    }

    @GetMapping("/stats/normal")
    @Operation(
            operationId = "getNormals",
            summary = "Your normal for each metric on a day (FR-TRD-13)",
            description = "The middle half (25th to 75th percentile) of the person's own daily figures over the"
                    + " stats.normalDays days before the date, for each metric with data on at least"
                    + " stats.normalMinDays of them. Others are left out. At most 20.")
    StatsApi.MetricNormals normals(
            CurrentUser user,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "Such as activity.steps, sleep.duration or heart.resting") @RequestParam
                    List<String> metrics) {
        return normal.normals(user.id(), date, metrics);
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

    @GetMapping("/stats/days/{date}/tiles")
    @Operation(
            operationId = "getDayTiles",
            summary = "Today's metric tiles for a day, in one call (FR-TRD-09)",
            description = "Each metric's figure on the day; for a measurement the latest reading with its trend,"
                    + " for anything else the 7-day average too. Unknown metrics are left out. At most 20.")
    StatsApi.DayTiles tiles(
            CurrentUser user,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "Such as measurement.weight, activity.steps or sleep.duration") @RequestParam
                    List<String> metrics) {
        return stats.tiles(user.id(), date, metrics);
    }

    @GetMapping("/stats/explain")
    @Operation(
            operationId = "explainStat",
            summary = "Show the working for a calculated figure",
            description =
                    "figure is bmr.estimate, energy.balance, energy.balanceSmoothed, energy.active, energy.intake,"
                            + " weight.trend,"
                            + " measurement.<key>.trend, estimate.<key>, or aggregate (with metric, window and"
                            + " aggregation).")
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
        // In the person's body-weight unit (FR-MEAS-02); worked out in kg.
        return units.in(
                user.id(),
                () -> WorkingUnits.shown(explainer.explain(user.id(), figure, date, metric, window, aggregation)));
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

    @GetMapping("/trends/with-data")
    @Operation(
            operationId = "getMetricsWithData",
            summary = "Which of the given metrics have data in a window",
            description = "Each metric with a value other than zero on at least one day, and how many days."
                    + " Metrics with no data, and unknown ones, are left out. At most 60 are checked.")
    StatsApi.MetricsWithData withData(
            CurrentUser user,
            @Parameter(description = "Such as intake.kcal, sleep.duration or measurement.waist") @RequestParam
                    List<String> metrics,
            @Parameter(description = WINDOW_HELP) @RequestParam(defaultValue = "all") String window) {
        return stats.withData(user.id(), metrics, window);
    }

    @GetMapping("/trends/estimates")
    @Operation(
            operationId = "getEstimates",
            summary = "Estimates worked out from measurements, such as visceral fat (FR-MEAS-06)",
            description = "Every equation, with its latest estimate and what's missing when there's none yet."
                    + " Estimates are never measurements, and each shows its likely range.")
    EstimatesApi.EstimatesResponse estimates(CurrentUser user) {
        return estimates.list(user.id());
    }

    @GetMapping("/trends/estimates/{key}")
    @Operation(
            operationId = "getEstimate",
            summary = "One estimate over a window, with its likely range, what moved it and its companion"
                    + " (FR-MEAS-07, FR-MEAS-08)")
    EstimatesApi.EstimateResponse estimate(
            CurrentUser user,
            @Parameter(description = "Such as visceralFat or waistToHeight") @PathVariable String key,
            @Parameter(description = WINDOW_HELP) @RequestParam(defaultValue = "all") String window) {
        return estimates.estimate(user.id(), key, window);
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
