package app.relentless.money;

import app.relentless.history.RevisionStore;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Puts balance readings from a file into the history, so undoing a load takes its statement balance
 * away too (FR-MON-08, FR-HIST-02). A reading undone is removed, since it was never true.
 */
@Component
class MoneyBalanceRevisionStore implements RevisionStore {

    static final String ENTITY_TYPE = "money_balance";

    private final MoneyBalanceRepository balances;
    private final JsonMapper json;

    MoneyBalanceRevisionStore(MoneyBalanceRepository balances, JsonMapper json) {
        this.balances = balances;
        this.json = json;
    }

    @Override
    public String entityType() {
        return ENTITY_TYPE;
    }

    @Override
    public Optional<JsonNode> current(UUID userId, UUID entityId) {
        return balances.findByIdAndUserId(entityId, userId).map(this::state);
    }

    JsonNode state(MoneyBalance b) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("accountId", b.getAccountId().toString());
        state.put("onDate", b.getOnDate().toString());
        state.put("balanceCents", b.getBalanceCents());
        state.put("source", b.getSource().name());
        return json.valueToTree(state);
    }

    @Override
    public void apply(UUID userId, UUID entityId, @Nullable JsonNode state) {
        Optional<MoneyBalance> found = balances.findByIdAndUserId(entityId, userId);
        if (state == null) {
            found.ifPresent(balances::delete);
            return;
        }
        if (found.isEmpty()) {
            balances.save(new MoneyBalance(
                    entityId,
                    userId,
                    UUID.fromString(state.get("accountId").stringValue()),
                    LocalDate.parse(state.get("onDate").stringValue()),
                    state.get("balanceCents").longValue(),
                    MoneyBalance.Source.valueOf(state.get("source").stringValue())));
        }
    }

    @Override
    public boolean isDeleted(JsonNode state) {
        return false;
    }

    @Override
    public Optional<LocalDate> occurredOn(JsonNode state) {
        return Optional.of(LocalDate.parse(state.get("onDate").stringValue()));
    }

    @Override
    public String describe(UUID userId, JsonNode state) {
        return "Account balance";
    }
}
