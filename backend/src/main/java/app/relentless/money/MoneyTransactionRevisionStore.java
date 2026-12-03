package app.relentless.money;

import app.relentless.history.RevisionStore;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Puts money records into the history, so any change to one can be undone (FR-MON-03, D15). */
@Component
class MoneyTransactionRevisionStore implements RevisionStore {

    static final String ENTITY_TYPE = "money_transaction";

    private final MoneyTransactionRepository transactions;
    private final JsonMapper json;

    MoneyTransactionRevisionStore(MoneyTransactionRepository transactions, JsonMapper json) {
        this.transactions = transactions;
        this.json = json;
    }

    @Override
    public String entityType() {
        return ENTITY_TYPE;
    }

    @Override
    public Optional<JsonNode> current(UUID userId, UUID entityId) {
        return transactions.findByIdAndUserId(entityId, userId).map(this::state);
    }

    JsonNode state(MoneyTransaction t) {
        Map<String, Object> state = new LinkedHashMap<>();
        UUID categoryId = t.getCategoryId();
        UUID transferPairId = t.getTransferPairId();
        UUID importId = t.getImportId();
        Instant deletedAt = t.getDeletedAt();
        state.put("source", t.getSource().name());
        state.put("accountId", t.getAccountId().toString());
        state.put("occurredOn", t.getOccurredOn().toString());
        state.put("amountCents", t.getAmountCents());
        state.put("descriptionRaw", t.getDescriptionRaw());
        state.put("descriptionClean", t.getDescriptionClean());
        state.put("categoryId", categoryId == null ? null : categoryId.toString());
        state.put("categoryConfirmed", t.isCategoryConfirmed());
        state.put("note", t.getNote());
        state.put("pending", t.isPending());
        state.put("transferPairId", transferPairId == null ? null : transferPairId.toString());
        state.put("sourceId", t.getSourceId());
        state.put("importId", importId == null ? null : importId.toString());
        state.put("deletedAt", deletedAt == null ? null : deletedAt.toString());
        return json.valueToTree(state);
    }

    @Override
    public void apply(UUID userId, UUID entityId, @Nullable JsonNode state) {
        Optional<MoneyTransaction> found = transactions.findByIdAndUserId(entityId, userId);
        if (state == null) {
            found.ifPresent(t -> t.delete(Instant.now()));
            return;
        }
        MoneyTransaction t = found.orElseGet(() -> new MoneyTransaction(
                entityId,
                userId,
                MoneyTransaction.Source.valueOf(state.get("source").stringValue())));
        t.set(
                UUID.fromString(state.get("accountId").stringValue()),
                LocalDate.parse(state.get("occurredOn").stringValue()),
                state.get("amountCents").longValue(),
                text(state, "descriptionRaw"),
                text(state, "descriptionClean"),
                text(state, "note"),
                state.get("pending").booleanValue());
        t.categorise(uuid(state, "categoryId"), state.get("categoryConfirmed").booleanValue());
        t.setTransferPairId(uuid(state, "transferPairId"));
        t.setSourceRef(text(state, "sourceId"), uuid(state, "importId"));
        String deletedAt = text(state, "deletedAt");
        if (deletedAt == null) {
            t.restore();
        } else {
            t.delete(Instant.parse(deletedAt));
        }
        transactions.save(t);
    }

    @Override
    public boolean isDeleted(JsonNode state) {
        return text(state, "deletedAt") != null;
    }

    @Override
    public Optional<LocalDate> occurredOn(JsonNode state) {
        return Optional.of(LocalDate.parse(state.get("occurredOn").stringValue()));
    }

    @Override
    public String describe(UUID userId, JsonNode state) {
        // The history shows what kind of change it was, never the amount or the payee.
        return "Money record";
    }

    private static @Nullable String text(JsonNode state, String field) {
        JsonNode value = state.get(field);
        return value == null || value.isNull() ? null : value.stringValue();
    }

    private static @Nullable UUID uuid(JsonNode state, String field) {
        String value = text(state, field);
        return value == null ? null : UUID.fromString(value);
    }
}
