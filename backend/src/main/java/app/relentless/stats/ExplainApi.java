package app.relentless.stats;

import app.relentless.engine.DayStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/** The Show the working panel (FR-TRD-06), from {@code GET /stats/explain}. */
public final class ExplainApi {

    private ExplainApi() {}

    /**
     * @param formula the formula in symbols
     * @param worked the same formula with the actual numbers filled in
     * @param steps each quantity in the formula, with its value
     * @param inputs the days and sources that went in
     * @param settings the settings applied, with their descriptions
     * @param summary a plain-English explanation
     * @param notes caveats, such as leaning on the starting estimate because data was sparse
     * @param parts what the figure is made of, for the figures on Today's energy card (FR-TRD-08);
     *     empty for the rest
     */
    public record Explanation(
            String figure,
            String label,
            LocalDate date,
            @Schema(nullable = true) Double value,
            @Schema(nullable = true) String unit,
            String formula,
            String worked,
            List<Step> steps,
            StatsApi.WindowView window,
            double coverage,
            StatsApi.Mix provenanceMix,
            int daysUsed,
            List<InputDay> inputs,
            List<SettingUsed> settings,
            String summary,
            List<String> notes,
            String paramsHash,
            List<BreakdownPart> parts) {

        public Explanation {
            parts = parts == null ? List.of() : List.copyOf(parts);
        }

        /** A figure with no breakdown of its parts. */
        public Explanation(
                String figure,
                String label,
                LocalDate date,
                Double value,
                String unit,
                String formula,
                String worked,
                List<Step> steps,
                StatsApi.WindowView window,
                double coverage,
                StatsApi.Mix provenanceMix,
                int daysUsed,
                List<InputDay> inputs,
                List<SettingUsed> settings,
                String summary,
                List<String> notes,
                String paramsHash) {
            this(
                    figure,
                    label,
                    date,
                    value,
                    unit,
                    formula,
                    worked,
                    steps,
                    window,
                    coverage,
                    provenanceMix,
                    daysUsed,
                    inputs,
                    settings,
                    summary,
                    notes,
                    paramsHash,
                    List.of());
        }
    }

    /**
     * One line of a figure's breakdown (FR-TRD-08): a group, such as Steps or a meal, at level 0, or
     * one entry in the group above it at level 1.
     *
     * @param detail how the value came about, such as "8,432 steps × 0.0005 × 106.0 kg", or macros
     * @param counted whether it counts towards the figure; null where that doesn't apply (every
     *     entry eaten counts)
     */
    public record BreakdownPart(
            String label,
            @Schema(nullable = true) String detail,
            @Schema(nullable = true) Double value,
            @Schema(nullable = true) String unit,
            int level,
            @Schema(nullable = true) Boolean counted) {}

    /** One quantity in a formula, such as Ī or λ. */
    public record Step(
            String symbol,
            String label,
            @Schema(nullable = true) Double value,
            @Schema(nullable = true) String unit) {}

    /**
     * One day that went into a figure.
     *
     * @param weight what the day counted for, 0 to 1
     * @param counted whether it went into the figure
     * @param source where the day's values came from, such as its provenance mix
     */
    public record InputDay(
            LocalDate date,
            DayStatus status,
            @Schema(nullable = true) Double value,
            @Schema(nullable = true) Double intake,
            @Schema(nullable = true) Double active,
            @Schema(nullable = true) Double weighIn,
            @Schema(nullable = true) Double trend,
            double weight,
            boolean counted,
            String source) {}

    /** A setting the figure used. Its value has no fixed type: a number, text or null. */
    public record SettingUsed(String key, Object value, String description) {}
}
