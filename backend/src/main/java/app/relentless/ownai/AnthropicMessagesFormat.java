package app.relentless.ownai;

import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Anthropic's Messages API on the person's own key: the app's request as it is, on the person's
 * model, without what another provider kept to itself (FR-OWN-10).
 */
final class AnthropicMessagesFormat implements WireFormat {

    static final String VERSION = "2023-06-01";

    @Override
    public ProviderRequest request(Target target, JsonNode request, Map<String, String> headers) {
        ObjectNode body = (ObjectNode) request.deepCopy();
        body.put("model", target.model());
        for (JsonNode message : body.path("messages")) {
            if (message.path("content") instanceof ArrayNode blocks) {
                for (int i = blocks.size() - 1; i >= 0; i--) {
                    if (Translation.isCarried(blocks.get(i))) {
                        blocks.remove(i);
                    }
                }
            }
        }
        Map<String, String> out = new LinkedHashMap<>(authHeaders(target));
        String beta = headers.get("anthropic-beta");
        if (beta != null) {
            out.put("anthropic-beta", beta);
        }
        return new ProviderRequest(target.resolve("/v1/messages"), out, body);
    }

    @Override
    public ObjectNode answer(Target target, JsonNode answer) {
        ObjectNode message = (ObjectNode) answer.deepCopy();
        // Named as the person's own model, so the usage ledger never prices it (FR-OWN-09).
        message.put("model", Translation.ledgerModel(target));
        return message;
    }

    @Override
    public String modelsPath() {
        return "/v1/models?limit=100";
    }

    @Override
    public Map<String, String> authHeaders(Target target) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("x-api-key", target.key() == null ? "" : target.key());
        headers.put("anthropic-version", VERSION);
        return headers;
    }
}
