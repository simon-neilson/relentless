package app.relentless.ownai;

import java.net.URI;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * One of the three ways requests are sent to a person's own AI (ADR 0013): from the app's Messages
 * API request to the provider's, and from the provider's answer back to a Messages API message.
 */
interface WireFormat {

    /** An HTTP request to a provider. The headers hold the key: never log them. */
    record ProviderRequest(URI url, Map<String, String> headers, JsonNode body) {
        @Override
        public String toString() {
            return "ProviderRequest[" + url.getHost() + "]";
        }
    }

    /**
     * @param headers the app's extra headers for the request, such as {@code anthropic-beta}
     */
    ProviderRequest request(Target target, JsonNode request, Map<String, String> headers);

    /** The provider's answer as a Messages API message. */
    ObjectNode answer(Target target, JsonNode answer);

    /** The path that lists the provider's models, under its address. */
    String modelsPath();

    /** The headers that carry the key, for listing models. */
    Map<String, String> authHeaders(Target target);

    static WireFormat of(ProviderCatalogue.Format format) {
        return switch (format) {
            case ANTHROPIC_MESSAGES -> new AnthropicMessagesFormat();
            case OPENAI_RESPONSES -> new OpenAiResponsesFormat();
            case OPENAI_CHAT -> new OpenAiChatFormat();
        };
    }
}
