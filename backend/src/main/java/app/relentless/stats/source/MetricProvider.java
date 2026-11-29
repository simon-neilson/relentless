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
}
