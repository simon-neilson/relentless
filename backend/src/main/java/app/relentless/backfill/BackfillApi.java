package app.relentless.backfill;

import app.relentless.logging.EntriesApi.FoodFields;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** API types for backfilled estimates (FR-BACK-08). Names are unique, as springdoc needs. */
public final class BackfillApi {

    private BackfillApi() {}

    /** @param gaps gaps a weight change bounds, newest first */
    public record BackfillGapsResponse(List<BackfillGap> gaps) {}

    /**
     * A run of days with no food logged (or too little), bounded by logged days and weigh-ins, and the
     * estimate for each day.
     *
     * @param from the first day of the gap
     * @param to the last day of the gap
     * @param weighIns weigh-ins the weight change was fitted to
     * @param weighInsFrom the first of them
     * @param weighInsTo the last of them
     * @param kgPerDay the fitted change in weight, kg a day
     * @param weightBalance the daily balance the weight change alone implies, kcal (negative is a deficit)
     * @param recentBalance the smoothed balance before the gap, kcal a day
     * @param trustPercent the weight change's share of the balance; the rest is the recent average
     * @param balance the daily balance used, kcal
     * @param capped the balance was capped at {@code backfill.maxDailyBalance}
     * @param bmr Estimated BMR used, kcal
     * @param macroDays logged days the macro split came from; 0 for the standard split
     * @param estimatedKcal food estimated across the gap
     */
    public record BackfillGap(
            LocalDate from,
            LocalDate to,
            int weighIns,
            LocalDate weighInsFrom,
            LocalDate weighInsTo,
            BigDecimal kgPerDay,
            int weightBalance,
            @Schema(nullable = true) Integer recentBalance,
            int trustPercent,
            int balance,
            boolean capped,
            int bmr,
            int macroDays,
            int estimatedKcal,
            List<BackfillDay> days) {}

    /** Where a backfilled day's activity figure came from. */
    public enum BackfillActivityBasis {
        /** Recorded that day: the watch, a gym session or a logged activity. */
        RECORDED,
        /** Nothing recorded, so the usual day before the gap. */
        TYPICAL,
        /** Nothing recorded and nothing usual to go by. */
        NONE
    }

    /**
     * One day of a gap.
     *
     * @param loggedKcal food already logged that day
     * @param activeKcal the activity counted in the burn
     * @param burn Estimated BMR + activity
     * @param targetKcal what the weight change says was eaten
     * @param food the food estimate that will be saved, or null when what's logged covers it
     * @param activity the usual activity that will be saved, or null
     * @param working how the food estimate was worked out; saved as the entry's assumptions
     * @param activityWorking how the activity estimate was worked out
     */
    public record BackfillDay(
            LocalDate date,
            int loggedKcal,
            int activeKcal,
            BackfillActivityBasis activityBasis,
            int burn,
            int targetKcal,
            @Schema(nullable = true) FoodFields food,
            @Schema(nullable = true) BackfillActivity activity,
            List<String> working,
            List<String> activityWorking) {}

    /** A backfilled activity for a day with none recorded. */
    public record BackfillActivity(@Schema(nullable = true) Integer steps, BigDecimal activeKcal) {}

    /** Saves the estimate for a gap, as listed by {@code GET /backfill/gaps}. */
    public record BackfillRequest(
            @NotNull LocalDate from, @NotNull LocalDate to) {}
}
