package app.relentless.ownai;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Translation to and from the three wire formats (ADR 0013, FR-OWN-10). Made-up content. */
class WireFormatsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final ProviderCatalogue providers = new ProviderCatalogue();

    /** A request with everything the app sends: system, tools, a tool round, an image and a schema. */
    private static final String REQUEST = """
            {
              "model": "claude-sonnet-5-5",
              "max_tokens": 2000,
              "system": [{"type": "text", "text": "You are a coach.", "cache_control": {"type": "ephemeral"}}],
              "output_config": {"effort": "xhigh"},
              "tools": [{
                "name": "get_day",
                "description": "Reads a day.",
                "input_schema": {
                  "type": "object",
                  "additionalProperties": false,
                  "properties": {
                    "date": {"type": "string"},
                    "additionalProperties": {"type": "string", "description": "A property with an awkward name"}
                  },
                  "required": ["date"]
                }
              }],
              "tool_choice": {"type": "any"},
              "messages": [
                {"role": "user", "content": "How was yesterday?"},
                {"role": "assistant", "content": [
                  {"type": "thinking", "thinking": "Claude's own", "signature": "sig"},
                  {"type": "text", "text": "Checking."},
                  {"type": "tool_use", "id": "toolu_1", "name": "get_day", "input": {"date": "2026-12-02"}}
                ]},
                {"role": "user", "content": [
                  {"type": "tool_result", "tool_use_id": "toolu_1", "content": [
                    {"type": "text", "text": "{\\"steps\\": 9000}"},
                    {"type": "image", "source": {"type": "base64", "media_type": "image/png", "data": "AAAA"}}
                  ]},
                  {"type": "text", "text": "And the photo?"}
                ]}
              ]
            }
            """;

    private Target target(String provider, String model, Abilities abilities) {
        ProviderCatalogue.Provider p = providers.find(provider).orElseThrow();
        URI base = URI.create(p.baseUrl() == null ? "https://models.example.com/v1" : p.baseUrl());
        return new Target(p, base, "made-up-key-1234", model, abilities);
    }

    private static final Abilities ALL = new Abilities(true, true, true, true);

    @Test
    void responsesRequestCarriesEverythingAndStoresNothing() {
        Target openai = target("openai", "gpt-test", ALL);
        WireFormat.ProviderRequest call = new OpenAiResponsesFormat().request(openai, JSON.readTree(REQUEST), Map.of());

        assertThat(call.url()).hasToString("https://api.openai.com/v1/responses");
        assertThat(call.headers()).containsEntry("Authorization", "Bearer made-up-key-1234");
        assertThat(call.toString()).doesNotContain("made-up-key");
        JsonNode body = call.body();
        assertThat(body.get("model").asString()).isEqualTo("gpt-test");
        assertThat(body.get("store").asBoolean()).isFalse();
        assertThat(body.get("instructions").asString()).isEqualTo("You are a coach.");
        assertThat(body.get("max_output_tokens").asInt()).isEqualTo(2000);
        assertThat(body.get("reasoning").get("effort").asString()).isEqualTo("high");
        assertThat(body.get("tool_choice").asString()).isEqualTo("required");
        assertThat(body.get("tools")
                        .get(0)
                        .get("parameters")
                        .get("required")
                        .get(0)
                        .asString())
                .isEqualTo("date");

        JsonNode input = body.get("input");
        assertThat(input.get(0).get("role").asString()).isEqualTo("user");
        // Claude's own thinking stays with Claude.
        assertThat(input.toString()).doesNotContain("Claude's own");
        assertThat(input.get(1).get("content").asString()).isEqualTo("Checking.");
        assertThat(input.get(2).get("type").asString()).isEqualTo("function_call");
        assertThat(input.get(2).get("call_id").asString()).isEqualTo("toolu_1");
        assertThat(JSON.readTree(input.get(2).get("arguments").asString())
                        .get("date")
                        .asString())
                .isEqualTo("2026-12-02");
        assertThat(input.get(3).get("type").asString()).isEqualTo("function_call_output");
        assertThat(input.get(3).get("output").get(1).get("image_url").asString())
                .isEqualTo("data:image/png;base64,AAAA");
        assertThat(input.get(4).get("content").get(0).get("text").asString()).isEqualTo("And the photo?");
    }

    @Test
    void xaiTakesNoEffort() {
        JsonNode body = new OpenAiResponsesFormat()
                .request(target("xai", "grok-test", ALL), JSON.readTree(REQUEST), Map.of())
                .body();
        assertThat(body.has("reasoning")).isFalse();
    }

    @Test
    void aSchemaGoesInTheInstructionsWhenTheModelCantHoldToOne() {
        ObjectNode request = (ObjectNode) JSON.readTree(REQUEST);
        ObjectNode format = request.putObject("output_config").putObject("format");
        format.put("type", "json_schema");
        format.putObject("schema").put("type", "object");

        JsonNode holds = new OpenAiResponsesFormat()
                .request(target("openai", "gpt-test", ALL), request, Map.of())
                .body();
        assertThat(holds.get("text").get("format").get("type").asString()).isEqualTo("json_schema");

        JsonNode cant = new OpenAiChatFormat()
                .request(target("self-hosted", "local", new Abilities(true, true, false, false)), request, Map.of())
                .body();
        assertThat(cant.has("response_format")).isFalse();
        assertThat(cant.get("messages").get(0).get("content").asString()).contains("JSON Schema");
    }

    @Test
    void encryptedReasoningGoesBackOnlyToTheProviderThatWroteIt() {
        Target openai = target("openai", "gpt-test", ALL);
        JsonNode answer = JSON.readTree("""
                {"status": "completed",
                 "output": [
                   {"type": "reasoning", "id": "rs_1", "summary": [], "encrypted_content": "SECRET-REASONING"},
                   {"type": "message", "content": [{"type": "output_text", "text": "Let me look."}]},
                   {"type": "function_call", "call_id": "call_9", "name": "get_day", "arguments": "{\\"date\\":\\"2026-12-02\\"}"}
                 ],
                 "usage": {"input_tokens": 1000, "input_tokens_details": {"cached_tokens": 800}, "output_tokens": 50}}
                """);
        ObjectNode message = new OpenAiResponsesFormat().answer(openai, answer);

        assertThat(message.get("stop_reason").asString()).isEqualTo("tool_use");
        assertThat(message.get("model").asString()).isEqualTo("own:openai/gpt-test");
        assertThat(message.get("usage").get("input_tokens").asInt()).isEqualTo(200);
        assertThat(message.get("usage").get("cache_read_input_tokens").asInt()).isEqualTo(800);
        JsonNode content = message.get("content");
        assertThat(content.get(0).get("type").asString()).isEqualTo("redacted_thinking");
        assertThat(content.get(1).get("text").asString()).isEqualTo("Let me look.");
        assertThat(content.get(2).get("id").asString()).isEqualTo("call_9");

        // The next request: the reasoning goes back to OpenAI, before its call.
        ObjectNode next = followUp(message);
        JsonNode input = new OpenAiResponsesFormat()
                .request(openai, next, Map.of())
                .body()
                .get("input");
        assertThat(input.toString()).contains("SECRET-REASONING");
        assertThat(input.get(1).get("type").asString()).isEqualTo("reasoning");

        // Never to anyone else.
        assertThat(new OpenAiResponsesFormat()
                        .request(target("xai", "grok-test", ALL), next, Map.of())
                        .body()
                        .toString())
                .doesNotContain("SECRET-REASONING");
        assertThat(new OpenAiChatFormat()
                        .request(target("google", "gemini-test", ALL), next, Map.of())
                        .body()
                        .toString())
                .doesNotContain("SECRET-REASONING");
        assertThat(new AnthropicMessagesFormat()
                        .request(target("anthropic", "claude-test", ALL), next, Map.of())
                        .body()
                        .toString())
                .doesNotContain("relentless-own:");
    }

    @Test
    void geminiThoughtSignaturesGoBackWithTheirCall() {
        Target google = target("google", "gemini-test", ALL);
        JsonNode answer = JSON.readTree("""
                {"choices": [{"finish_reason": "tool_calls", "message": {"role": "assistant", "content": null,
                  "tool_calls": [{"id": "fc-1", "type": "function",
                    "function": {"name": "get_day", "arguments": "{\\"date\\":\\"2026-12-02\\"}"},
                    "extra_content": {"google": {"thought_signature": "SIG-123"}}}]}}],
                 "usage": {"prompt_tokens": 10, "completion_tokens": 5}}
                """);
        ObjectNode message = new OpenAiChatFormat().answer(google, answer);
        assertThat(message.get("stop_reason").asString()).isEqualTo("tool_use");
        assertThat(message.get("content").get(1).get("id").asString()).isEqualTo("fc-1");

        JsonNode messages = new OpenAiChatFormat()
                .request(google, followUp(message), Map.of())
                .body()
                .get("messages");
        JsonNode call = messages.get(1).get("tool_calls").get(0);
        assertThat(call.get("extra_content")
                        .get("google")
                        .get("thought_signature")
                        .asString())
                .isEqualTo("SIG-123");
        assertThat(messages.get(2).get("role").asString()).isEqualTo("tool");
        assertThat(messages.get(2).get("tool_call_id").asString()).isEqualTo("fc-1");
    }

    @Test
    void chatRequestsPutToolImagesInAMessageAndDropKeywordsTheProviderRefuses() {
        JsonNode body = new OpenAiChatFormat()
                .request(target("google", "gemini-test", ALL), JSON.readTree(REQUEST), Map.of())
                .body();
        JsonNode messages = body.get("messages");
        assertThat(messages.get(0).get("role").asString()).isEqualTo("system");
        assertThat(messages.get(2).get("tool_calls").get(0).get("id").asString())
                .isEqualTo("toolu_1");
        assertThat(messages.get(3).get("role").asString()).isEqualTo("tool");
        assertThat(messages.get(3).get("content").asString()).contains("9000");
        JsonNode user = messages.get(4);
        assertThat(user.get("content").toString())
                .contains("data:image/png;base64,AAAA")
                .contains("And the photo?");
        assertThat(body.get("reasoning_effort").asString()).isEqualTo("high");

        JsonNode parameters = body.get("tools").get(0).get("function").get("parameters");
        assertThat(parameters.has("additionalProperties")).isFalse();
        assertThat(parameters.get("properties").has("additionalProperties")).isTrue();

        JsonNode selfHosted = new OpenAiChatFormat()
                .request(target("self-hosted", "local", ALL), JSON.readTree(REQUEST), Map.of())
                .body();
        assertThat(selfHosted.has("reasoning_effort")).isFalse();
        assertThat(selfHosted
                        .get("tools")
                        .get(0)
                        .get("function")
                        .get("parameters")
                        .has("additionalProperties"))
                .isTrue();
    }

    @Test
    void chatAnswersMapTheirStopReasons() {
        Target local = target("self-hosted", "local", ALL);
        JsonNode cut = JSON.readTree("""
                {"choices": [{"finish_reason": "length", "message": {"role": "assistant", "content": "Half"}}]}
                """);
        assertThat(new OpenAiChatFormat().answer(local, cut).get("stop_reason").asString())
                .isEqualTo("max_tokens");
        JsonNode refused = JSON.readTree("""
                {"choices": [{"finish_reason": "stop", "message": {"role": "assistant", "content": null, "refusal": "No"}}]}
                """);
        assertThat(new OpenAiChatFormat()
                        .answer(local, refused)
                        .get("stop_reason")
                        .asString())
                .isEqualTo("refusal");
        assertThat(new OpenAiChatFormat().answer(local, cut).get("model").asString())
                .isEqualTo("own:self-hosted/model");
    }

    @Test
    void anthropicKeepsTheRequestOnThePersonsModelAndKey() {
        Target anthropic = target("anthropic", "claude-own", ALL);
        WireFormat.ProviderRequest call = new AnthropicMessagesFormat()
                .request(anthropic, JSON.readTree(REQUEST), Map.of("anthropic-beta", "fallbacks-2026-01-01"));
        assertThat(call.url()).hasToString("https://api.anthropic.com/v1/messages");
        assertThat(call.headers())
                .containsEntry("x-api-key", "made-up-key-1234")
                .containsEntry("anthropic-beta", "fallbacks-2026-01-01");
        assertThat(call.body().get("model").asString()).isEqualTo("claude-own");
        assertThat(call.body().toString()).contains("Claude's own");

        ObjectNode answer = new AnthropicMessagesFormat().answer(anthropic, JSON.readTree("""
                {"id": "msg_1", "type": "message", "role": "assistant", "model": "claude-own",
                 "content": [{"type": "text", "text": "Hi"}], "stop_reason": "end_turn", "stop_sequence": null,
                 "usage": {"input_tokens": 1, "output_tokens": 1}}
                """));
        assertThat(answer.get("model").asString()).isEqualTo("own:anthropic/claude-own");
    }

    @Test
    void unreadableArgumentsReachTheToolsValidation() {
        JsonNode answer = JSON.readTree("""
                {"choices": [{"finish_reason": "tool_calls", "message": {"tool_calls": [
                  {"id": "c 1!", "function": {"name": "get_day", "arguments": "{not json"}}]}}]}
                """);
        JsonNode use = new OpenAiChatFormat()
                .answer(target("self-hosted", "local", ALL), answer)
                .get("content")
                .get(0);
        assertThat(use.get("id").asString()).isEqualTo("c_1_");
        assertThat(use.get("input").get("_unreadable_arguments").asString()).isEqualTo("{not json");
    }

    /** The conversation after an answer: the question, the answer, and the tool's result. */
    private static ObjectNode followUp(ObjectNode answer) {
        ObjectNode request = JSON.createObjectNode();
        request.put("model", "claude-sonnet-5-5");
        request.put("max_tokens", 100);
        var messages = request.putArray("messages");
        messages.addObject().put("role", "user").put("content", "How was yesterday?");
        ObjectNode assistant = messages.addObject();
        assistant.put("role", "assistant");
        assistant.set("content", answer.get("content"));
        ObjectNode user = messages.addObject();
        user.put("role", "user");
        String id = answer.get("content")
                .valueStream()
                .filter(b -> b.get("type").asString().equals("tool_use"))
                .findFirst()
                .orElseThrow()
                .get("id")
                .asString();
        ObjectNode result = user.putArray("content").addObject();
        result.put("type", "tool_result");
        result.put("tool_use_id", id);
        result.put("content", "{\"steps\": 9000}");
        return request;
    }
}
