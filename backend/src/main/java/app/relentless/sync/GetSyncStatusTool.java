package app.relentless.sync;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The {@code get_sync_status()} tool Claude can call (SPEC §6.4): when each device data type last
 * arrived, so the coach can tell missing data from no activity.
 *
 * <p>This is the contract and the service behind it. The tool registry (M4's {@code ai} core)
 * registers it with {@link #NAME}, {@link #DESCRIPTION} and {@link #INPUT_SCHEMA}, and serialises
 * what {@link #call} returns as the tool result. Only types Claude may see (the registry's {@code
 * claudeSees}) are listed, and only as when they arrived and how many: never values.
 */
// INTEGRATION(M4): register this with the ai tool registry as a read tool (NAME, DESCRIPTION,
// INPUT_SCHEMA; the result of call(userId) serialised as the tool result).
@Component
public class GetSyncStatusTool {

    public static final String NAME = "get_sync_status";

    public static final String DESCRIPTION = "When each type of watch and phone health data (from Health Connect)"
            + " last arrived, and whether it is arriving as usual. Use it before concluding that a day had no"
            + " steps, sleep, exercise or readings: a type that is stale, has an error or is off means the"
            + " data is missing, not that nothing happened. Takes no input.";

    /** No input. */
    public static final String INPUT_SCHEMA = "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}";

    private final SyncStatusService status;

    GetSyncStatusTool(SyncStatusService status) {
        this.status = status;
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
                        type.countLast7Days()))
                .toList();
        return new Result(current.lastSyncedAt(), lines);
    }

    /**
     * The tool result.
     *
     * @param lastSyncedAt the latest successful sync of any type; null if Health Connect was never
     *     synced
     */
    public record Result(@Nullable Instant lastSyncedAt, List<TypeLine> types) {}

    /**
     * @param status off, ok, waiting (not shared by any app yet), no_data, stale or error
     * @param lastArrivedAt when the newest record ended
     * @param recordsLast7Days records, or days for daily totals and heart rate, from the last week
     */
    public record TypeLine(
            String type,
            String status,
            @Nullable Instant lastArrivedAt,
            @Nullable Instant lastSyncedAt,
            long recordsLast7Days) {}
}
