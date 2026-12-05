package app.relentless.logging;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.web.Problems;
import app.relentless.logging.EntriesApi.ActivityFields;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.FoodFields;
import app.relentless.logging.EntriesApi.MeasurementFields;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Makes a new entry from what was sent: food and drink, activity or a measurement, with its day,
 * provenance and confidence (FR-FOOD-06, FR-ACT-02, FR-MEAS-02). A sensitive measurement's value is
 * stored encrypted.
 */
@Component
class EntryCreation {

    private final FoodEntryRepository foods;
    private final ActivityEntryRepository activities;
    private final MeasurementRepository measurements;
    private final MeasurementTypeService types;
    private final EntryStore store;
    private final FieldCipher cipher;
    private final JsonMapper json;

    EntryCreation(
            FoodEntryRepository foods,
            ActivityEntryRepository activities,
            MeasurementRepository measurements,
            MeasurementTypeService types,
            EntryStore store,
            FieldCipher cipher,
            JsonMapper json) {
        this.foods = foods;
        this.activities = activities;
        this.measurements = measurements;
        this.types = types;
        this.store = store;
        this.cipher = cipher;
        this.json = json;
    }

    EntryStore.Stored create(EntryContext context, EntryInput input, ChangeMeta meta, int position) {
        String where = "Entry " + position + ": ";
        LocalDate day = input.occurredOn() == null ? context.today() : input.occurredOn();
        checkDate(context, day, where);
        Instant at = DayClock.at(day, input.time(), context.zone());
        EntrySource source = meta.source();
        List<String> assumptions = input.assumptions() == null ? List.of() : input.assumptions();
        UUID id = UUID.randomUUID();
        UUID userId = context.userId();
        return switch (input.kind()) {
            case FOOD -> {
                FoodFields f = input.food();
                if (f == null || f.kcal() == null) {
                    throw Problems.badRequest(where + "food needs kcal.");
                }
                String description = required(input.description(), where);
                Provenance provenance = provenance(input.provenance(), source);
                MealSlot slot = f.mealSlot() != null
                        ? f.mealSlot()
                        : DayClock.mealSlotAt(input.time() != null ? input.time() : context.localNow());
                FoodEntry entry = foods.save(new FoodEntry(
                        id,
                        userId,
                        new FoodEntry.State(
                                day,
                                at,
                                slot,
                                description,
                                f.quantity(),
                                blankToNull(f.unit()),
                                f.kcal(),
                                f.proteinG(),
                                f.carbsG(),
                                f.fatG(),
                                f.sugarG(),
                                f.fibreG(),
                                f.alcoholStd(),
                                f.foodItemId(),
                                source,
                                provenance,
                                confidence(input.confidence(), provenance),
                                assumptions,
                                meta.conversationId(),
                                null)));
                yield store.stored(entry);
            }
            case ACTIVITY -> {
                ActivityFields a = input.activity();
                if (a == null
                        || a.type() == null
                        || !EntryService.ACTIVITY_TYPE.matcher(a.type()).matches()) {
                    throw Problems.badRequest(where + "activity needs a type of lower case letters and underscores.");
                }
                String description = required(input.description(), where);
                Provenance provenance = provenance(input.provenance(), source);
                UUID typeId = sessionType(context, a.sessionTypeId(), where);
                ActivityEntry entry = new ActivityEntry(
                        id,
                        userId,
                        new ActivityEntry.State(
                                day,
                                at,
                                a.type(),
                                description,
                                a.durationMin(),
                                a.steps(),
                                a.distanceKm(),
                                a.activeKcal(),
                                a.activityItemId(),
                                source,
                                meta.sourceApp(),
                                meta.sourceDevice(),
                                provenance,
                                confidence(input.confidence(), provenance),
                                assumptions,
                                meta.conversationId(),
                                null));
                entry.sessionTypeId(typeId);
                yield store.stored(activities.save(entry));
            }
            case MEASUREMENT -> {
                MeasurementFields m = input.measurement();
                if (m == null || m.typeKey() == null) {
                    throw Problems.badRequest(where + "a measurement needs a typeKey.");
                }
                if (input.provenance() != null && input.provenance() != Provenance.PRECISE) {
                    throw Problems.badRequest(where + "measurements are never estimated.");
                }
                MeasurementType type = types.findByKey(userId, m.typeKey())
                        .filter(t -> t.getArchivedAt() == null)
                        .orElseThrow(() -> Problems.badRequest(where + "no such measurement type."));
                EntryStore.Value value = value(type, m, where);
                Measurement entry = measurements.save(new Measurement(
                        id, userId, storedValue(userId, type, value, day, at, blankToNull(m.note()), source, meta)));
                yield store.stored(entry);
            }
        };
    }

    /** A session type the person picked: one of their live types, or a problem. Null for none. */
    private static UUID sessionType(EntryContext context, UUID typeId, String where) {
        if (typeId == null) {
            return null;
        }
        boolean live = context.sessions().types().stream()
                .anyMatch(t ->
                        typeId.equals(t.id()) && !t.archived() && !t.category().archived());
        if (!live) {
            throw Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, where + "that session type isn't one of yours.");
        }
        return typeId;
    }

    Measurement.State storedValue(
            UUID userId,
            MeasurementType type,
            EntryStore.Value value,
            LocalDate day,
            Instant at,
            String note,
            EntrySource source,
            ChangeMeta meta) {
        if (type.isSensitive()) {
            String plain = json.writeValueAsString(value);
            return new Measurement.State(
                    type.getId(),
                    type.getDefinitionVersion(),
                    day,
                    at,
                    null,
                    null,
                    cipher.encrypt(userId, EntryService.VALUE_FIELD, plain),
                    true,
                    note,
                    source,
                    meta.sourceApp(),
                    meta.sourceDevice(),
                    meta.conversationId(),
                    null,
                    null,
                    null);
        }
        return new Measurement.State(
                type.getId(),
                type.getDefinitionVersion(),
                day,
                at,
                value.value(),
                value.value2(),
                value.text(),
                false,
                note,
                source,
                meta.sourceApp(),
                meta.sourceDevice(),
                meta.conversationId(),
                null,
                value.entered(),
                value.enteredUnit());
    }

    EntryStore.Value value(MeasurementType type, MeasurementFields m, String where) {
        String unit = m.unit() == null || m.unit().isBlank() ? type.getUnit() : m.unit();
        boolean ownUnit = UnitConversion.normalise(unit).equals(UnitConversion.normalise(type.getUnit()));
        if (!ownUnit && !types.accepts(type).contains(UnitConversion.normalise(unit))) {
            throw Problems.badRequest(where + type.getLabel() + " is recorded in " + type.getUnit() + ".");
        }
        return switch (type.getValueKind()) {
            case NUMBER -> {
                if (m.value() == null) {
                    throw Problems.badRequest(where + type.getLabel() + " needs a value.");
                }
                yield new EntryStore.Value(
                        UnitConversion.convert(m.value(), unit, type.getUnit()),
                        null,
                        null,
                        ownUnit ? null : m.value(),
                        ownUnit ? null : UnitConversion.normalise(unit));
            }
            case PAIR -> {
                if (m.value() == null || m.value2() == null) {
                    throw Problems.badRequest(where + type.getLabel() + " needs two values.");
                }
                yield new EntryStore.Value(
                        UnitConversion.convert(m.value(), unit, type.getUnit()),
                        UnitConversion.convert(m.value2(), unit, type.getUnit()),
                        null);
            }
            case TEXT -> {
                if (m.text() == null || m.text().isBlank()) {
                    throw Problems.badRequest(where + type.getLabel() + " needs text.");
                }
                yield new EntryStore.Value(null, null, m.text().strip());
            }
        };
    }

    static void checkDate(EntryContext context, LocalDate day, String where) {
        if (day.isAfter(context.today().plusDays(EntryService.MAX_DAYS_AHEAD))) {
            throw Problems.badRequest(where + "entries can't be dated in the future.");
        }
        if (day.isBefore(LocalDate.of(1900, 1, 1))) {
            throw Problems.badRequest(where + "that date is too far back.");
        }
    }

    /** Precise from forms, imports and devices; estimated from chat and photos; reconstructed from back-fill. */
    static Provenance provenance(Provenance given, EntrySource source) {
        if (given != null) {
            return given;
        }
        return switch (source) {
            case CHAT, PHOTO -> Provenance.ESTIMATED;
            case BACKFILL, ESTIMATE -> Provenance.RECONSTRUCTED;
            case FORM, IMPORT, HEALTH_CONNECT, APPLE_HEALTH, WORKOUT, SOURCE -> Provenance.PRECISE;
        };
    }

    static BigDecimal confidence(BigDecimal given, Provenance provenance) {
        if (given != null) {
            return given;
        }
        return switch (provenance) {
            case PRECISE -> BigDecimal.ONE;
            case ESTIMATED -> new BigDecimal("0.70");
            case RECONSTRUCTED -> new BigDecimal("0.50");
        };
    }

    private static String required(String description, String where) {
        if (description == null || description.isBlank()) {
            throw Problems.badRequest(where + "needs a description.");
        }
        return description.strip();
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
