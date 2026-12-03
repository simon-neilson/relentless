package app.relentless.stats;

import app.relentless.engine.DayStatus;
import app.relentless.engine.ProvenanceMix;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Response bodies for {@code /api/v1/stats} and {@code /api/v1/trends} (SPEC §5.5, §8.5). */
public final class StatsApi {

    private StatsApi() {}

    /** The dates a figure covers, both ends included. */
    public record WindowView(String spec, LocalDate from, LocalDate to, int days) {
        static WindowView of(ResolvedWindow window) {
            return new WindowView(window.spec(), window.from(), window.to(), window.days());
        }
    }

    /** Shares of precise, estimated and reconstructed data, adding up to 1 (or all 0 with no data). */
    public record Mix(double precise, double estimated, double reconstructed) {
        static Mix of(ProvenanceMix mix) {
            ProvenanceMix shares = mix.shares();
            return new Mix(round(shares.precise(), 3), round(shares.estimated(), 3), round(shares.reconstructed(), 3));
        }
    }

    /**
     * @param partial the day is still open, so the value may change; not counted in the figure
     * @param reconstructed the day was back-filled from recall (FR-TRD-03)
     */
    public record Point(LocalDate date, double value, boolean partial, boolean reconstructed) {}

    /**
     * One figure from {@code GET /stats}.
     *
     * @param value null when there's no data, never zero
     * @param coverage the share of days in the window with the data, weighted by provenance, 0 to 1
     * @param daysUsed how many days went into the value
     * @param available false while nothing supplies this metric yet
     * @param series the daily values, when asked for
     * @param paramsHash the engine parameter set used (FR-ENG-04)
     * @param confidence how many readings stand behind the value, as a tier (FR-COACH-13)
     * @param restartedOn for a trend, the date inside the window it started again from fresh readings
     *     (§5.2); a delta or slope runs from there
     */
    public record StatResponse(
            String metric,
            String label,
            @Schema(nullable = true) String unit,
            String aggregation,
            @Schema(nullable = true) Double value,
            WindowView window,
            double coverage,
            Mix provenanceMix,
            int daysUsed,
            boolean available,
            @Schema(nullable = true) List<Point> series,
            String paramsHash,
            FigureConfidence confidence,
            @Schema(nullable = true) LocalDate restartedOn) {}

    /**
     * @param value the day's raw value (a weigh-in), or null
     * @param newLow the raw value is the lowest so far (FR-TRD-04)
     * @param newHigh the raw value is the highest so far
     */
    public record TrendPoint(
            LocalDate date,
            @Schema(nullable = true) Double value,
            @Schema(nullable = true) Double trend,
            boolean newLow,
            boolean newHigh) {}

    /**
     * A metric's trend from {@code GET /trends}.
     *
     * @param latest the trend at the end of the window
     * @param change the trend's change over the window, or since it started again inside it
     * @param slopePerWeek the least-squares change per week of the trend, over the same days
     * @param restartedOn the last date on or before the window's end the trend started again from
     *     fresh readings (§5.2): after a long gap, or when they all sat well away from it
     * @param confidence how many readings stand behind the trend since then, as a tier (FR-COACH-13)
     * @param lowest the lowest trend in the window
     * @param highest the highest trend in the window
     */
    public record TrendResponse(
            String metric,
            String label,
            @Schema(nullable = true) String unit,
            WindowView window,
            @Schema(nullable = true) Double latest,
            @Schema(nullable = true) Double change,
            @Schema(nullable = true) Double slopePerWeek,
            @Schema(nullable = true) Double lowest,
            @Schema(nullable = true) Double highest,
            double coverage,
            Mix provenanceMix,
            int daysUsed,
            boolean available,
            List<TrendPoint> series,
            String paramsHash,
            @Schema(nullable = true) LocalDate restartedOn,
            FigureConfidence confidence) {}

    /**
     * Estimated BMR on a day, with the flags Show the working explains.
     *
     * @param lowConfidence the figure is outside the expected range around the starting figure
     * @param leaningOnPrior the figure rests on the starting figure rather than on data
     * @param confidence how much the figure can be leaned on; null for a method that doesn't say, or
     *     with no figure
     * @param plusMinus how far out the figure may be, kcal, to the nearest 10; null likewise
     */
    public record BmrView(
            @Schema(nullable = true) Double value,
            boolean lowConfidence,
            boolean leaningOnPrior,
            double coverage,
            @Schema(nullable = true) Double startingEstimate,
            @Schema(nullable = true) BmrConfidence confidence,
            @Schema(nullable = true) Double plusMinus) {}

    /** How much a resting burn figure can be leaned on (SPEC §5.3), from how tightly its data pins it. */
    public enum BmrConfidence {
        /** No sum has counted yet: it's the starting figure. */
        STARTING("Starting figure"),
        /** Data is moving it and it's still loosely pinned. */
        EARLY("Early read"),
        /** Pinned by the data. */
        FIRM("Firm");

        private final String label;

        BmrConfidence(String label) {
            this.label = label;
        }

        /** The words the app shows for it. */
        public String label() {
            return label;
        }

        /** The engine's confidence as the API gives it; null for null. */
        public static BmrConfidence of(app.relentless.engine.BmrPoint.Confidence confidence) {
            return confidence == null ? null : valueOf(confidence.name());
        }
    }

    /**
     * A measurement as Today shows it.
     *
     * @param value the latest reading on or before the day
     * @param readOn the date of that reading
     * @param trend the trend on the day
     */
    public record MeasureView(
            @Schema(nullable = true) Double value,
            @Schema(nullable = true) LocalDate readOn,
            @Schema(nullable = true) Double trend,
            @Schema(nullable = true) String unit) {}

    /** The day's food and drink totals, all optional. */
    public record Nutrition(
            @Schema(nullable = true) Double kcal,
            @Schema(nullable = true) Double proteinG,
            @Schema(nullable = true) Double carbsG,
            @Schema(nullable = true) Double fatG,
            @Schema(nullable = true) Double sugarG,
            @Schema(nullable = true) Double fibreG,
            @Schema(nullable = true) Double alcoholStd) {}

    /** A confirmed derived target, for target lines and macro ticks. */
    public record TargetView(String name, String metric, String comparator, double value, String unit) {}

    /**
     * Today's energy figures (FR-TRD-01), from {@code GET /stats/days/{date}}.
     *
     * @param partial the day is still open, so its figures will change
     * @param activeSource the {@code activity.activeKcalSource} setting used
     * @param balance intake − (Estimated BMR + active); negative is a deficit
     * @param activeParts the active burn in its categories, which with the resting burn are the four
     *     a day's burn is shared out between; null when the setting isn't {@code added} or the burn
     *     was set by hand
     */
    public record DayResponse(
            LocalDate date,
            DayStatus status,
            boolean partial,
            @Schema(nullable = true) Nutrition intake,
            @Schema(nullable = true) Double activeKcal,
            String activeSource,
            BmrView estimatedBmr,
            @Schema(nullable = true) Double out,
            @Schema(nullable = true) Double balance,
            @Schema(nullable = true) Double balanceSmoothed,
            MeasureView weight,
            MeasureView waist,
            @Schema(nullable = true) Double steps,
            List<TargetView> targets,
            String paramsHash,
            @Schema(nullable = true) ActiveParts activeParts) {}

    /**
     * A day's active burn in its three categories (§5.4, FR-DEV-06), adding up to the active burn.
     *
     * @param stepsKcal all the day's steps, workouts or not
     * @param workoutsKcal gym sessions, other logged workouts and the devices' own workouts
     * @param otherKcal other logged activity, and what the devices measured beyond the rest
     */
    public record ActiveParts(double stepsKcal, double workoutsKcal, double otherKcal) {}

    /**
     * One day of the body and energy chart (FR-TRD-05).
     *
     * @param logged the day's intake is complete, so it counts towards the energy figures
     * @param bmr Estimated BMR (smoothed)
     * @param bmrConfidence how much that day's Estimated BMR can be leaned on; null for a method that
     *     doesn't say, or with no figure
     */
    public record ChartDay(
            LocalDate date,
            DayStatus status,
            boolean logged,
            boolean reconstructed,
            @Schema(nullable = true) Double weight,
            @Schema(nullable = true) Double weightTrend,
            @Schema(nullable = true) Double waist,
            @Schema(nullable = true) Double waistTrend,
            @Schema(nullable = true) Double balance,
            @Schema(nullable = true) Double balanceSmoothed,
            @Schema(nullable = true) Double bmr,
            boolean bmrLowConfidence,
            boolean bmrLeaningOnPrior,
            @Schema(nullable = true) BmrConfidence bmrConfidence,
            boolean weightNewLow,
            boolean waistNewLow) {}

    /**
     * The headline figures under the chart.
     *
     * @param weightChange the trend's change over the window, or since it started again inside it (§5.2)
     */
    public record ChartSummary(
            @Schema(nullable = true) Double weightTrend,
            @Schema(nullable = true) Double weightChange,
            @Schema(nullable = true) Double waistTrend,
            @Schema(nullable = true) Double waistChange,
            @Schema(nullable = true) Double bmr,
            @Schema(nullable = true) Double balanceSmoothed) {}

    /** How much of the window has each kind of data (FR-TRD-03). */
    public record ChartCoverage(double intake, double weight, double waist) {}

    /**
     * The body and energy chart, from {@code GET /trends/body-energy}.
     *
     * @param startBmr the Start BMR line: {@code bmr.startKcal}, or the starting estimate at the window's start
     * @param params the engine parameters used, keyed by setting
     */
    public record ChartResponse(
            WindowView window,
            List<ChartDay> days,
            @Schema(nullable = true) Double startBmr,
            List<TargetView> targets,
            ChartSummary summary,
            ChartCoverage coverage,
            String paramsHash,
            Map<String, Object> params) {}

    /**
     * Which metrics have data in a window, from {@code GET /trends/with-data}, so screens list only
     * those.
     */
    public record MetricsWithData(WindowView window, List<MetricDays> metrics) {}

    /**
     * @param days the days in the window with a value other than zero
     */
    public record MetricDays(String metric, int days) {}

    static double round(double value, int places) {
        double scale = Math.pow(10, places);
        return Math.round(value * scale) / scale;
    }

    /**
     * One of Today's metric tiles (FR-TRD-09).
     *
     * @param metric the stats metric, such as {@code activity.steps} or {@code measurement.weight}
     * @param label what the metric is called
     * @param value the day's figure: for a measurement, the latest reading on or before the day; for
     *     anything else the day's own value, so far on an open day; null when there's none
     * @param partial the day is still open, so the figure may grow
     * @param readOn for a measurement, the date of that reading
     * @param trend for a measurement, its trend on the day
     * @param average7 for anything but a measurement, the mean of the complete days in the 7 days to
     *     the day
     */
    public record DayTile(
            String metric,
            String label,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) Double value,
            boolean partial,
            @Schema(nullable = true) LocalDate readOn,
            @Schema(nullable = true) Double trend,
            @Schema(nullable = true) Double average7) {}

    /** Today's metric tiles for a day, in the order asked for; unknown metrics are left out. */
    public record DayTiles(LocalDate date, List<DayTile> tiles) {}

    /**
     * A metric's normal (FR-TRD-13): the middle half of the person's own daily figures over the
     * days before the shown day.
     *
     * @param low the 25th percentile
     * @param high the 75th percentile
     * @param days the days with data it was worked out from
     * @param value the shown day's figure; null with none yet
     * @param lowest the scale's start: the lowest of those days and the shown day
     * @param highest the scale's end
     */
    public record MetricNormal(
            String metric,
            String label,
            @Schema(nullable = true) String unit,
            double low,
            double high,
            double median,
            int days,
            @Schema(nullable = true) Double value,
            double lowest,
            double highest) {}

    /** The normals for a day, in the order asked for; metrics without one are left out. */
    public record MetricNormals(LocalDate date, List<MetricNormal> normals) {}
}
