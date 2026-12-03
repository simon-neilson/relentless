package app.relentless.sync;

import app.relentless.history.RevisionStore;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Puts sleep sessions into the history, so undoing a sync undoes its sleep too (FR-HIST-01,
 * FR-HIST-02). Sleep has no soft delete: undoing its arrival removes the row, and undoing that
 * brings it back with the same id.
 */
@Component
class SleepRevisionStore implements RevisionStore {

    static final String ENTITY_TYPE = "sleep_session";

    private final SleepSessionRepository sleeps;
    private final JsonMapper json;

    SleepRevisionStore(SleepSessionRepository sleeps, JsonMapper json) {
        this.sleeps = sleeps;
        this.json = json;
    }

    @Override
    public String entityType() {
        return ENTITY_TYPE;
    }

    @Override
    public Optional<JsonNode> current(UUID userId, UUID entityId) {
        return sleeps.findByIdAndUserId(entityId, userId).map(this::state);
    }

    JsonNode state(SleepSession session) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("externalId", session.getExternalId());
        state.put("source", session.getSource());
        state.put("occurredOn", session.getOccurredOn().toString());
        state.put("startAt", session.getStartAt().toString());
        state.put("endAt", session.getEndAt().toString());
        state.put("stages", json.readTree(session.getStages()));
        state.put("dataOrigin", session.getDataOrigin());
        state.put("device", session.getDevice());
        return json.valueToTree(state);
    }

    @Override
    public void apply(UUID userId, UUID entityId, @Nullable JsonNode state) {
        Optional<SleepSession> found = sleeps.findByIdAndUserId(entityId, userId);
        if (state == null) {
            found.ifPresent(sleeps::delete);
            return;
        }
        SleepSession session = found.orElseGet(() -> new SleepSession(
                entityId,
                userId,
                // States from before Apple Health have no source: they all came through Health Connect.
                Objects.requireNonNullElse(text(state, "source"), Hub.HEALTH_CONNECT.id()),
                state.get("externalId").stringValue()));
        session.set(
                LocalDate.parse(state.get("occurredOn").stringValue()),
                Instant.parse(state.get("startAt").stringValue()),
                Instant.parse(state.get("endAt").stringValue()),
                json.writeValueAsString(state.get("stages")),
                text(state, "dataOrigin"),
                text(state, "device"));
        sleeps.save(session);
    }

    @Override
    public boolean isDeleted(JsonNode state) {
        return false;
    }

    @Override
    public Optional<LocalDate> occurredOn(JsonNode state) {
        return Optional.of(LocalDate.parse(state.get("occurredOn").stringValue()));
    }

    @Override
    public String describe(UUID userId, JsonNode state) {
        return "Sleep";
    }

    private static @Nullable String text(JsonNode state, String field) {
        JsonNode value = state.get(field);
        return value == null || value.isNull() ? null : value.stringValue();
    }
}
