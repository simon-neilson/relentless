package app.relentless.money;

import app.relentless.history.RevisionStore;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Puts the day an account's records are complete to into the history (FR-MON-09), so undoing a load
 * puts it back and the days it covered read as not loaded again, never as no spend.
 */
@Component
class MoneyCoverageRevisionStore implements RevisionStore {

    static final String ENTITY_TYPE = "money_account_coverage";

    private final MoneyAccountRepository accounts;
    private final JsonMapper json;

    MoneyCoverageRevisionStore(MoneyAccountRepository accounts, JsonMapper json) {
        this.accounts = accounts;
        this.json = json;
    }

    @Override
    public String entityType() {
        return ENTITY_TYPE;
    }

    @Override
    public Optional<JsonNode> current(UUID userId, UUID entityId) {
        return accounts.findByIdAndUserId(entityId, userId).map(this::state);
    }

    JsonNode state(MoneyAccount a) {
        Map<String, Object> state = new HashMap<>();
        LocalDate covered = a.getCoveredTo();
        state.put("coveredTo", covered == null ? null : covered.toString());
        return json.valueToTree(state);
    }

    @Override
    public void apply(UUID userId, UUID entityId, @Nullable JsonNode state) {
        if (state == null) {
            return;
        }
        accounts.findByIdAndUserId(entityId, userId).ifPresent(a -> {
            JsonNode covered = state.get("coveredTo");
            a.restoreCoveredTo(covered == null || covered.isNull() ? null : LocalDate.parse(covered.stringValue()));
            accounts.save(a);
        });
    }

    @Override
    public boolean isDeleted(JsonNode state) {
        return false;
    }

    @Override
    public Optional<LocalDate> occurredOn(JsonNode state) {
        JsonNode covered = state.get("coveredTo");
        return covered == null || covered.isNull()
                ? Optional.empty()
                : Optional.of(LocalDate.parse(covered.stringValue()));
    }

    @Override
    public String describe(UUID userId, JsonNode state) {
        return "Days an account is loaded to";
    }
}
