package app.relentless.logging;

import app.relentless.history.ChangesetService;
import app.relentless.logging.EntriesApi.ChangeResult;
import app.relentless.logging.EntriesApi.Entry;
import app.relentless.logging.EntriesApi.FoodFields;
import app.relentless.sessions.SessionRegistry;
import app.relentless.settings.SettingsService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** How entries look to the app (FR-FOOD-06, FR-TRN-41), and the result of a change, or of a change made before. */
@Component
class EntryViews {

    private final EntryStore store;
    private final EntryContexts contexts;
    private final ChangesetService changesets;
    private final SettingsService settings;
    private final Clock clock;

    EntryViews(
            EntryStore store,
            EntryContexts contexts,
            ChangesetService changesets,
            SettingsService settings,
            Clock clock) {
        this.store = store;
        this.contexts = contexts;
        this.changesets = changesets;
        this.settings = settings;
        this.clock = clock;
    }

    Optional<ChangeResult> replay(UUID userId, ChangeMeta meta) {
        return changesets.findByIdempotencyKey(userId, meta.idempotencyKey()).map(existing -> {
            EntryContext context = contexts.of(userId);
            List<EntryStore.Stored> touched = changesets.entityIds(userId, existing.getId()).stream()
                    .map(id -> store.current(userId, id))
                    .toList();
            return result(context, existing.getId(), touched);
        });
    }

    ChangeResult result(EntryContext context, UUID changesetId, List<EntryStore.Stored> stored) {
        boolean[] sensitiveRead = new boolean[1];
        List<Entry> entries =
                stored.stream().map(s -> view(context, s, sensitiveRead)).toList();
        int undoSeconds = settings.value(context.userId(), "undo.seconds").asInt();
        return new ChangeResult(changesetId, entries, undoSeconds);
    }

    Entry view(EntryContext context, EntryStore.Stored stored, boolean[] sensitiveRead) {
        ZoneId zone = context.zone();
        return switch (stored.entity()) {
            case FoodEntry e -> {
                FoodEntry.State s = e.state();
                yield new Entry(
                        e.getId(),
                        EntryKind.FOOD,
                        s.occurredOn(),
                        DayClock.localTime(s.occurredAt(), zone),
                        s.description(),
                        s.source(),
                        s.provenance(),
                        s.confidence(),
                        s.assumptions(),
                        s.deletedAt() != null,
                        context.excluded(e.getId()),
                        createdAt(e.getCreatedAt()),
                        new FoodFields(
                                s.mealSlot(),
                                s.quantity(),
                                s.unit(),
                                s.kcal(),
                                s.proteinG(),
                                s.carbsG(),
                                s.fatG(),
                                s.sugarG(),
                                s.fibreG(),
                                s.alcoholStd(),
                                s.foodItemId()),
                        null,
                        null,
                        e.getVersion());
            }
            case ActivityEntry e -> {
                ActivityEntry.State s = e.state();
                yield new Entry(
                        e.getId(),
                        EntryKind.ACTIVITY,
                        s.occurredOn(),
                        DayClock.localTime(s.occurredAt(), zone),
                        s.description(),
                        s.source(),
                        s.provenance(),
                        s.confidence(),
                        s.assumptions(),
                        s.deletedAt() != null,
                        context.excluded(e.getId()),
                        createdAt(e.getCreatedAt()),
                        null,
                        activityView(context, e, s),
                        null,
                        e.getVersion());
            }
            case Measurement e -> {
                Measurement.State s = e.state();
                MeasurementType type = context.type(s.typeId());
                if (s.valueEncrypted()) {
                    sensitiveRead[0] = true;
                }
                EntryStore.Value v = store.plainValue(context.userId(), s);
                yield new Entry(
                        e.getId(),
                        EntryKind.MEASUREMENT,
                        s.occurredOn(),
                        DayClock.localTime(s.occurredAt(), zone),
                        type.getLabel(),
                        s.source(),
                        null,
                        null,
                        List.of(),
                        s.deletedAt() != null,
                        context.excluded(e.getId()),
                        createdAt(e.getCreatedAt()),
                        null,
                        null,
                        new EntriesApi.MeasurementView(
                                type.getKey(),
                                type.getLabel(),
                                type.getUnit(),
                                type.getValueKind(),
                                Numbers.plain(v.value()),
                                Numbers.plain(v.value2()),
                                v.text(),
                                s.note(),
                                s.definitionVersion(),
                                Numbers.plain(v.entered()),
                                v.enteredUnit()),
                        e.getVersion());
            }
            default -> throw new IllegalStateException();
        };
    }

    private Instant createdAt(Instant created) {
        return created == null ? clock.instant() : created;
    }

    /**
     * An activity as the day shows it, with its session's category and type (FR-TRN-41). A session
     * whose type burns no energy shows no calories, whatever the entry holds, so turning the switch
     * back brings them back.
     */
    private static EntriesApi.ActivityView activityView(EntryContext context, ActivityEntry e, ActivityEntry.State s) {
        Optional<SessionRegistry.Type> type = EntryService.DEVICE_DAY.equals(s.type())
                ? Optional.empty()
                : context.sessions()
                        .resolve(e.sessionTypeId(), s.type(), s.source().isDevice(), s.source() == EntrySource.WORKOUT);
        boolean burns = type.map(SessionRegistry.Type::burns).orElse(true);
        return new EntriesApi.ActivityView(
                s.type(),
                s.durationMin(),
                s.steps(),
                s.distanceKm(),
                burns ? s.activeKcal() : null,
                s.activityItemId(),
                s.sourceApp(),
                s.sourceDevice(),
                type.map(t -> new EntriesApi.EntrySession(
                                t.category().key(),
                                t.category().name(),
                                t.key(),
                                t.name(),
                                t.category().icon(),
                                t.burns(),
                                t.countsAsExercise()))
                        .orElse(null));
    }
}
