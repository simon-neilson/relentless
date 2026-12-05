package app.relentless.sync;

import app.relentless.metrics.MetricStateService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The {@code get_sync_status()} tool Claude can call (SPEC §6.4): when each device data type last
 * arrived, so the coach can tell missing data from no activity, and each key metric's state (FR-MET-08).
 *
 * <p>{@link SyncAiTools} registers it with the AI core's registry. Only types Claude may see (the
 * data-type registry's {@code claudeSees}) are listed, and only as when they arrived and how many:
 * never values.
 */
@Component
public class GetSyncStatusTool {

    public static final String NAME = "get_sync_status";

    public static final String DESCRIPTION = "When each type of watch and phone health data (from Health Connect)"
            + " last arrived, and whether it is arriving as usual. Use it before concluding that a day had no"
            + " steps, sleep, exercise or readings: a type that is stale, has an error or is off means the"
            + " data is missing, not that nothing happened. A stale type the user ignored is a device they"
            + " aren't using for now: don't nag about it. It also gives the state of each key metric and"
            + " each metric a goal measures (coming_in, late, no_source or ignored) with its cause: use only"
            + " metrics coming in or late, treat a late one as missing since its last day (never zero), and"
            + " don't bring up one with no source unless asked, then say it isn't coming in and how to"
            + " connect it. Takes no input.";

    /** No input. */
    public static final String INPUT_SCHEMA = "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}";

    private final SyncStatusService status;
    private final ObjectProvider<MetricStateService> metricStates;

    GetSyncStatusTool(SyncStatusService status, ObjectProvider<MetricStateService> metricStates) {
        this.status = status;
        this.metricStates = metricStates;
    }

    /** Runs the tool for a user, in a transaction of its own bound to them. */
    public Result call(UUID userId) {
        SyncApi.SyncStatus current = status.status(userId);
        List<TypeLine> lines = current.types().stream()
                .filter(SyncApi.TypeStatus::claudeSees)
                .filter(SyncApi.TypeStatus::importable)
                .map(type -> new TypeLine(
                        type.key(),
                        type.health().name().toLowerCase(Locale.ROOT),
                        type.lastArrivedAt(),
                        type.lastSyncedAt(),
                        type.countLast7Days(),
                        type.ignored()))
                .toList();
        List<MetricLine> metrics = metricStates.getObject().keyMetrics(userId).states().stream()
                .map(m -> new MetricLine(
                        m.metric(),
                        m.label(),
                        m.state().name().toLowerCase(Locale.ROOT),
                        m.cause() == null ? null : m.cause().name().toLowerCase(Locale.ROOT),
                        m.lastOn(),
                        m.notTracked()))
                .toList();
        return new Result(current.lastSyncedAt(), lines, metrics);
    }

    /**
     * The tool result.
     *
     * @param lastSyncedAt the latest successful sync of any type; null if Health Connect was never
     *     synced
     */
    public record Result(@Nullable Instant lastSyncedAt, List<TypeLine> types, List<MetricLine> metrics) {}

    /**
     * A metric's state (FR-MET-02, FR-MET-08): never its values.
     *
     * @param state coming_in, late, no_source or ignored
     * @param cause why it's late or has no source, such as stopped, not_allowed or never; null when
     *     it's coming in
     * @param lastOn the newest day with data; null for none
     * @param notTracked the person said they don't track it
     */
    public record MetricLine(
            String metric,
            String label,
            String state,
            @Nullable String cause,
            @Nullable LocalDate lastOn,
            boolean notTracked) {}

    /**
     * @param status off, ok, waiting (not shared by any app yet), no_data, stale or error
     * @param lastArrivedAt when the newest record ended
     * @param recordsLast7Days records, or days for daily totals and heart rate, from the last week
     * @param ignoredByUser the type is stale and the user said to stop warning about it, for example
     *     a watch they aren't wearing; the data is still missing, not zero
     */
    public record TypeLine(
            String type,
            String status,
            @Nullable Instant lastArrivedAt,
            @Nullable Instant lastSyncedAt,
            long recordsLast7Days,
            boolean ignoredByUser) {}
}
