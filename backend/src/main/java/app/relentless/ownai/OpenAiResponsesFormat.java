package app.relentless.ownai;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * OpenAI's Responses API, which OpenAI and xAI both recommend (ADR 0013). Requests are never stored
 * by the provider ({@code store: false}, FR-OWN-08), so encrypted reasoning comes back with each
 * answer and is carried in the conversation for the next request.
 */
final class OpenAiResponsesFormat implements WireFormat {

    static final String REASONING = "reasoning";

    @Override
    public ProviderRequest request(Target target, JsonNode request, Map<String, String> headers) {
        ProviderCatalogue.Provider provider = target.provider();
        ObjectNode body = Translation.NODES.objectNode();
        body.put("model", target.model());
        body.put("store", false);
        body.putArray("include").add("reasoning.encrypted_content");
        if (request.has("max_tokens")) {
            body.put("max_output_tokens", request.get("max_tokens").asLong());
        }

        String instructions = Translation.system(request);
        JsonNode schema = Translation.answerSchema(request);
        if (schema != null) {
            JsonNode cleaned = Translation.dropKeywords(schema, provider.schemaDropSet());
            if (target.abilities().structured()) {
                ObjectNode format = body.putObject("text").putObject("format");
                format.put("type", "json_schema");
                format.put("name", "answer");
                format.set("schema", cleaned);
                format.put("strict", false);
            } else {
                instructions = instructions + "\n\n" + Translation.schemaInstruction(cleaned);
            }
        }
        if (!instructions.isBlank()) {
            body.put("instructions", instructions);
        }

        String effort = Translation.effort(request);
        if (effort != null && provider.effort() == ProviderCatalogue.Effort.REASONING) {
            body.putObject("reasoning").put("effort", effort);
        }

        ArrayNode input = body.putArray("input");
        for (JsonNode message : request.path("messages")) {
            if ("assistant".equals(message.path("role").asString())) {
                assistant(target, message.path("content"), input);
            } else {
                user(message.path("content"), input);
            }
        }

        if (request.path("tools").size() > 0) {
            ArrayNode tools = body.putArray("tools");
            for (JsonNode tool : request.path("tools")) {
                if (!tool.has("input_schema")) {
                    continue; // a server tool: none is used, and no other provider runs them
                }
                ObjectNode fn = tools.addObject();
                fn.put("type", "function");
                fn.put("name", tool.path("name").asString());
                if (tool.has("description")) {
                    fn.put("description", tool.path("description").asString());
                }
                fn.set("parameters", Translation.dropKeywords(tool.get("input_schema"), provider.schemaDropSet()));
                fn.put("strict", false);
            }
            toolChoice(request.path("tool_choice"), body);
        }
        return new ProviderRequest(target.resolve("/responses"), authHeaders(target), body);
    }

    private static void toolChoice(JsonNode choice, ObjectNode body) {
        switch (choice.path("type").asString("auto")) {
            case "any" -> body.put("tool_choice", "required");
            case "none" -> body.put("tool_choice", "none");
            case "tool" -> {
                ObjectNode named = body.putObject("tool_choice");
                named.put("type", "function");
                named.put("name", choice.path("name").asString());
            }
            default -> body.put("tool_choice", "auto");
        }
        if (choice.path("disable_parallel_tool_use").asBoolean(false)) {
            body.put("parallel_tool_calls", false);
        }
    }

    private static void user(JsonNode content, ArrayNode input) {
        ArrayNode parts = Translation.NODES.arrayNode();
        if (content.isString()) {
            parts.add(inputText(content.stringValue()));
        }
        for (JsonNode block : content.isArray() ? content : Translation.NODES.arrayNode()) {
            switch (block.path("type").asString()) {
                case "text" -> parts.add(inputText(block.path("text").asString()));
                case "image" -> parts.add(inputImage(block));
                case "document" -> {
                    String text = Translation.documentText(block);
                    if (text != null) {
                        parts.add(inputText(text));
                    } else {
                        ObjectNode file = parts.addObject();
                        file.put("type", "input_file");
                        file.put("filename", block.path("title").asString("document") + ".pdf");
                        file.put(
                                "file_data",
                                "data:"
                                        + block.path("source")
                                                .path("media_type")
                                                .asString("application/pdf") + ";base64,"
                                        + block.path("source").path("data").asString());
                    }
                }
                case "tool_result" -> {
                    ObjectNode output = input.addObject();
                    output.put("type", "function_call_output");
                    output.put(
                            "call_id",
                            Translation.toolId(block.path("tool_use_id").asString()));
                    List<JsonNode> images = Translation.toolResultImages(block);
                    String text = Translation.toolResultText(block);
                    if (images.isEmpty()) {
                        output.put("output", text);
                    } else {
                        ArrayNode rich = output.putArray("output");
                        rich.add(inputText(text));
                        images.forEach(image -> rich.add(inputImage(image)));
                    }
                }
                default -> {}
            }
        }
        if (!parts.isEmpty()) {
            ObjectNode message = input.addObject();
            message.put("role", "user");
            message.set("content", parts);
        }
    }

    private static void assistant(Target target, JsonNode content, ArrayNode input) {
        if (content.isString()) {
            assistantText(content.stringValue(), input);
            return;
        }
        for (JsonNode block : content) {
            switch (block.path("type").asString()) {
                case "text" -> assistantText(block.path("text").asString(), input);
                case "tool_use" -> {
                    ObjectNode call = input.addObject();
                    call.put("type", "function_call");
                    call.put("call_id", Translation.toolId(block.path("id").asString()));
                    call.put("name", block.path("name").asString());
                    call.put("arguments", Translation.JSON.writeValueAsString(block.path("input")));
                }
                case "redacted_thinking" -> {
                    JsonNode reasoning =
                            Translation.carriedState(block, target.provider().id(), REASONING);
                    if (reasoning != null) {
                        input.add(reasoning);
                    }
                }
                default -> {} // thinking from another AI stays with it (FR-OWN-10)
            }
        }
    }

    private static void assistantText(String text, ArrayNode input) {
        if (text.isEmpty()) {
            return;
        }
        ObjectNode message = input.addObject();
        message.put("role", "assistant");
        message.put("content", text);
    }

    private static ObjectNode inputText(String text) {
        ObjectNode part = Translation.NODES.objectNode();
        part.put("type", "input_text");
        part.put("text", text);
        return part;
    }

    private static ObjectNode inputImage(JsonNode block) {
        ObjectNode part = Translation.NODES.objectNode();
        part.put("type", "input_image");
        part.put("image_url", Translation.imageUrl(block));
        return part;
    }

    @Override
    public ObjectNode answer(Target target, JsonNode answer) {
        ArrayNode content = Translation.NODES.arrayNode();
        boolean calls = false;
        boolean refused = false;
        for (JsonNode item : answer.path("output")) {
            switch (item.path("type").asString()) {
                case "reasoning" -> {
                    if (item.hasNonNull("encrypted_content")) {
                        ObjectNode kept = Translation.NODES.objectNode();
                        kept.put("type", "reasoning");
                        if (item.has("id")) {
                            kept.set("id", item.get("id"));
                        }
                        kept.set("summary", item.has("summary") ? item.get("summary") : Translation.NODES.arrayNode());
                        kept.set("encrypted_content", item.get("encrypted_content"));
                        content.add(Translation.carried(target.provider().id(), REASONING, kept));
                    }
                }
                case "message" -> {
                    for (JsonNode part : item.path("content")) {
                        switch (part.path("type").asString()) {
                            case "output_text" -> {
                                String text = part.path("text").asString("");
                                if (!text.isEmpty()) {
                                    content.add(Translation.text(text));
                                }
                            }
                            case "refusal" -> refused = true;
                            default -> {}
                        }
                    }
                }
                case "function_call" -> {
                    calls = true;
                    content.add(Translation.toolUse(
                            item.path("call_id").asString(item.path("id").asString(null)),
                            item.path("name").asString(),
                            Translation.arguments(item.path("arguments").asString(null))));
                }
                default -> {}
            }
        }
        String stop;
        if (refused) {
            stop = "refusal";
        } else if (calls) {
            stop = "tool_use";
        } else if ("incomplete".equals(answer.path("status").asString())
                && "max_output_tokens"
                        .equals(answer.path("incomplete_details").path("reason").asString())) {
            stop = "max_tokens";
        } else if ("content_filter"
                .equals(answer.path("incomplete_details").path("reason").asString())) {
            stop = "refusal";
        } else {
            stop = "end_turn";
        }
        JsonNode usage = answer.path("usage");
        long cached = usage.path("input_tokens_details").path("cached_tokens").asLong(0);
        return Translation.message(
                target,
                content,
                stop,
                usage.path("input_tokens").asLong(0) - cached,
                usage.path("output_tokens").asLong(0),
                cached);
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
