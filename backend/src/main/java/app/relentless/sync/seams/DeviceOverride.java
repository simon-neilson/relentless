package app.relentless.sync.seams;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A manual value that replaces, tops up or excludes a device value (FR-HIST-04).
 *
 * @param value the replacement, or the amount to add; null to exclude
 * @param targetRecordId the entry it applies to, for an override of one reading
 */
public record DeviceOverride(
        Mode mode, @Nullable Double value, @Nullable UUID targetRecordId) {

    public enum Mode {
        REPLACE,
        ADD,
        EXCLUDE
    }
}
