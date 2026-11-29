package app.relentless.sync;

import app.relentless.sync.seams.DeviceDay;
import app.relentless.sync.seams.DeviceEntryWriter;
import app.relentless.sync.seams.DeviceExercise;
import app.relentless.sync.seams.DeviceMeasurement;
import app.relentless.sync.seams.EntryKind;
import app.relentless.sync.seams.EntryReader;
import app.relentless.sync.seams.LoggedDay;
import app.relentless.sync.seams.LoggedMeasurement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Entries in memory, standing in for M4's in tests, so sync's dedupe and overlap rules run end to
 * end. Replace with the real entries when M4 lands. Keyed by user, so tests don't see each other's.
 */
@Primary
@Component
public class FakeDeviceEntries implements DeviceEntryWriter, EntryReader {

    private volatile boolean available = true;
    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();
    private final List<UUID> changesetsUsed = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** An entry: a device one, or one logged by hand. */
    public record Entry(
            UUID id,
            UUID userId,
            EntryKind kind,
            boolean device,
            @Nullable LocalDate date,
            @Nullable Instant at,
            @Nullable String measurementType,
            @Nullable Double value,
            @Nullable Double value2,
            @Nullable DeviceDay day,
            @Nullable DeviceExercise exercise,
            @Nullable Integer loggedSteps,
            @Nullable Double loggedActiveKcal) {}

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public UUID logMeasurementByHand(
            UUID userId, String measurementType, Instant at, double value, @Nullable Double value2) {
        UUID id = UUID.randomUUID();
        entries.put(
                id,
                new Entry(
                        id,
                        userId,
                        EntryKind.MEASUREMENT,
                        false,
                        null,
                        at,
                        measurementType,
                        value,
                        value2,
                        null,
                        null,
                        null,
                        null));
        return id;
    }

    public void logActivityByHand(UUID userId, LocalDate date, @Nullable Integer steps, @Nullable Double activeKcal) {
        UUID id = UUID.randomUUID();
        entries.put(
                id,
                new Entry(
                        id,
                        userId,
                        EntryKind.ACTIVITY,
                        false,
                        date,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        steps,
                        activeKcal));
    }

    public List<Entry> of(UUID userId) {
        return entries.values().stream()
                .filter(e -> e.userId().equals(userId))
                .sorted(Comparator.comparing(e -> e.id().toString()))
                .toList();
    }

    public Optional<Entry> get(UUID id) {
        return Optional.ofNullable(entries.get(id));
    }

    public List<UUID> changesetsUsed() {
        return changesetsUsed;
    }

    @Override
    public boolean available() {
        return available;
    }

    @Override
    public UUID saveDay(UUID userId, UUID changesetId, DeviceDay day, @Nullable UUID existingId) {
        UUID id = existingId == null ? UUID.randomUUID() : existingId;
        changesetsUsed.add(changesetId);
        entries.put(
                id,
                new Entry(
                        id,
                        userId,
                        EntryKind.ACTIVITY,
                        true,
                        day.date(),
                        null,
                        null,
                        null,
                        null,
                        day,
                        null,
                        null,
                        null));
        return id;
    }

    @Override
    public UUID saveExercise(UUID userId, UUID changesetId, DeviceExercise exercise, @Nullable UUID existingId) {
        UUID id = existingId == null ? UUID.randomUUID() : existingId;
        changesetsUsed.add(changesetId);
        entries.put(
                id,
                new Entry(
                        id,
                        userId,
                        EntryKind.ACTIVITY,
                        true,
                        null,
                        exercise.startAt(),
                        null,
                        null,
                        null,
                        null,
                        exercise,
                        null,
                        null));
        return id;
    }

    @Override
    public UUID saveMeasurement(UUID userId, UUID changesetId, DeviceMeasurement m, @Nullable UUID existingId) {
        UUID id = existingId == null ? UUID.randomUUID() : existingId;
        changesetsUsed.add(changesetId);
        entries.put(
                id,
                new Entry(
                        id,
                        userId,
                        EntryKind.MEASUREMENT,
                        true,
                        null,
                        m.at(),
                        m.measurementType(),
                        m.value(),
                        m.value2(),
                        null,
                        null,
                        null,
                        null));
        return id;
    }

    @Override
    public void delete(UUID userId, UUID changesetId, EntryKind kind, UUID entryId) {
        Entry entry = entries.get(entryId);
        if (entry == null || !entry.userId().equals(userId) || entry.kind() != kind || !entry.device()) {
            throw new IllegalStateException("Sync deleted an entry it doesn't own");
        }
        entries.remove(entryId);
    }

    @Override
    public List<LoggedMeasurement> loggedMeasurements(UUID userId, String measurementType, Instant from, Instant to) {
        return of(userId).stream()
                .filter(e -> !e.device() && e.kind() == EntryKind.MEASUREMENT)
                .filter(e -> measurementType.equals(e.measurementType()))
                .filter(e -> !e.at().isBefore(from) && !e.at().isAfter(to))
                .map(e -> new LoggedMeasurement(e.id(), e.at(), e.value(), e.value2()))
                .toList();
    }

    @Override
    public OptionalDouble latestDeviceValue(UUID userId, String measurementType, Instant atOrBefore) {
        return of(userId).stream()
                .filter(e -> e.device() && measurementType.equals(e.measurementType()))
                .filter(e -> !e.at().isAfter(atOrBefore))
                .max(Comparator.comparing(Entry::at))
                .map(e -> OptionalDouble.of(e.value()))
                .orElse(OptionalDouble.empty());
    }

    @Override
    public LoggedDay loggedDay(UUID userId, LocalDate date) {
        List<Entry> logged = new ArrayList<>(of(userId).stream()
                .filter(e -> !e.device() && e.kind() == EntryKind.ACTIVITY && date.equals(e.date()))
                .toList());
        Integer steps = logged.stream()
                .map(Entry::loggedSteps)
                .filter(java.util.Objects::nonNull)
                .reduce(Integer::sum)
                .orElse(null);
        Double kcal = logged.stream()
                .map(Entry::loggedActiveKcal)
                .filter(java.util.Objects::nonNull)
                .reduce(Double::sum)
                .orElse(null);
        return new LoggedDay(steps, kcal);
    }

    @Override
    public Optional<DeviceDay> deviceDay(UUID userId, LocalDate date) {
        return of(userId).stream()
                .filter(e -> e.device() && e.day() != null && e.day().date().equals(date))
                .map(Entry::day)
                .findFirst();
    }
}
