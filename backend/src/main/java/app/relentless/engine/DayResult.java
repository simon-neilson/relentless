package app.relentless.engine;

import java.time.LocalDate;

/**
 * Everything the energy model works out for one day (SPEC §5.2–5.4).
 *
 * @param intakeKcal the day's intake, or null when no food is logged and the person didn't close the
 *     day by hand
 * @param activeKcal the active kcal from the chosen source, or null
 * @param weighIn the day's weigh-in (the first), or null
 * @param trendWeight trend weight, or null before the first weigh-in
 * @param out B(d) + active(d), or null with no Estimated BMR
 * @param balance intake − out (negative is a deficit), or null; partial while the day is open
 * @param balanceSmoothed the mean balance of complete days over {@code energy.smoothingDays}, or null
 * @param smoothedDays how many complete days went into {@code balanceSmoothed}
 */
public record DayResult(
        LocalDate date,
        DayStatus status,
        Double intakeKcal,
        Double activeKcal,
        Double weighIn,
        Double trendWeight,
        BmrPoint bmr,
        Double out,
        Double balance,
        Double balanceSmoothed,
        int smoothedDays) {

    /** Whether the day's figures may still change because it's still being logged. */
    public boolean partial() {
        return status == DayStatus.OPEN;
    }
}
