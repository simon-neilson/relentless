package app.relentless.sync.seams;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Stands in for entries until M4 provides them: nothing is written, and nothing is logged. Sync
 * checks {@link #available()} first, so the write methods are never reached. Delete this class when
 * M4's implementation of {@link DeviceEntryWriter} and {@link EntryReader} lands.
 */
@Component
class PendingEntries implements DeviceEntryWriter, EntryReader {

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public UUID saveDay(UUID userId, UUID changesetId, DeviceDay day, @Nullable UUID existingId) {
        throw unavailable();
    }

    @Override
    public UUID saveExercise(UUID userId, UUID changesetId, DeviceExercise exercise, @Nullable UUID existingId) {
        throw unavailable();
    }

    @Override
    public UUID saveMeasurement(
            UUID userId, UUID changesetId, DeviceMeasurement measurement, @Nullable UUID existingId) {
        throw unavailable();
    }

    @Override
    public void delete(UUID userId, UUID changesetId, EntryKind kind, UUID entryId) {
        throw unavailable();
    }

    @Override
    public List<LoggedMeasurement> loggedMeasurements(UUID userId, String measurementType, Instant from, Instant to) {
        return List.of();
    }

    @Override
    public OptionalDouble latestDeviceValue(UUID userId, String measurementType, Instant atOrBefore) {
        return OptionalDouble.empty();
    }

    @Override
    public LoggedDay loggedDay(UUID userId, LocalDate date) {
        return LoggedDay.NOTHING;
    }

    @Override
    public Optional<DeviceDay> deviceDay(UUID userId, LocalDate date) {
        return Optional.empty();
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException("Entries aren't available yet (M4)");
    }
}
