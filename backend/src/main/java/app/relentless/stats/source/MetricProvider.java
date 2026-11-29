package app.relentless.stats.source;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A source of daily metrics owned by another feature, such as heart rate and sleep (M5) or training
 * volume (M7). Any number may be registered as Spring beans; the stats service asks each in turn.
 *
 * <p>Implementations run inside the caller's transaction, which is already bound to the user.
 */
// INTEGRATION(M5): provide heart.min|avg|max and sleep.duration|sleep.<stage> from hr_daily and sleep_session.
// INTEGRATION(M7): provide training.volume[.<template>|.<exercise>] and training.e1rm.<exercise>.
public interface MetricProvider {

    /** Whether this provider supplies the metric, such as {@code heart.avg}. */
    boolean supports(String metric);

    MetricInfo info(String metric);

    /** One value per date that has one, in date order. */
    List<DailyValue> daily(UUID userId, String metric, LocalDate from, LocalDate to);
}
