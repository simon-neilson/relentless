package app.relentless.logging;

import app.relentless.sessions.SessionRegistryService;
import app.relentless.settings.SettingsService;
import app.relentless.user.AppUserRepository;
import java.time.Clock;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Builds the {@link EntryContext} for a user: their time zone and day cut-off. */
@Component
class EntryContexts {

    private final AppUserRepository users;
    private final SettingsService settings;
    private final OverrideRepository overrideRepository;
    private final MeasurementTypeRepository typeRepository;
    private final SessionRegistryService sessionTypes;
    private final Clock clock;

    EntryContexts(
            AppUserRepository users,
            SettingsService settings,
            OverrideRepository overrideRepository,
            MeasurementTypeRepository typeRepository,
            SessionRegistryService sessionTypes,
            Clock clock) {
        this.users = users;
        this.settings = settings;
        this.overrideRepository = overrideRepository;
        this.typeRepository = typeRepository;
        this.sessionTypes = sessionTypes;
        this.clock = clock;
    }

    EntryContext of(UUID userId) {
        String timezone = users.findById(userId).orElseThrow().getTimezone();
        int cutoff = settings.value(userId, "day.cutoffHour").asInt();
        return new EntryContext(
                userId, ZoneId.of(timezone), cutoff, clock, overrideRepository, typeRepository, sessionTypes);
    }
}
