package app.relentless.stats;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/** Response bodies for {@code /api/v1/trends/estimates} (FR-MEAS-06 to FR-MEAS-08). */
public final class EstimatesApi {

    private EstimatesApi() {}

    /** A reference line, such as 130 cm² for visceral obesity. */
    public record EstimateLine(double value, String label) {}

    /**
     * A measurement an equation needs.
     *
     * @param site where it's taken, from its definition
     * @param purpose what the type is for
     */
    public record EstimateInput(
            String key,
            String label,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) String site,
            @Schema(nullable = true) String purpose) {}

    /**
     * An equation, as data (FR-MEAS-06).
     *
     * @param decimals how many decimals to show the value with
     * @param errorNote what the error band means, or null when it has none
     */
    public record EstimateEquation(
            String key,
            String metric,
            String label,
            String unit,
            int decimals,
            String about,
            String source,
            @Schema(nullable = true) String sourceNote,
            @Schema(nullable = true) String population,
            @Schema(nullable = true) String errorNote,
            List<EstimateLine> lines,
            List<EstimateInput> inputs) {}

    /**
     * One input as it went into a day's estimate.
     *
     * @param coefficient what it's multiplied by, or null in a ratio
     * @param measuredOn the day of the reading, or null for age, height and BMI
     * @param contribution coefficient × value, or null in a ratio
     */
    public record EstimateTerm(
            String input,
            String label,
            @Schema(nullable = true) Double coefficient,
            double value,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) LocalDate measuredOn,
            @Schema(nullable = true) Double contribution) {}

    /**
     * One day's estimate.
     *
     * @param low the bottom of the likely range, or null when the equation has no error band
     * @param high the top of the likely range, or null
     * @param cautions why it's shown with a note: OUTSIDE_AGES, OUTSIDE_BMIS or BELOW_ZERO
     */
    public record EstimatePoint(
            LocalDate date,
            double value,
            @Schema(nullable = true) Double low,
            @Schema(nullable = true) Double high,
            List<EstimateTerm> terms,
            List<String> cautions) {}

    /**
     * What moved one input's share of the estimate between two days.
     *
     * @param inputChange how much the input itself changed
     * @param contribution how much that moved the estimate
     */
    public record EstimateDriver(
            String input,
            String label,
            double inputChange,
            @Schema(nullable = true) String unit,
            double contribution) {}

    /** The change from the window's first estimate to its last, split into its inputs. */
    public record EstimateChange(LocalDate from, LocalDate to, double change, List<EstimateDriver> drivers) {}

    /** A companion figure shown beside the estimate, such as waist-to-height. */
    public record EstimateCompanion(
            String key,
            String label,
            String unit,
            int decimals,
            @Schema(nullable = true) EstimatePoint latest,
            List<EstimateLine> lines) {}

    /** A reading of the same thing from a scan, shown beside the estimate and never mixed into it. */
    public record EstimateScan(LocalDate date, double value) {}

    /**
     * What stops there being an estimate yet.
     *
     * @param profile profile facts it needs that aren't set: sex, dateOfBirth or height
     * @param measurements measurements with no reading yet
     * @param noDayWithAll every measurement has a reading, but never all on the same day
     * @param underAge younger than the equation was made for
     */
    public record EstimateNeeds(
            List<String> profile, List<EstimateInput> measurements, boolean noDayWithAll, boolean underAge) {}

    /**
     * An estimate in the Trends list.
     *
     * @param latest the most recent estimate, or null when there's none yet
     */
    public record EstimateSummary(
            EstimateEquation equation,
            @Schema(nullable = true) EstimatePoint latest,
            EstimateNeeds needs) {}

    public record EstimatesResponse(List<EstimateSummary> estimates) {}

    /**
     * An estimate over a window (FR-MEAS-07).
     *
     * @param latest the most recent estimate up to the window's end, or null
     * @param change from the window's first estimate to its last, or null with fewer than two
     * @param mayBeMuscle the input that stands for fat under the skin grew while the weight trend held
     *     or fell, so part of a fall may be muscle, not fat
     * @param scans readings of the same thing from a scan in the window
     */
    public record EstimateResponse(
            EstimateEquation equation,
            StatsApi.WindowView window,
            List<EstimatePoint> points,
            @Schema(nullable = true) EstimatePoint latest,
            @Schema(nullable = true) EstimateChange change,
            boolean mayBeMuscle,
            @Schema(nullable = true) EstimateCompanion companion,
            List<EstimateScan> scans,
            EstimateNeeds needs) {}
}
