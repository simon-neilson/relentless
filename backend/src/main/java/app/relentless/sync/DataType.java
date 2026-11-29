package app.relentless.sync;

import org.jspecify.annotations.Nullable;

/**
 * One entry of the Health Connect data-type registry ({@code sync/health-connect-types.yml}).
 *
 * @param key the name used in the API and in {@code health_sync_state}
 * @param record Health Connect's record type, such as {@code StepsRecord}
 * @param measurementType for measurements, the measurement type's key
 * @param retentionDays how long records are kept; null keeps them
 * @param staleAfterHours warn when the type hasn't arrived for this long; null never warns
 * @param mergeTolerance for measurements, how close a reading logged by hand must be to merge with a
 *     device reading; null never merges
 */
public record DataType(
        String key,
        String record,
        StoredAs storedAs,
        Aggregation aggregation,
        DefaultState defaultState,
        boolean claudeSees,
        @Nullable Integer retentionDays,
        @Nullable Integer staleAfterHours,
        @Nullable String unit,
        @Nullable String measurementType,
        @Nullable Double mergeTolerance) {

    /** Whether the type can be switched on at all. */
    public boolean importable() {
        return storedAs != StoredAs.NOT_IMPORTED;
    }

    public boolean enabledByDefault() {
        return importable() && defaultState != DefaultState.DISABLED;
    }

    /** Whether it becomes an entry, written through the logging feature, rather than a row of its own. */
    public boolean becomesEntry() {
        return storedAs == StoredAs.DAILY_ACTIVITY || storedAs == StoredAs.EXERCISE || storedAs == StoredAs.MEASUREMENT;
    }
}
