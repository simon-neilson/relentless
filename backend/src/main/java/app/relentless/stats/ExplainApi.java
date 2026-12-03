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
     * Resting burn's working (SPEC §5.3) as values, so the app can draw it. One equation holds over
     * the period the weight change is measured across:
     *
     * <pre>
     * eaten − (resting + active) = weight change
     * </pre>
     *
     * Eaten, active and the weight change are recorded; resting is the number that makes it add up
     * (the period's sum), and the figure moves towards it by how tightly the data pins it. Every kcal
     * figure is per day.
     *
     * @param method the Estimated BMR method, {@code bmr.method}
     * @param confidence how much the figure can be leaned on; null for a method that doesn't say
     * @param confidenceLabel the same in words, such as "Early read"
     * @param plusMinus how far out the figure may be, kcal, to the nearest 10; null for a method that
     *     doesn't work it out
     * @param flag what's flagged about the figure, in a few words, such as "Below the expected range";
     *     null with nothing flagged
     * @param why the reason for the figure, in at most two short lines
     * @param next the one thing to do about it, a line: what would make the figure surer, what to
     *     check, or that there's nothing to do
     * @param weighInNotes what there is to say about the weigh-ins used, each a line: one left out as
     *     a slip, a change too fast to be all fat, a smoothed weight that disagrees with them. Usually
     *     empty
     * @param dayNotes what there is to say about the period's days, each a line, for the sheet to put
     *     with its picture of them: why a day filled in later doesn't count, and what days that don't
     *     count do to the figure. Often empty
     * @param marginNote what "give or take" means for this figure, a line; null with no margin
     * @param periodFrom the day the weight change is measured from: the first weigh-in used
     * @param periodTo the day it's measured to: the last weigh-in used
     * @param periodDays the days between them
     * @param daysLogged the period's days that count in the sum: logged at the time
     * @param daysFilledLater the period's days filled in later, which don't count where the method
     *     reads actual weigh-ins: a filled-in day is an estimate, and some are worked out from this
     *     figure
     * @param fromWeighIns whether the weight change is read from the weigh-ins themselves, rather
     *     than from the smoothed weight
     * @param weighIns the weigh-ins the change is read from, oldest first
     * @param weighInsLeftOut weigh-ins in those days left out as slips: too far from the others to be
     *     a weight
     * @param weighInToCheck one of {@code weighIns} that sits well off the line through the others,
     *     which {@code next} asks the user to check; null with none
     * @param meanIntake eaten, the mean over the days that count, in whole kcal; null with none
     * @param meanActive active burn over the same days, in whole kcal
     * @param weightStart the weight at {@code periodFrom}, kg: on the line through the weigh-ins
     * @param weightEnd the weight at {@code periodTo}, kg
     * @param weightChange the change between them, kg
     * @param kcalPerKg what a kilo of body weight is worth
     * @param impliedBalance the weight change as whole kcal a day, positive when weight rose: {@code
     *     kcalPerKg × weightChange ÷ periodDays}, from the change as it's given here
     * @param observed the period's sum, in whole kcal: exactly {@code meanIntake − meanActive −
     *     impliedBalance} as they're given here, so the equation a screen draws from them always adds
     *     up; null when it can't be done
     * @param observedPlusMinus how far out the sum may be, kcal, to the nearest 10
     * @param observedUsed the sum as it counts: the same as {@code observed}, except in the {@code
     *     windowed} method, which holds a sum outside the expected range to its edge
     * @param held whether the sum was too far from the figure to be right, so it hardly counts
     * @param loose whether the sum is too loosely pinned to say much on its own
     * @param gap why there's no sum, in words; null when there is one
     * @param previous the figure the day before (the starting figure until a sum has counted)
     * @param previousPlusMinus how far out that was, kcal, to the nearest 10
     * @param moved the share of the way from {@code previous} to the sum the figure moved today, 0 to 1
     * @param estimate today's figure
     * @param prior the starting figure, or null with none
     * @param priorFromProfile whether the starting figure is worked out from the profile rather than
     *     set by hand
     * @param bandLow the expected range's lower edge
     * @param bandHigh its upper edge
     * @param coverage the share of the period's days that count
     * @param minCoverage the share it takes for the sum to count in full
     * @param smoothedOff whether the smoothed weight sits away from the weigh-ins used
     * @param raw for the {@code windowed} method: the sum mixed with the starting figure, which the
     *     figure moves towards
     * @param history the figure day by day over the last four weeks, oldest first
     * @param lookBack the same day worked out looking back other numbers of days ({@code
     *     bmr.windowDays}), the user's own among them, fewest days first
     */
    public record BmrWorking(
            String method,
            @Schema(nullable = true) StatsApi.BmrConfidence confidence,
            @Schema(nullable = true) String confidenceLabel,
            @Schema(nullable = true) Double plusMinus,
            @Schema(nullable = true) String flag,
            List<String> why,
            String next,
            List<String> weighInNotes,
            List<String> dayNotes,
            @Schema(nullable = true) String marginNote,
            @Schema(nullable = true) LocalDate periodFrom,
            @Schema(nullable = true) LocalDate periodTo,
            @Schema(nullable = true) Integer periodDays,
            int daysLogged,
            int daysFilledLater,
            boolean fromWeighIns,
            List<BmrWeighIn> weighIns,
            List<BmrWeighIn> weighInsLeftOut,
            @Schema(nullable = true) BmrWeighIn weighInToCheck,
            @Schema(nullable = true) Double meanIntake,
            @Schema(nullable = true) Double meanActive,
            @Schema(nullable = true) Double weightStart,
            @Schema(nullable = true) Double weightEnd,
            @Schema(nullable = true) Double weightChange,
            int kcalPerKg,
            @Schema(nullable = true) Double impliedBalance,
            @Schema(nullable = true) Double observed,
            @Schema(nullable = true) Double observedPlusMinus,
            @Schema(nullable = true) Double observedUsed,
            boolean held,
            boolean loose,
            @Schema(nullable = true) String gap,
            @Schema(nullable = true) Double previous,
            @Schema(nullable = true) Double previousPlusMinus,
            double moved,
            @Schema(nullable = true) Double estimate,
            @Schema(nullable = true) Double prior,
            boolean priorFromProfile,
            @Schema(nullable = true) Double bandLow,
            @Schema(nullable = true) Double bandHigh,
            double coverage,
            double minCoverage,
            boolean smoothedOff,
            @Schema(nullable = true) Double raw,
            List<BmrHistoryDay> history,
            List<BmrLookBack> lookBack) {}

    /** A weigh-in resting burn's weight change is read from. */
    public record BmrWeighIn(LocalDate date, double kg) {}

    /**
     * Resting burn on one day, worked out looking back a given number of days: a full rerun of the
     * calculation with only {@code bmr.windowDays} changed.
     *
     * @param days how far back it looks
     * @param yours whether it's the user's own setting
     * @param sum that day's sum, or null when it can't be done
     * @param sumPlusMinus how far out the sum may be, kcal, to the nearest 10
     * @param estimate the day's resting burn with that setting
     * @param plusMinus how far out the figure may be, kcal, to the nearest 10
     * @param confidenceLabel how much the figure can be leaned on, such as "Early read"
     */
    public record BmrLookBack(
            int days,
            boolean yours,
            @Schema(nullable = true) Double sum,
            @Schema(nullable = true) Double sumPlusMinus,
            @Schema(nullable = true) Double estimate,
            @Schema(nullable = true) Double plusMinus,
            @Schema(nullable = true) String confidenceLabel) {}

    /**
     * One day of resting burn's history.
     *
     * @param estimate the figure that day
     * @param plusMinus how far out it may be, kcal; null for a method that doesn't work it out
     * @param held whether that day's sum was too far out to be right
     */
    public record BmrHistoryDay(
            LocalDate date,
            @Schema(nullable = true) Double estimate,
            @Schema(nullable = true) Double plusMinus,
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

    /**
     * One quantity in a formula.
     *
     * @param symbol its symbol there, such as Ī or λ; empty where the formula is written in words
     */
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
