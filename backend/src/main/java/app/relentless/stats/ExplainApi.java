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
     * @param bmr resting burn's working as values the app can draw, step by step; null for every
     *     other figure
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
            List<BreakdownPart> parts,
            @Schema(nullable = true) BmrWorking bmr,
            @Schema(nullable = true) FigurePicture picture) {

        public Explanation {
            parts = parts == null ? List.of() : List.copyOf(parts);
        }

        /** Resting burn, with its own working and no picture. */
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
                String paramsHash,
                List<BreakdownPart> parts,
                BmrWorking bmr) {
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
                    parts,
                    bmr,
                    null);
        }

        /** The same explanation with its picture. */
        public Explanation withPicture(FigurePicture picture) {
            return new Explanation(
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
                    parts,
                    bmr,
                    picture);
        }

        /** A figure with a breakdown and no resting-burn working. */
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
                String paramsHash,
                List<BreakdownPart> parts) {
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
                    parts,
                    null);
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
     * A figure's working as pictures (FR-TRD-06), for every figure but resting burn, which has
     * {@link BmrWorking}: its equation as terms, and its last four weeks.
     *
     * @param terms the equation's terms in order; the first has no operator
     * @param result what they come to
     * @param untrusted why the result can't be trusted, in plain words; null when it can
     * @param history the figure day by day over the last four weeks, oldest first
     * @param daysLogged of the days in {@code history}, how many were logged in full (for smoothed
     *     weight: how many had a weigh-in)
     */
    public record FigurePicture(
            List<Term> terms,
            Term result,
            @Schema(nullable = true) String untrusted,
            List<HistoryDay> history,
            int daysLogged) {}

    /**
     * One term of a figure's equation.
     *
     * @param op how it joins the terms before it: {@code +}, {@code −} or {@code ÷}; null for the
     *     first
     * @param role what it is, for its colour: eaten, resting, active, steps, workouts, other, meal,
     *     balance, weight, count
     */
    public record Term(
            String label,
            @Schema(nullable = true) Double value,
            @Schema(nullable = true) String unit,
            String role,
            @Schema(nullable = true) String op) {}

    /**
     * The figure on one day.
     *
     * @param logged the day was logged in full (for smoothed weight: it had a weigh-in)
     * @param flagged the figure that day can't be trusted, such as a balance on a resting burn
     *     that couldn't be
     */
    public record HistoryDay(
            LocalDate date, @Schema(nullable = true) Double value, boolean logged, boolean flagged) {}

    /**
     * Resting burn's working (SPEC §5.3) as values, so the app can draw each step: what was logged,
     * what the weight did, the gap between them, the blend with the starting estimate, and the
     * smoothing from yesterday's estimate. Every kcal figure is per day.
     *
     * @param meanIntake Ī, or null with no logged days
     * @param meanActive Ā
     * @param trendFrom the day the weight change is measured from
     * @param trendStart trend weight on {@code trendFrom}, kg
     * @param trendEnd trend weight on the day, kg
     * @param trendChange ΔT, kg
     * @param trendSpanDays the days ΔT covers
     * @param kcalPerKg ρ
     * @param impliedBalance ρ × ΔT ÷ days: positive is a surplus
     * @param observed B_obs = Ī − Ā − implied balance, or null when nothing could be observed
     * @param observedUsed the observed value as blended in: held to the band when it's outside
     * @param held whether the observed value was held to the band's edge ({@code bmr.holdToBand})
     * @param gap why nothing was observed, in words; null when something was
     * @param prior the starting estimate, or null with none
     * @param priorFromProfile whether the starting estimate is worked out from the profile rather than
     *     set by hand
     * @param lambda λ, the observed value's share of today's raw estimate
     * @param raw B_raw
     * @param previous yesterday's estimate
     * @param estimate today's estimate, B
     * @param bandLow the plausible band's lower edge
     * @param bandHigh its upper edge
     * @param history the estimate day by day over the last four weeks, oldest first
     * @param lookBack the same day worked out looking back other numbers of days ({@code
     *     bmr.windowDays}), the user's own among them, fewest days first
     */
    public record BmrWorking(
            @Schema(nullable = true) Double meanIntake,
            @Schema(nullable = true) Double meanActive,
            @Schema(nullable = true) LocalDate trendFrom,
            @Schema(nullable = true) Double trendStart,
            @Schema(nullable = true) Double trendEnd,
            @Schema(nullable = true) Double trendChange,
            @Schema(nullable = true) Integer trendSpanDays,
            int kcalPerKg,
            @Schema(nullable = true) Double impliedBalance,
            @Schema(nullable = true) Double observed,
            @Schema(nullable = true) Double observedUsed,
            boolean held,
            @Schema(nullable = true) String gap,
            @Schema(nullable = true) Double prior,
            boolean priorFromProfile,
            double coverage,
            double minCoverage,
            double lambda,
            @Schema(nullable = true) Double raw,
            @Schema(nullable = true) Double previous,
            double smoothingBeta,
            @Schema(nullable = true) Double estimate,
            @Schema(nullable = true) Double bandLow,
            @Schema(nullable = true) Double bandHigh,
            List<BmrHistoryDay> history,
            List<BmrLookBack> lookBack) {}

    /**
     * Resting burn on one day, worked out looking back a given number of days: a full rerun of the
     * calculation with only {@code bmr.windowDays} changed.
     *
     * @param days how far back it looks
     * @param yours whether it's the user's own setting
     * @param stored kcal a day the weight change says was stored (negative: lost)
     * @param sum this week's sum, B_obs, or null when nothing could be observed
     * @param estimate the day's resting burn with that setting
     */
    public record BmrLookBack(
            int days,
            boolean yours,
            @Schema(nullable = true) Double stored,
            @Schema(nullable = true) Double sum,
            @Schema(nullable = true) Double estimate) {}

    /**
     * One day of resting burn's history.
     *
     * @param estimate B that day
     * @param raw B_raw, what it moved towards
     * @param observed B_obs, before any hold
     * @param held whether the observed value was held to the band
     */
    public record BmrHistoryDay(
            LocalDate date,
            @Schema(nullable = true) Double estimate,
            @Schema(nullable = true) Double raw,
            @Schema(nullable = true) Double observed,
            boolean held) {}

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
