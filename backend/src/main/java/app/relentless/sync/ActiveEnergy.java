package app.relentless.sync;

import app.relentless.sync.seams.ActiveKcalMethod;
import java.time.Duration;
import java.util.OptionalDouble;
import org.jspecify.annotations.Nullable;

/**
 * Works out device active calories (FR-DEV-06). Samsung Health shares total calories with Health
 * Connect but not active calories (M2 probe), so where no app shares active-calorie records, active
 * is total minus basal: the basal metabolic rate record in force, or else the engine's Estimated
 * BMR. Total calories include basal, so for part of a day only that part's share of basal comes off.
 */
public final class ActiveEnergy {

    private static final double SECONDS_PER_DAY = Duration.ofDays(1).toSeconds();

    private ActiveEnergy() {}

    /**
     * @param fromRecords active calories from active-calorie records, or null if none
     * @param totalKcal total calories over the period, or null if none
     * @param bmrRecord kcal a day from the basal metabolic rate record in force
     * @param estimatedBmr kcal a day from the engine's estimate
     * @param period how much of a day the totals cover: a whole day, the day so far, or a session
     */
    public static Result work(
            @Nullable Double fromRecords,
            @Nullable Double totalKcal,
            OptionalDouble bmrRecord,
            OptionalDouble estimatedBmr,
            Duration period) {
        if (fromRecords != null) {
            return new Result(round(fromRecords), ActiveKcalMethod.RECORDS);
        }
        if (totalKcal == null) {
            return new Result(null, ActiveKcalMethod.UNKNOWN);
        }
        double share = Math.max(0, Math.min(period.toSeconds(), SECONDS_PER_DAY)) / SECONDS_PER_DAY;
        if (bmrRecord.isPresent()) {
            return new Result(
                    round(Math.max(0, totalKcal - bmrRecord.getAsDouble() * share)),
                    ActiveKcalMethod.TOTAL_MINUS_BMR_RECORD);
        }
        if (estimatedBmr.isPresent()) {
            return new Result(
                    round(Math.max(0, totalKcal - estimatedBmr.getAsDouble() * share)),
                    ActiveKcalMethod.TOTAL_MINUS_ESTIMATED_BMR);
        }
        return new Result(null, ActiveKcalMethod.UNKNOWN);
    }

    private static double round(double kcal) {
        return Math.round(kcal * 10) / 10.0;
    }

    /** @param kcal null when it can't be worked out */
    public record Result(@Nullable Double kcal, ActiveKcalMethod method) {}
}
