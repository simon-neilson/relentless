package app.relentless.engine;

import java.time.LocalDate;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.TreeSet;

/**
 * What an Estimated BMR method reads.
 *
 * @param days each date's inputs; a date that isn't here is unlogged
 * @param trend trend weight by date, from the first weigh-in on
 * @param weighIns the dates with a weigh-in
 * @param trendRestarts the dates the trend starts again from fresh readings, because the
 *     measurement's definition changed (FR-MEAS-05), the readings came after a long gap or they sat
 *     well away from an old trend (§5.2): a change in trend across one isn't a change in weight
 * @param from the first date to estimate; smoothing starts here
 * @param to the last date to estimate
 */
public record BmrInputs(
        NavigableMap<LocalDate, DayInput> days,
        NavigableMap<LocalDate, Double> trend,
        NavigableSet<LocalDate> weighIns,
        NavigableSet<LocalDate> trendRestarts,
        BodyProfile profile,
        LocalDate from,
        LocalDate to) {

    public BmrInputs {
        trendRestarts = trendRestarts == null ? new TreeSet<>() : trendRestarts;
    }

    /** Inputs where the measurement's definition never changed. */
    public BmrInputs(
            NavigableMap<LocalDate, DayInput> days,
            NavigableMap<LocalDate, Double> trend,
            NavigableSet<LocalDate> weighIns,
            BodyProfile profile,
            LocalDate from,
            LocalDate to) {
        this(days, trend, weighIns, new TreeSet<>(), profile, from, to);
    }

    public DayInput day(LocalDate date) {
        DayInput day = days.get(date);
        return day == null ? DayInput.unlogged(date) : day;
    }

    /**
     * The weight the prior uses on {@code date}: the trend that day, or before the first weigh-in the
     * first trend there is.
     */
    public Double priorWeight(LocalDate date) {
        Double onDay = trend.get(date);
        if (onDay != null || trend.isEmpty()) {
            return onDay;
        }
        return date.isBefore(trend.firstKey()) ? trend.firstEntry().getValue() : null;
    }
}
