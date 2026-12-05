package app.relentless.logging;

import app.relentless.common.web.Problems;
import app.relentless.history.ChangeOrigin;
import app.relentless.logging.EntriesApi.ActivityFields;
import app.relentless.logging.EntriesApi.EntryPatch;
import app.relentless.logging.EntriesApi.FoodFields;
import app.relentless.logging.EntriesApi.MeasurementFields;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Changes an entry by a patch: what the patch gives replaces what was stored, the rest stays
 * (FR-FOOD-06). A measurement given a new value or type is stored again, keeping the definition it
 * was taken under unless the type changed.
 */
@Component
class EntryPatching {

    private final FoodEntryRepository foods;
    private final ActivityEntryRepository activities;
    private final MeasurementRepository measurements;
    private final MeasurementTypeRepository typeRepository;
    private final MeasurementTypeService types;
    private final EntryCreation creation;
    private final EntryStore store;

    EntryPatching(
            FoodEntryRepository foods,
            ActivityEntryRepository activities,
            MeasurementRepository measurements,
            MeasurementTypeRepository typeRepository,
            MeasurementTypeService types,
            EntryCreation creation,
            EntryStore store) {
        this.foods = foods;
        this.activities = activities;
        this.measurements = measurements;
        this.typeRepository = typeRepository;
        this.types = types;
        this.creation = creation;
        this.store = store;
    }

    EntryStore.Stored apply(EntryContext context, EntryStore.Loaded loaded, EntryPatch patch) {
        if (patch.occurredOn() != null) {
            EntryCreation.checkDate(context, patch.occurredOn(), "");
        }
        return switch (loaded.type()) {
            case EntryService.FOOD -> patchFood(context, loaded, patch);
            case EntryService.ACTIVITY -> patchActivity(context, loaded, patch);
            default -> patchMeasurement(context, loaded, patch);
        };
    }

    private EntryStore.Stored patchFood(EntryContext context, EntryStore.Loaded loaded, EntryPatch patch) {
        FoodEntry entry = foods.findByIdAndUserId(loaded.id(), context.userId()).orElseThrow();
        FoodEntry.State s = entry.state();
        FoodFields f = patch.food() == null ? emptyFood() : patch.food();
        LocalDate day = or(patch.occurredOn(), s.occurredOn());
        Provenance provenance = or(patch.provenance(), s.provenance());
        entry.apply(new FoodEntry.State(
                day,
                time(context, patch, s.occurredAt(), s.occurredOn(), day),
                or(f.mealSlot(), s.mealSlot()),
                or(patch.description(), s.description()),
                or(f.quantity(), s.quantity()),
                or(EntryCreation.blankToNull(f.unit()), s.unit()),
                or(f.kcal(), s.kcal()),
                or(f.proteinG(), s.proteinG()),
                or(f.carbsG(), s.carbsG()),
                or(f.fatG(), s.fatG()),
                or(f.sugarG(), s.sugarG()),
                or(f.fibreG(), s.fibreG()),
                or(f.alcoholStd(), s.alcoholStd()),
                or(f.foodItemId(), s.foodItemId()),
                s.source(),
                provenance,
                patchedConfidence(patch, provenance, s.confidence()),
                or(patch.assumptions(), s.assumptions()),
                s.conversationId(),
                null));
        return store.stored(entry);
    }

    private EntryStore.Stored patchActivity(EntryContext context, EntryStore.Loaded loaded, EntryPatch patch) {
        ActivityEntry entry =
                activities.findByIdAndUserId(loaded.id(), context.userId()).orElseThrow();
        ActivityEntry.State s = entry.state();
        ActivityFields a = patch.activity() == null ? emptyActivity() : patch.activity();
        if (a.type() != null && !EntryService.ACTIVITY_TYPE.matcher(a.type()).matches()) {
            throw Problems.badRequest("An activity type is lower case letters and underscores.");
        }
        LocalDate day = or(patch.occurredOn(), s.occurredOn());
        Provenance provenance = or(patch.provenance(), s.provenance());
        entry.apply(new ActivityEntry.State(
                day,
                time(context, patch, s.occurredAt(), s.occurredOn(), day),
                or(a.type(), s.type()),
                or(patch.description(), s.description()),
                or(a.durationMin(), s.durationMin()),
                or(a.steps(), s.steps()),
                or(a.distanceKm(), s.distanceKm()),
                or(a.activeKcal(), s.activeKcal()),
                or(a.activityItemId(), s.activityItemId()),
                s.source(),
                s.sourceApp(),
                s.sourceDevice(),
                provenance,
                patchedConfidence(patch, provenance, s.confidence()),
                or(patch.assumptions(), s.assumptions()),
                s.conversationId(),
                null));
        return store.stored(entry);
    }

    /** The patch's confidence, else the provenance's default when the provenance changed, else the old one. */
    private static BigDecimal patchedConfidence(EntryPatch patch, Provenance provenance, BigDecimal old) {
        if (patch.confidence() != null) {
            return patch.confidence();
        }
        return patch.provenance() != null ? EntryCreation.confidence(null, provenance) : old;
    }

    private EntryStore.Stored patchMeasurement(EntryContext context, EntryStore.Loaded loaded, EntryPatch patch) {
        UUID userId = context.userId();
        Measurement entry = measurements.findByIdAndUserId(loaded.id(), userId).orElseThrow();
        Measurement.State s = entry.state();
        MeasurementFields m = patch.measurement();
        if (patch.provenance() != null && patch.provenance() != Provenance.PRECISE) {
            throw Problems.badRequest("Measurements are never estimated.");
        }
        MeasurementType type = patchedType(userId, s, m);
        LocalDate day = or(patch.occurredOn(), s.occurredOn());
        Instant at = time(context, patch, s.occurredAt(), s.occurredOn(), day);
        boolean newValue = m != null && (m.value() != null || m.value2() != null || m.text() != null);
        boolean typeChanged = !type.getId().equals(s.typeId());
        String note = m != null && m.note() != null ? EntryCreation.blankToNull(m.note()) : s.note();
        entry.apply(
                newValue || typeChanged
                        ? correctedValue(userId, s, m, type, typeChanged, day, at, note)
                        : new Measurement.State(
                                s.typeId(),
                                s.definitionVersion(),
                                day,
                                at,
                                s.valueNum(),
                                s.valueNum2(),
                                s.valueText(),
                                s.valueEncrypted(),
                                note,
                                s.source(),
                                s.sourceApp(),
                                s.sourceDevice(),
                                s.conversationId(),
                                null,
                                s.enteredNum(),
                                s.enteredUnit()));
        return store.stored(entry);
    }

    /** The reading's type, or the one the patch moves it to. */
    private MeasurementType patchedType(UUID userId, Measurement.State s, MeasurementFields m) {
        MeasurementType type =
                typeRepository.findByIdAndUserId(s.typeId(), userId).orElseThrow();
        if (m != null && m.typeKey() != null && !m.typeKey().equals(type.getKey())) {
            return types.findByKey(userId, m.typeKey())
                    .filter(t -> t.getArchivedAt() == null)
                    .orElseThrow(() -> Problems.badRequest("No such measurement type."));
        }
        return type;
    }

    /** A new value or type: the reading stored again, merged with what the patch leaves out. */
    private Measurement.State correctedValue(
            UUID userId,
            Measurement.State s,
            MeasurementFields m,
            MeasurementType type,
            boolean typeChanged,
            LocalDate day,
            Instant at,
            String note) {
        EntryStore.Value old = store.plainValue(userId, s);
        MeasurementFields merged = new MeasurementFields(
                type.getKey(),
                m != null && m.value() != null ? m.value() : old.value(),
                m != null && m.value2() != null ? m.value2() : old.value2(),
                m != null && m.text() != null ? m.text() : old.text(),
                m != null && m.value() != null ? m.unit() : type.getUnit(),
                null);
        Measurement.State fresh = creation.storedValue(
                userId,
                type,
                creation.value(type, merged, ""),
                day,
                at,
                note,
                s.source(),
                new ChangeMeta(ChangeOrigin.FORM, null, null, s.conversationId(), s.sourceApp(), s.sourceDevice()));
        // A corrected value keeps the definition it was taken under, unless the type changed.
        return new Measurement.State(
                fresh.typeId(),
                typeChanged ? fresh.definitionVersion() : s.definitionVersion(),
                fresh.occurredOn(),
                fresh.occurredAt(),
                fresh.valueNum(),
                fresh.valueNum2(),
                fresh.valueText(),
                fresh.valueEncrypted(),
                fresh.note(),
                fresh.source(),
                fresh.sourceApp(),
                fresh.sourceDevice(),
                fresh.conversationId(),
                null,
                fresh.enteredNum(),
                fresh.enteredUnit());
    }

    /** The new moment: a new time, the old time moved to a new day, or cleared. */
    private static Instant time(EntryContext context, EntryPatch patch, Instant old, LocalDate oldDay, LocalDate day) {
        if (Boolean.TRUE.equals(patch.clearTime())) {
            return null;
        }
        if (patch.time() != null) {
            return DayClock.at(day, patch.time(), context.zone());
        }
        if (old != null && !day.equals(oldDay)) {
            return DayClock.at(day, DayClock.localTime(old, context.zone()), context.zone());
        }
        return old;
    }

    private static <T> T or(T value, T fallback) {
        return value == null ? fallback : value;
    }

    private static FoodFields emptyFood() {
        return new FoodFields(null, null, null, null, null, null, null, null, null, null, null);
    }

    private static ActivityFields emptyActivity() {
        return new ActivityFields(null, null, null, null, null, null);
    }
}
