package app.relentless.logging;

import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * What days are made of, read in the database rather than as whole entries: which days have
 * anything logged, activities' figures, the first day of use and today (SPEC §5.1). For {@link
 * EntryService}, inside its transaction bound to the user.
 */
@Component
class EntryDays {

    private final FoodEntryRepository foods;
    private final ActivityEntryRepository activities;
    private final MeasurementRepository measurements;
    private final SessionRegistryService sessionTypes;
    private final EntryContexts contexts;
    private final Clock clock;

    EntryDays(
            FoodEntryRepository foods,
            ActivityEntryRepository activities,
            MeasurementRepository measurements,
            SessionRegistryService sessionTypes,
            EntryContexts contexts,
            Clock clock) {
        this.foods = foods;
        this.activities = activities;
        this.measurements = measurements;
        this.sessionTypes = sessionTypes;
        this.contexts = contexts;
        this.clock = clock;
    }

    /**
     * Each day in a range with live food or activity, as counts read in the database rather than the
     * entries themselves, for callers bound to the user. Days with neither are left out.
     */
    Map<LocalDate, EntryService.DayLog> dayLogs(UUID userId, LocalDate from, LocalDate to) {
        Map<LocalDate, EntryService.DayLog> logs = new HashMap<>();
        for (Object[] row : foods.countsByDay(userId, from, to, Provenance.RECONSTRUCTED)) {
            long count = ((Number) row[1]).longValue();
            long reconstructed = row[2] == null ? 0 : ((Number) row[2]).longValue();
            logs.put((LocalDate) row[0], new EntryService.DayLog(count > 0, count > 0 && reconstructed == count));
        }
        for (LocalDate day : activities.daysWithEntries(userId, from, to)) {
            logs.putIfAbsent(day, new EntryService.DayLog(true, false));
        }
        return logs;
    }

    /**
     * {@link EntryService.ActivityFigures} for each live activity in a range, for callers bound to the user. As
     * the day shows them: a session whose type burns no energy has no active calories.
     */
    List<EntryService.ActivityFigures> activityFigures(UUID userId, LocalDate from, LocalDate to) {
        List<Object[]> rows = activities.figuresInRange(userId, from, to);
        if (rows.isEmpty()) {
            return List.of();
        }
        SessionRegistry registry = sessionTypes.registry(userId);
        return rows.stream()
                .map(row -> {
                    EntrySource source = (EntrySource) row[2];
                    String type = (String) row[6];
                    boolean burns = EntryService.DEVICE_DAY.equals(type)
                            || registry.resolve((UUID) row[5], type, source.isDevice(), source == EntrySource.WORKOUT)
                                    .map(SessionRegistry.Type::burns)
                                    .orElse(true);
                    return new EntryService.ActivityFigures(
                            (UUID) row[0],
                            (LocalDate) row[1],
                            source,
                            (Integer) row[3],
                            burns ? (BigDecimal) row[4] : null);
                })
                .toList();
    }

    /** {@link EntryService#firstUseDay}. */
    Optional<LocalDate> firstUseDay(UUID userId) {
        Optional<Instant> first = Stream.of(
                        foods.firstCreatedAt(userId),
                        activities.firstCreatedAt(userId),
                        measurements.firstCreatedAt(userId))
                .filter(Objects::nonNull)
                .min(Comparator.naturalOrder());
        if (first.isEmpty()) {
            return Optional.empty();
        }
        EntryContext context = contexts.of(userId);
        return Optional.of(DayClock.currentDay(first.get(), context.zone(), context.cutoffHour()));
    }

    /** The day an entry made now belongs to, allowing for the cut-off hour (SPEC §5.1). */
    LocalDate currentDay(UUID userId) {
        EntryContext context = contexts.of(userId);
        return DayClock.currentDay(clock.instant(), context.zone(), context.cutoffHour());
    }
}
