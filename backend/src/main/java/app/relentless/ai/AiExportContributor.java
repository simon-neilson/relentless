package app.relentless.ai;

import app.relentless.ai.usage.UsageLedger;
import app.relentless.privacy.ExportContributor;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Exports the person's conversations as they read them in the app, their AI task settings and their
 * usage ledger (FR-DATA-01). Photos aren't stored, so they aren't exported.
 */
@Component
@Order(75)
class AiExportContributor implements ExportContributor {

    private final ConversationRepository conversations;
    private final ConversationStore store;
    private final AiSettingsService settings;
    private final UsageLedger ledger;

    AiExportContributor(
            ConversationRepository conversations,
            ConversationStore store,
            AiSettingsService settings,
            UsageLedger ledger) {
        this.conversations = conversations;
        this.store = store;
        this.settings = settings;
        this.ledger = ledger;
    }

    @Override
    public String section() {
        return "ai";
    }

    @Override
    public Map<String, Object> export(UUID userId) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<ConversationsApi.ConversationView> chats = conversations.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .map(c -> store.view(userId, c.getId()))
                .toList();
        out.put("conversations", chats);
        out.put("taskSettings", settings.allSettings(userId));
        out.put("usage", ledger.export(userId));
        return out;
    }
}
