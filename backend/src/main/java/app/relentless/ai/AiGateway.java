package app.relentless.ai;

import com.anthropic.core.ObjectMappers;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Every AI call goes through here. It runs on the person's own AI when they have one and it can do
 * what the request needs (SPEC §4.24), and on Relentless's Claude otherwise, through the {@link
 * ClaudeGateway} transports. Callers build the same requests either way.
 */
@Component
public class AiGateway {

    private final ObjectProvider<ClaudeGateway> claude;
    private final ObjectProvider<app.relentless.coach.agent.ClaudeGateway> coachClaude;
    private final ObjectProvider<PersonalAi> personal;

    AiGateway(
            ObjectProvider<ClaudeGateway> claude,
            ObjectProvider<app.relentless.coach.agent.ClaudeGateway> coachClaude,
            ObjectProvider<PersonalAi> personal) {
        this.claude = claude;
        this.coachClaude = coachClaude;
        this.personal = personal;
    }

    /** Relentless's Claude only, through the coach's transport: for tests that build a caller by hand. */
    public static AiGateway coachOnly(app.relentless.coach.agent.ClaudeGateway coachClaude) {
        return new AiGateway(Providers.none(), Providers.of(coachClaude), Providers.none());
    }

    /** Relentless's Claude only: for tests that build a caller by hand. */
    public static AiGateway claudeOnly(ClaudeGateway claude) {
        return new AiGateway(Providers.of(claude), Providers.none(), Providers.none());
    }

    public Message create(AiCall call, MessageCreateParams params, Duration timeout) {
        Optional<Message> own = own(call, params._body(), params._headers(), timeout, text -> {}, Message.class);
        return own.orElseGet(() -> claude.getObject().create(forClaude(params), timeout));
    }

    /** As {@link #create}, with the text passed on as it's written (§6.6). */
    public Message stream(AiCall call, MessageCreateParams params, Duration timeout, Consumer<String> onText) {
        Optional<Message> own = own(call, params._body(), params._headers(), timeout, onText, Message.class);
        return own.orElseGet(() -> claude.getObject().stream(forClaude(params), timeout, onText));
    }

    /** The coach's calls, on the beta Messages API (see {@code coach.agent.CoachAgent}). */
    public BetaMessage send(
            AiCall call,
            com.anthropic.models.beta.messages.MessageCreateParams params,
            Duration timeout,
            Consumer<String> onText) {
        Optional<BetaMessage> own = own(call, params._body(), params._headers(), timeout, onText, BetaMessage.class);
        return own.orElseGet(() -> coachClaude.getObject().send(forClaude(params), timeout, onText));
    }

    /** The request without what a person's own AI kept to itself, which Claude would refuse (FR-OWN-10). */
    static MessageCreateParams forClaude(MessageCreateParams params) {
        return withoutCarried(params._body(), MessageCreateParams.Body.class)
                .map(body -> params.toBuilder().body(body).build())
                .orElse(params);
    }

    static com.anthropic.models.beta.messages.MessageCreateParams forClaude(
            com.anthropic.models.beta.messages.MessageCreateParams params) {
        return withoutCarried(params._body(), com.anthropic.models.beta.messages.MessageCreateParams.Body.class)
                .map(body -> params.toBuilder().body(body).build())
                .orElse(params);
    }

    private static <B> Optional<B> withoutCarried(Object body, Class<B> type) {
        try {
            com.fasterxml.jackson.databind.json.JsonMapper mapper = ObjectMappers.jsonMapper();
            com.fasterxml.jackson.databind.JsonNode tree = mapper.valueToTree(body);
            com.fasterxml.jackson.databind.JsonNode messages = tree.get("messages");
            if (messages == null || !messages.toString().contains(PersonalAi.CARRIED)) {
                return Optional.empty();
            }
            for (com.fasterxml.jackson.databind.JsonNode message : messages) {
                com.fasterxml.jackson.databind.JsonNode content = message.get("content");
                if (content instanceof com.fasterxml.jackson.databind.node.ArrayNode blocks) {
                    for (int i = blocks.size() - 1; i >= 0; i--) {
                        com.fasterxml.jackson.databind.JsonNode block = blocks.get(i);
                        if ("redacted_thinking".equals(block.path("type").asText())
                                && block.path("data").asText().startsWith(PersonalAi.CARRIED)) {
                            blocks.remove(i);
                        }
                    }
                }
            }
            return Optional.of(mapper.treeToValue(tree, type));
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new AnthropicException("The request couldn't be prepared", e);
        }
    }

    private <T> Optional<T> own(
            AiCall call,
            Object body,
            com.anthropic.core.http.Headers headers,
            Duration timeout,
            Consumer<String> onText,
            Class<T> type) {
        PersonalAi ai = personal.getIfAvailable();
        if (ai == null) {
            return Optional.empty();
        }
        String request;
        try {
            request = ObjectMappers.jsonMapper().writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new AnthropicException("The request couldn't be written", e);
        }
        Map<String, String> extra = new LinkedHashMap<>();
        for (String name : headers.names()) {
            List<String> values = headers.values(name);
            extra.put(name.toLowerCase(java.util.Locale.ROOT), String.join(",", values));
        }
        return ai.answer(call, request, extra, timeout, onText).map(json -> {
            try {
                return ObjectMappers.jsonMapper().readValue(json, type);
            } catch (JsonProcessingException e) {
                throw new AnthropicException("The answer couldn't be read", e);
            }
        });
    }

    /** Fixed providers for the test factories. */
    private static final class Providers {
        static <T> ObjectProvider<T> of(T value) {
            return new ObjectProvider<>() {
                @Override
                public T getObject() {
                    return value;
                }

                @Override
                public T getIfAvailable() {
                    return value;
                }
            };
        }

        static <T> ObjectProvider<T> none() {
            return new ObjectProvider<>() {
                @Override
                public T getObject() {
                    throw new IllegalStateException("Not available in this test");
                }

                @Override
                public T getIfAvailable() {
                    return null;
                }
            };
        }
    }
}
