package app.relentless.sync.seams;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Overrides of device values (M4 owns overrides, FR-HIST-04). Sync never writes or removes one: it
 * only reads them to work out a day's effective values.
 */
public interface DeviceOverrides {

    /**
     * The override of a daily metric, if there is one.
     *
     * @param metric {@code steps} or {@code activeKcal}
     */
    Optional<DeviceOverride> find(UUID userId, LocalDate date, String metric);
}
