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

        /** The same explanation with its settings named. */
        public Explanation withSettings(List<SettingUsed> settings) {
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
     * Resting burn's working (SPEC §5.3): the words the sheet says and the values it draws. One
     * equation holds over the days the weight change is read across:
     *
     * <pre>
     * eaten − (resting + active) = weight change
     * </pre>
     *
     * Eaten, active and the weight change are recorded; resting is the number that makes it add up
     * over those days on their own, and the day's resting burn moves towards that by how tightly the
     * days pin it. Every kcal figure is per day. The sentences are written by the server, so the
     * phone, the web and the coach say the same thing.
     *
     * @param method the Estimated BMR method, {@code bmr.method}
     * @param about what resting burn is, a line for under the figure
     * @param confidence how much the figure can be leaned on, as the bars show it: a rough estimate
     *     until the person's own data has made it theirs, then an early read or firm; null for a
     *     method that doesn't say, with no figure, and for a flagged figure
     * @param confidenceLabel the words beside the bars: "Rough estimate", "Early read", "Firm", or
     *     "Last checked 21 April" when nothing in the days it looks back over could check it; for
     *     a flagged figure, its flag
     * @param lastChecked the day the figure was last checked against a sum, when that's before the
     *     days it looks back over and {@code confidenceLabel} says so: the sheet then draws a clock
     *     in place of the bars, which would say how sure it was and not how old; null otherwise
     * @param plusMinus how far out the figure may be, kcal, to the nearest 10, said as "give or
     *     take"; null for a method that doesn't work it out, and for a flagged figure, whose data
     *     can't be taken at its word
     * @param flag what's flagged about the figure, in a few words that replace the confidence:
     *     "Looks too low" or "Looks too high"; null with nothing flagged
     * @param why the reason for the figure, in two short lines
     * @param next the one thing to do about it, a line: what would make the figure surer, what to
     *     check, or that there's nothing to do. The sheet puts it straight under the why
     * @param notes what else the person needs up front, each a line, at most two, for under the
     *     next step: a weigh-in left out or set aside, a change too fast to be all fat, a weight
     *     trend that disagrees with the weigh-ins. Usually empty
     * @param dayNotes what there is to say about the days, each a line, for the sheet to put with
     *     its picture of them. Often empty
     * @param giveOrTakeNote what "give or take" means for this figure, a line; null with none
     * @param equation the one equation with what the days put in each place
     * @param weighInsNote where the weight change is read from, a line for under the weigh-ins'
     *     picture; null with no weight change
     * @param scale the figure the day before, what the days say on their own and the figure now,
     *     for one scale: only the figure when there's no sum, and empty with neither
     * @param movedNote how far the figure moved towards what the days say and why that far, a
     *     line; null when there's nothing to say
     * @param historyTitle what the history covers, such as "Your resting burn, 3 to 30 June"; null
     *     with under two days of it, and for a flagged figure, whose last four weeks aren't worth
     *     a picture
     * @param historyNote a line for under the history when it shows the figure leaving what it
     *     started from: that the line is the estimate settling, not the body changing; null
     *     otherwise
     * @param periodFrom the first day the weight change is read from: the first weigh-in on the
     *     line
     * @param periodTo the last: the last weigh-in on the line
     * @param periodDays the days the change covers: those along the line's segments
     * @param daysLogged the days that count in the sum: logged, not filled in later
     * @param days each day from {@code periodFrom} to the day before {@code periodTo}, with what it
     *     counted as; for a method that reads the weight trend, each day it looks back over
     * @param daysTitle how many of those days count, in words
     * @param fromWeighIns whether the weight change is read from the weigh-ins themselves, rather
     *     than from the weight trend
     * @param weighIns the weigh-ins the change is read from, oldest first: those on the line, or
     *     with no line yet, every weigh-in there is to draw
     * @param weighInsLeftOut weigh-ins left out as wrong: too far from the others to be a weight,
     *     or out of line with the ones either side
     * @param weighInsApart weigh-ins that are right as far as anyone can tell and not on the line:
     *     set apart from the others by a jump no body makes, or outside the days that were logged.
     *     The notes say which
     * @param segments the line the change is read along: one straight stretch for each run of
     *     weigh-ins, all with the same slope. Empty with no line, and for a method that reads the
     *     weight trend
     * @param weighInToCheck one of {@code weighIns} that sits well off the line through the others,
     *     which {@code next} asks the user to check; null with none
     * @param weightStart the weight at {@code periodFrom}, kg: on the line through the weigh-ins
     * @param weightEnd the weight at {@code periodTo}, kg
     * @param weightChange the change over the period's days, kg: along the segments, so with a jump
     *     between them it isn't the difference between the two ends
     * @param kcalPerKg what a kilo of body weight is worth
     * @param held whether what the days say was too far from the figure to be taken at its word, so
     *     it hardly counts
     * @param gap why there's no sum, in words; null when there is one
     * @param prior the starting figure, or null with none
     * @param priorFromProfile whether the starting figure is worked out from the profile rather than
     *     set by hand
     * @param bandLow the lower edge of the range expected around the starting figure
     * @param bandHigh its upper edge
     * @param trendOff whether the weight trend sits away from the weigh-ins used
     * @param history the figure day by day over the last four weeks, oldest first
     * @param lookBack the same day worked out looking back other numbers of days ({@code
     *     bmr.windowDays}), the user's own among them, fewest days first
     */
    public record BmrWorking(
            String method,
            String about,
            @Schema(nullable = true) StatsApi.BmrConfidence confidence,
            @Schema(nullable = true) String confidenceLabel,
            @Schema(nullable = true) LocalDate lastChecked,
            @Schema(nullable = true) Double plusMinus,
            @Schema(nullable = true) String flag,
            List<String> why,
            String next,
            List<String> notes,
            List<String> dayNotes,
            @Schema(nullable = true) String giveOrTakeNote,
            BmrEquation equation,
            @Schema(nullable = true) String weighInsNote,
            List<BmrScaleRow> scale,
            @Schema(nullable = true) String movedNote,
            @Schema(nullable = true) String historyTitle,
            @Schema(nullable = true) String historyNote,
            @Schema(nullable = true) LocalDate periodFrom,
            @Schema(nullable = true) LocalDate periodTo,
            @Schema(nullable = true) Integer periodDays,
            int daysLogged,
            List<BmrDay> days,
            @Schema(nullable = true) String daysTitle,
            boolean fromWeighIns,
            List<BmrWeighIn> weighIns,
            List<BmrWeighIn> weighInsLeftOut,
            List<BmrWeighIn> weighInsApart,
            List<BmrLineSegment> segments,
            @Schema(nullable = true) BmrWeighIn weighInToCheck,
            @Schema(nullable = true) Double weightStart,
            @Schema(nullable = true) Double weightEnd,
            @Schema(nullable = true) Double weightChange,
            int kcalPerKg,
            boolean held,
            @Schema(nullable = true) String gap,
            @Schema(nullable = true) Double prior,
            boolean priorFromProfile,
            @Schema(nullable = true) Double bandLow,
            @Schema(nullable = true) Double bandHigh,
            boolean trendOff,
            List<BmrHistoryDay> history,
            List<BmrLookBack> lookBack) {}

    /**
     * The one equation resting burn is solved from, with what the days put in each place, in whole
     * kcal a day: {@code eaten − (resting + active) = weightChange}, which the numbers here always
     * satisfy when all four are given. A term that can't be known yet is null, and the sheet draws
     * a question mark.
     *
     * @param heading what the numbers are an average of, such as "An average day, 3 to 30 June"
     * @param eaten eaten, the mean over the days that count; null with none
     * @param resting the number that makes the rest add up: resting burn over these days on their
     *     own, which isn't the day's resting burn; null when it can't be worked out
     * @param active active burn over the same days
     * @param weightChange the weight change, positive when weight rose
     * @param restingLabel what to call {@code resting} under its number, so it can't be taken for
     *     the day's resting burn: "resting, these 6 days alone"
     * @param known whether any term is known; with none there's nothing to draw
     * @param caption what resting is and how {@code resting} sits with the day's resting burn, a
     *     line or two
     * @param weightLine the weight change in kilos and how it becomes kcal a day, a line; null
     *     with no weight change
     */
    public record BmrEquation(
            String heading,
            @Schema(nullable = true) Double eaten,
            @Schema(nullable = true) Double resting,
            @Schema(nullable = true) Double active,
            @Schema(nullable = true) Double weightChange,
            String restingLabel,
            boolean known,
            String caption,
            @Schema(nullable = true) String weightLine) {}

    /**
     * One row of resting burn's scale: a value with how far out it may be.
     *
     * @param label what the row is, such as "Yesterday" or "These 6 days on their own"
     * @param plusMinus how far out it may be, kcal, to the nearest 10; null where that isn't worked
     *     out or can't be leaned on
     */
    public record BmrScaleRow(
            BmrScaleRole role,
            String label,
            double value,
            @Schema(nullable = true) Double plusMinus) {}

    /** What a row of resting burn's scale is. */
    public enum BmrScaleRole {
        /** The figure the day before. */
        BEFORE,
        /** What the days say on their own: the sum. */
        DAYS,
        /** The earlier method only: the sum as it counts, held to the expected range. */
        HELD,
        /** The earlier method only: the sum mixed with the starting figure. */
        MIXED,
        /** The day's figure. */
        FIGURE
    }

    /** One day behind resting burn's sum, with what it counted as. */
    public record BmrDay(LocalDate date, BmrDayKind kind) {}

    /** What a day counted as in resting burn's sum. */
    public enum BmrDayKind {
        /** Logged at the time: it counts. */
        LOGGED,
        /** Filled in later: an estimate, so it doesn't count. */
        FILLED_LATER,
        /** Not logged, among days that were: taken to be like them. */
        NOT_LOGGED,
        /** Left out: in a run of days not logged that's too long to stand in for, or across a jump. */
        LEFT_OUT,
        /** Still open, for a method that counts today. */
        OPEN
    }

    /**
     * One straight stretch of the line the weight change is read along.
     *
     * @param from its first weigh-in day
     * @param to its last
     * @param start the line on the first day, kg
     * @param end the line on the last day, kg
     */
    public record BmrLineSegment(LocalDate from, LocalDate to, double start, double end) {}

    /** A weigh-in resting burn's weight change is read from. */
    public record BmrWeighIn(LocalDate date, double kg) {}

    /**
     * Resting burn on one day, worked out looking back a given number of days: a full rerun of the
     * calculation with only {@code bmr.windowDays} changed.
     *
     * @param days how far back it looks
     * @param yours whether it's the user's own setting
     * @param sum what the days say on their own with that setting, or null when it can't be done
     * @param sumPlusMinus how far out that may be, kcal, to the nearest 10
     * @param estimate the day's resting burn with that setting
     * @param plusMinus how far out the figure may be, kcal, to the nearest 10
     * @param confidenceLabel how much the figure can be leaned on, such as "Early read"; null with no
     *     figure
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
     * @param plusMinus how far out it may be, kcal; null for a method that doesn't work it out, and on a
     *     day the figure was flagged
     * @param held whether what the days said that day was too far out to be taken at its word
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
     * @param source where the day's values came from, such as its provenance mix. On resting burn's
     *     sheet it's what the day is to the figure, in the sheet's own words: counts, filled in
     *     later, no food logged, left out, still open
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

    /**
     * A setting the figure used. Its value has no fixed type: a number, text or null.
     *
     * @param name the setting in plain words, as the coach and the suggestions name it; the key
     *     where it has no plain name
     */
    public record SettingUsed(String key, String name, Object value, String description) {}
}
