package app.relentless.logging;

import app.relentless.logging.EntriesApi.Entry;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Reads entries as the app shows them, auditing every read of a sensitive measurement. For {@link
 * EntryService}, inside its transaction bound to the user.
 */
@Component
class EntryReads {

    private final FoodEntryRepository foods;
    private final ActivityEntryRepository activities;
    private final MeasurementRepository measurements;
    private final MeasurementTypeRepository typeRepository;
    private final EntryContexts contexts;
    private final EntryStore store;
    private final EntryViews views;
    private final AuditService audit;

    EntryReads(
            FoodEntryRepository foods,
            ActivityEntryRepository activities,
            MeasurementRepository measurements,
            MeasurementTypeRepository typeRepository,
            EntryContexts contexts,
            EntryStore store,
            EntryViews views,
            AuditService audit) {
        this.foods = foods;
        this.activities = activities;
        this.measurements = measurements;
        this.typeRepository = typeRepository;
        this.contexts = contexts;
        this.store = store;
        this.views = views;
        this.audit = audit;
    }

    /** One entry, for callers bound to the user. */
    Entry get(UUID userId, UUID entryId) {
        EntryContext context = contexts.of(userId);
        return views.view(
                context, store.current(userId, store.load(userId, entryId).id()), new boolean[1]);
    }

    /** Entries dated in a range, in time order, for callers bound to the user. */
    List<Entry> entries(UUID userId, LocalDate from, LocalDate to, Set<EntryKind> kinds, boolean includeDeleted) {
        EntryContext context = contexts.of(userId);
        Set<EntryKind> wanted = kinds == null || kinds.isEmpty() ? EnumSet.allOf(EntryKind.class) : kinds;
        List<EntryStore.Stored> found = new ArrayList<>();
        if (wanted.contains(EntryKind.FOOD)) {
            foods.findInRange(userId, from, to, includeDeleted).forEach(e -> found.add(store.stored(e)));
        }
        if (wanted.contains(EntryKind.ACTIVITY)) {
            activities.findInRange(userId, from, to, includeDeleted).forEach(e -> found.add(store.stored(e)));
        }
        if (wanted.contains(EntryKind.MEASUREMENT)) {
            measurements.findInRange(userId, from, to, includeDeleted).forEach(e -> found.add(store.stored(e)));
        }
        boolean[] sensitiveRead = new boolean[1];
        List<Entry> entries = found.stream()
                .map(s -> views.view(context, s, sensitiveRead))
                .sorted(Comparator.comparing(Entry::occurredOn)
                        .thenComparing(Entry::time, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Entry::createdAt))
                .toList();
        if (sensitiveRead[0]) {
            audit.record(userId, AuditActor.USER, AuditAction.SENSITIVE_MEASUREMENT_READ, "measurement", null);
        }
        return entries;
    }

    /**
     * The live measurements of one type dated in a range, in time order, for callers bound to the
     * user. As {@link #entries} with only that type, but it reads only that type's rows: a watch
     * can send other measurements by the thousand, and every row read is paid for in database
     * transfer.
     */
    List<Entry> measurements(UUID userId, String typeKey, LocalDate from, LocalDate to) {
        Optional<MeasurementType> type = typeRepository.findByUserIdAndKey(userId, typeKey);
        if (type.isEmpty()) {
            return List.of();
        }
        EntryContext context = contexts.of(userId);
        boolean[] sensitiveRead = new boolean[1];
        List<Entry> entries = measurements.findOfTypeInRange(userId, type.get().getId(), from, to).stream()
                .map(e -> views.view(context, store.stored(e), sensitiveRead))
                .sorted(Comparator.comparing(Entry::occurredOn)
                        .thenComparing(Entry::time, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Entry::createdAt))
                .toList();
        if (sensitiveRead[0]) {
            audit.record(userId, AuditActor.USER, AuditAction.SENSITIVE_MEASUREMENT_READ, "measurement", null);
        }
        return entries;
    }

    /**
     * The one-number measurements the user logged themselves at least {@code minTimes} times in a
     * range, most often first, each with its latest entry (for a quick-entry chip). Sensitive and
     * archived types are left out. For callers bound to the user.
     */
    List<RegularMeasurement> regularMeasurements(UUID userId, LocalDate from, LocalDate to, int minTimes) {
        List<EntrySource> byUser = EnumSet.allOf(EntrySource.class).stream()
                .filter(EntrySource::isLoggedByUser)
                .toList();
        List<RegularMeasurement> regular = new ArrayList<>();
        for (Object[] row : measurements.countByTypeInRange(userId, from, to, byUser)) {
            int times = ((Number) row[1]).intValue();
            if (times < minTimes) {
                continue;
            }
            typeRepository
                    .findById((UUID) row[0])
                    .filter(type -> type.getValueKind() == ValueKind.NUMBER)
                    .filter(type -> !type.isSensitive() && type.getArchivedAt() == null)
                    .flatMap(type -> measurements(userId, type.getKey(), from, to).stream()
                            .reduce((first, second) -> second))
                    .ifPresent(latest -> regular.add(new RegularMeasurement(latest, times)));
        }
        regular.sort(Comparator.comparingInt(RegularMeasurement::times).reversed());
        return regular;
    }

    /**
     * Gives an activity entry its session type, as Train does with its session's (FR-TRN-39). Null
     * leaves it to be found from the entry's word. For callers bound to the user.
     */
    void setSessionType(UUID userId, UUID entryId, UUID sessionTypeId) {
        // Loaded and set, so a later save of the same entry keeps it.
        activities.findByUserIdAndIdIn(userId, List.of(entryId)).forEach(e -> e.sessionTypeId(sessionTypeId));
    }
}
