package app.relentless.stats.source;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A source of daily metrics owned by another feature: heart rate and sleep ({@code
 * sync.DeviceMetrics}) and training volume and estimated one-rep maxes ({@code
 * training.TrainingMetrics}). The stats service asks each in turn.
 *
 * <p>Implementations run inside the caller's transaction, which is already bound to the user.
 */
public interface MetricProvider {

    /** Whether this provider supplies the metric, such as {@code heart.avg}. */
    boolean supports(String metric);

    MetricInfo info(String metric);

    /** One value per date that has one, in date order. */
    List<DailyValue> daily(UUID userId, String metric, LocalDate from, LocalDate to);

    /**
     * Whether the metric's values stop at the last day its figures are complete for, such as money
     * judged only to the day every bank account is covered (FR-MON-09). Days after its last value
     * are then unknown, never nothing, though the metric adds up.
     */
    default boolean stopsWhereComplete(String metric) {
        return false;
    }

    /**
     * Whether a day's value is one whole reading, final once it arrives, such as a night's sleep
     * (FR-GOAL-04). A day with its value is then closed for a daily goal, even today.
     */
    default boolean wholeOnArrival(String metric) {
        return false;
    }
}
