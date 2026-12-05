package app.relentless.ownai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The OpenAI Chat Completions API, which Google's Gemini compatibility layer and self-hosted
 * servers (Ollama, vLLM, LM Studio) speak (ADR 0013). Anything a provider adds to a tool call, such
 * as Gemini's thought signature in {@code extra_content}, is carried in the conversation and given
 * back with that call (FR-OWN-10).
 */
final class OpenAiChatFormat implements WireFormat {

    static final String EXTRA = "extra";

    @Override
    public ProviderRequest request(Target target, JsonNode request, Map<String, String> headers) {
        ProviderCatalogue.Provider provider = target.provider();
        ObjectNode body = Translation.NODES.objectNode();
        body.put("model", target.model());
        body.put("stream", false);
        if (request.has("max_tokens")) {
            body.put("max_tokens", request.get("max_tokens").asLong());
        }
        ArrayNode messages = body.putArray("messages");

        String system = Translation.system(request);
        JsonNode schema = Translation.answerSchema(request);
        if (schema != null) {
            JsonNode cleaned = Translation.dropKeywords(schema, provider.schemaDropSet());
            if (target.abilities().structured()) {
                ObjectNode format = body.putObject("response_format");
                format.put("type", "json_schema");
                ObjectNode named = format.putObject("json_schema");
                named.put("name", "answer");
                named.set("schema", cleaned);
                named.put("strict", false);
            } else {
                system = system + "\n\n" + Translation.schemaInstruction(cleaned);
            }
        }
        if (!system.isBlank()) {
            ObjectNode message = messages.addObject();
            message.put("role", "system");
            message.put("content", system);
        }

        String effort = Translation.effort(request);
        if (effort != null && provider.effort() == ProviderCatalogue.Effort.REASONING) {
            body.put("reasoning_effort", effort);
        }

        for (JsonNode message : request.path("messages")) {
            if ("assistant".equals(message.path("role").asString())) {
                assistant(target, message.path("content"), messages);
            } else {
                user(message.path("content"), messages);
            }
        }

        if (request.path("tools").size() > 0) {
            ArrayNode tools = body.putArray("tools");
            for (JsonNode tool : request.path("tools")) {
                if (!tool.has("input_schema")) {
                    continue;
                }
                ObjectNode fn = tools.addObject();
                fn.put("type", "function");
                ObjectNode def = fn.putObject("function");
                def.put("name", tool.path("name").asString());
                if (tool.has("description")) {
                    def.put("description", tool.path("description").asString());
                }
                def.set("parameters", Translation.dropKeywords(tool.get("input_schema"), provider.schemaDropSet()));
            }
            JsonNode choice = request.path("tool_choice");
            switch (choice.path("type").asString("auto")) {
                case "any" -> body.put("tool_choice", "required");
                case "none" -> body.put("tool_choice", "none");
                case "tool" -> {
                    ObjectNode named = body.putObject("tool_choice");
                    named.put("type", "function");
                    named.putObject("function").put("name", choice.path("name").asString());
                }
                default -> body.put("tool_choice", "auto");
            }
        }
        return new ProviderRequest(target.resolve("/chat/completions"), authHeaders(target), body);
    }

    private static void user(JsonNode content, ArrayNode messages) {
        if (content.isString()) {
            ObjectNode message = messages.addObject();
            message.put("role", "user");
            message.put("content", content.stringValue());
            return;
        }
        ArrayNode parts = Translation.NODES.arrayNode();
        List<JsonNode> toolImages = new ArrayList<>();
        for (JsonNode block : content) {
            switch (block.path("type").asString()) {
                case "text" -> parts.add(textPart(block.path("text").asString()));
                case "image" -> parts.add(imagePart(block));
                case "document" -> {
                    String text = Translation.documentText(block);
                    if (text != null) {
                        parts.add(textPart(text));
                    }
                }
                case "tool_result" -> {
                    ObjectNode tool = messages.addObject();
                    tool.put("role", "tool");
                    tool.put(
                            "tool_call_id",
                            Translation.toolId(block.path("tool_use_id").asString()));
                    tool.put("content", Translation.toolResultText(block));
                    toolImages.addAll(Translation.toolResultImages(block));
                }
                default -> {}
            }
        }
        // A tool message holds text only, so images a tool returned follow as the person's message.
        if (!toolImages.isEmpty()) {
            parts.insert(0, textPart("The images the tool returned:"));
            for (int i = 0; i < toolImages.size(); i++) {
                parts.insert(i + 1, imagePart(toolImages.get(i)));
            }
        }
        if (parts.isEmpty()) {
            return;
        }
        ObjectNode message = messages.addObject();
        message.put("role", "user");
        boolean textOnly = true;
        for (JsonNode part : parts) {
            textOnly &= "text".equals(part.path("type").asString());
        }
        if (textOnly) {
            List<String> texts = new ArrayList<>();
            parts.forEach(p -> texts.add(p.path("text").asString()));
            message.put("content", String.join("\n\n", texts));
        } else {
            message.set("content", parts);
        }
    }

    private static void assistant(Target target, JsonNode content, ArrayNode messages) {
        ObjectNode message = Translation.NODES.objectNode();
        message.put("role", "assistant");
        if (content.isString()) {
            message.put("content", content.stringValue());
            messages.add(message);
            return;
        }
        List<String> texts = new ArrayList<>();
        ArrayNode calls = Translation.NODES.arrayNode();
        Map<String, JsonNode> extras = new LinkedHashMap<>();
        for (JsonNode block : content) {
            JsonNode extra = Translation.carriedState(block, target.provider().id(), EXTRA);
            if (extra != null) {
                extras.put(extra.path("id").asString(), extra.path("extra_content"));
            }
        }
        for (JsonNode block : content) {
            switch (block.path("type").asString()) {
                case "text" -> texts.add(block.path("text").asString());
                case "tool_use" -> {
                    String id = Translation.toolId(block.path("id").asString());
                    ObjectNode call = calls.addObject();
                    call.put("id", id);
                    call.put("type", "function");
                    ObjectNode fn = call.putObject("function");
                    fn.put("name", block.path("name").asString());
                    fn.put("arguments", Translation.JSON.writeValueAsString(block.path("input")));
                    if (extras.containsKey(id)) {
                        call.set("extra_content", extras.get(id));
                    }
                }
                default -> {}
            }
        }
        if (texts.isEmpty() && calls.isEmpty()) {
            return;
        }
        if (texts.isEmpty()) {
            message.putNull("content");
        } else {
            message.put("content", String.join("\n\n", texts));
        }
        if (!calls.isEmpty()) {
            message.set("tool_calls", calls);
        }
        messages.add(message);
    }

    private static ObjectNode textPart(String text) {
        ObjectNode part = Translation.NODES.objectNode();
        part.put("type", "text");
        part.put("text", text);
        return part;
    }

    private static ObjectNode imagePart(JsonNode block) {
        ObjectNode part = Translation.NODES.objectNode();
        part.put("type", "image_url");
        part.putObject("image_url").put("url", Translation.imageUrl(block));
        return part;
    }

    @Override
    public ObjectNode answer(Target target, JsonNode answer) {
        JsonNode choice = answer.path("choices").path(0);
        JsonNode message = choice.path("message");
        ArrayNode content = Translation.NODES.arrayNode();
        String text = textOf(message.path("content"));
        if (!text.isEmpty()) {
            content.add(Translation.text(text));
        }
        boolean calls = false;
        for (JsonNode call : message.path("tool_calls")) {
            calls = true;
            ObjectNode use = Translation.toolUse(
                    call.path("id").asString(null),
                    call.path("function").path("name").asString(),
                    Translation.arguments(
                            call.path("function").path("arguments").asString(null)));
            if (call.hasNonNull("extra_content")) {
                ObjectNode extra = Translation.NODES.objectNode();
                extra.put("id", use.path("id").asString());
                extra.set("extra_content", call.get("extra_content"));
                content.add(Translation.carried(target.provider().id(), EXTRA, extra));
            }
            content.add(use);
        }
        String finish = choice.path("finish_reason").asString("stop");
        String stop;
        if (message.hasNonNull("refusal") || "content_filter".equals(finish)) {
            stop = "refusal";
        } else if (calls) {
            stop = "tool_use";
        } else if ("length".equals(finish)) {
            stop = "max_tokens";
        } else {
            stop = "end_turn";
        }
        JsonNode usage = answer.path("usage");
        long cached = usage.path("prompt_tokens_details").path("cached_tokens").asLong(0);
        return Translation.message(
                target,
                content,
                stop,
                usage.path("prompt_tokens").asLong(0) - cached,
                usage.path("completion_tokens").asLong(0),
                cached);
    }

    private static String textOf(JsonNode content) {
        if (content.isString()) {
            return content.stringValue();
        }
        StringBuilder text = new StringBuilder();
        for (JsonNode part : content) {
            if ("text".equals(part.path("type").asString())) {
                text.append(part.path("text").asString(""));
            }
        }
        return text.toString();
    }

    @Override
    public String modelsPath() {
        return "/models";
    }

    @Override
    public Map<String, String> authHeaders(Target target) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (target.key() != null) {
            headers.put("Authorization", "Bearer " + target.key());
        }
        return headers;
    }
}
