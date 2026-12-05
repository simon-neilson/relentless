package app.relentless.logging;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.web.Problems;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Loads entries of every kind by id, as the history keeps them, and reads a measurement's value in the clear. */
@Component
class EntryStore {

    private final FoodEntryRepository foods;
    private final ActivityEntryRepository activities;
    private final MeasurementRepository measurements;
    private final FieldCipher cipher;
    private final JsonMapper json;

    EntryStore(
            FoodEntryRepository foods,
            ActivityEntryRepository activities,
            MeasurementRepository measurements,
            FieldCipher cipher,
            JsonMapper json) {
        this.foods = foods;
        this.activities = activities;
        this.measurements = measurements;
        this.cipher = cipher;
        this.json = json;
    }

    /** One stored entry: its type, id and state as the history keeps it. */
    record Stored(String type, UUID id, JsonNode state, Object entity) {}

    record Loaded(String type, UUID id, JsonNode state, boolean deleted, long version) {}

    /**
     * A measurement's value in the type's own unit, and the figure as typed when it was typed in
     * another, such as a weigh-in in lb (FR-MEAS-02). Older values have no typed figure.
     */
    record Value(BigDecimal value, BigDecimal value2, String text, BigDecimal entered, String enteredUnit) {

        Value(BigDecimal value, BigDecimal value2, String text) {
            this(value, value2, text, null, null);
        }
    }

    Stored stored(FoodEntry e) {
        return new Stored(EntryService.FOOD, e.getId(), json.valueToTree(e.state()), e);
    }

    Stored stored(ActivityEntry e) {
        return new Stored(EntryService.ACTIVITY, e.getId(), json.valueToTree(e.state()), e);
    }

    Stored stored(Measurement e) {
        return new Stored(EntryService.MEASUREMENT, e.getId(), json.valueToTree(e.state()), e);
    }

    Loaded load(UUID userId, UUID id) {
        Optional<FoodEntry> food = foods.findByIdAndUserId(id, userId);
        if (food.isPresent()) {
            return new Loaded(
                    EntryService.FOOD,
                    id,
                    json.valueToTree(food.get().state()),
                    food.get().isDeleted(),
                    food.get().getVersion());
        }
        Optional<ActivityEntry> activity = activities.findByIdAndUserId(id, userId);
        if (activity.isPresent()) {
            return new Loaded(
                    EntryService.ACTIVITY,
                    id,
                    json.valueToTree(activity.get().state()),
                    activity.get().isDeleted(),
                    activity.get().getVersion());
        }
        Measurement m =
                measurements.findByIdAndUserId(id, userId).orElseThrow(() -> Problems.notFound("No such entry"));
        return new Loaded(EntryService.MEASUREMENT, id, json.valueToTree(m.state()), m.isDeleted(), m.getVersion());
    }

    /**
     * Writes pending changes now, so the versions the database raised on them (FR-SYNC-05) are
     * read back before the answer is built. One flush covers every kind of entry.
     */
    void flush() {
        foods.flush();
    }

    Stored current(UUID userId, UUID id) {
        return foods.findByIdAndUserId(id, userId)
                .map(this::stored)
                .or(() -> activities.findByIdAndUserId(id, userId).map(this::stored))
                .or(() -> measurements.findByIdAndUserId(id, userId).map(this::stored))
                .orElseThrow(() -> Problems.notFound("No such entry"));
    }

    /** A measurement's value in the clear. */
    Value plainValue(UUID userId, Measurement.State s) {
        if (!s.valueEncrypted()) {
            return new Value(s.valueNum(), s.valueNum2(), s.valueText(), s.enteredNum(), s.enteredUnit());
        }
        return json.readValue(cipher.decrypt(userId, EntryService.VALUE_FIELD, s.valueText()), Value.class);
    }

    /** Marks an entry deleted at a moment, or restores it (FR-HIST-02). */
    void setDeleted(UUID userId, Loaded l, boolean delete, Instant now) {
        switch (l.type()) {
            case EntryService.FOOD ->
                foods.findByIdAndUserId(l.id(), userId).ifPresent(e -> {
                    if (delete) {
                        e.markDeleted(now);
                    } else {
                        e.restore();
                    }
                });
            case EntryService.ACTIVITY ->
                activities.findByIdAndUserId(l.id(), userId).ifPresent(e -> {
                    if (delete) {
                        e.markDeleted(now);
                    } else {
                        e.restore();
                    }
                });
            default ->
                measurements.findByIdAndUserId(l.id(), userId).ifPresent(e -> {
                    if (delete) {
                        e.markDeleted(now);
                    } else {
                        e.restore();
                    }
                });
        }
    }
}
