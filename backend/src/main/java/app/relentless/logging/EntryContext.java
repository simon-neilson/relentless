package app.relentless.logging;

import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What every change to entries, and every view of them, needs to know about the user ({@link EntryContexts}). */
final class EntryContext {
    private final UUID userId;
    private final ZoneId zone;
    private final int cutoffHour;
    private final Map<UUID, MeasurementType> typesById = new HashMap<>();
    private Set<UUID> excluded;
    private SessionRegistry sessions;
    private final Clock clock;
    private final OverrideRepository overrideRepository;
    private final MeasurementTypeRepository typeRepository;
    private final SessionRegistryService sessionTypes;

    EntryContext(
            UUID userId,
            ZoneId zone,
            int cutoffHour,
            Clock clock,
            OverrideRepository overrideRepository,
            MeasurementTypeRepository typeRepository,
            SessionRegistryService sessionTypes) {
        this.userId = userId;
        this.zone = zone;
        this.cutoffHour = cutoffHour;
        this.clock = clock;
        this.overrideRepository = overrideRepository;
        this.typeRepository = typeRepository;
        this.sessionTypes = sessionTypes;
    }

    UUID userId() {
        return userId;
    }

    ZoneId zone() {
        return zone;
    }

    int cutoffHour() {
        return cutoffHour;
    }

    LocalDate today() {
        return DayClock.currentDay(clock.instant(), zone, cutoffHour);
    }

    LocalTime localNow() {
        return clock.instant().atZone(zone).toLocalTime();
    }

    SessionRegistry sessions() {
        if (sessions == null) {
            sessions = sessionTypes.registry(userId);
        }
        return sessions;
    }

    boolean excluded(UUID entryId) {
        if (excluded == null) {
            excluded = overrideRepository.excludedEntryIds(userId);
        }
        return excluded.contains(entryId);
    }

    MeasurementType type(UUID typeId) {
        return typesById.computeIfAbsent(
                typeId, id -> typeRepository.findByIdAndUserId(id, userId).orElseThrow());
    }
}
