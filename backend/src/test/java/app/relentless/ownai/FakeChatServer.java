package app.relentless.ownai;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * A self-hosted model that speaks the OpenAI Chat Completions API, on this machine, for tests
 * (FR-OWN-01). It passes the ability check when {@link #usesTools} is on, and logs a flat white when
 * the app's test tool is offered. Made-up figures.
 */
final class FakeChatServer implements AutoCloseable {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpServer server;
    final List<JsonNode> requests = new CopyOnWriteArrayList<>();
    volatile boolean usesTools = true;
    volatile int failWith = 0;

    FakeChatServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/v1/chat/completions", exchange -> {
            JsonNode request = JSON.readTree(exchange.getRequestBody().readAllBytes());
            requests.add(request);
            byte[] body = failWith == 0
                    ? JSON.writeValueAsBytes(answer(request))
                    : "{\"error\":{\"message\":\"no\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(failWith == 0 ? 200 : failWith, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    private ObjectNode answer(JsonNode request) {
        JsonNode messages = request.path("messages");
        JsonNode last = messages.get(messages.size() - 1);
        List<String> tools = request.path("tools")
                .valueStream()
                .map(t -> t.path("function").path("name").asString())
                .toList();
        if ("tool".equals(last.path("role").asString())) {
            String result = last.path("content").asString();
            return text(result.contains("4817") ? "The number is 4817." : "Logged it on your own AI.");
        }
        if (usesTools && tools.contains("get_test_number")) {
            return call("get_test_number", "{\"label\":\"alpha\"}");
        }
        if (usesTools && tools.contains("test_log_food")) {
            return call("test_log_food", "{\"description\":\"a flat white\",\"kcal\":120}");
        }
        if (last.path("content").isArray() && last.path("content").toString().contains("image_url")) {
            return text("Red");
        }
        if (request.has("response_format")) {
            return text("{\"colour\":\"blue\"}");
        }
        return text("ready");
    }

    private static ObjectNode text(String text) {
        ObjectNode answer = envelope("stop");
        ObjectNode message = (ObjectNode) answer.path("choices").get(0).path("message");
        message.put("content", text);
        return answer;
    }

    private static ObjectNode call(String name, String arguments) {
        ObjectNode answer = envelope("tool_calls");
        ObjectNode message = (ObjectNode) answer.path("choices").get(0).path("message");
        message.putNull("content");
        ArrayNode calls = message.putArray("tool_calls");
        ObjectNode call = calls.addObject();
        call.put("id", "call_" + System.nanoTime());
        call.put("type", "function");
        call.putObject("function").put("name", name).put("arguments", arguments);
        return answer;
    }

    private static ObjectNode envelope(String finish) {
        ObjectNode answer = JsonNodeFactory.instance.objectNode();
        answer.put("id", "chatcmpl-test");
        answer.put("object", "chat.completion");
        ObjectNode choice = answer.putArray("choices").addObject();
        choice.put("index", 0);
        choice.put("finish_reason", finish);
        choice.putObject("message").put("role", "assistant");
        ObjectNode usage = answer.putObject("usage");
        usage.put("prompt_tokens", 100);
        usage.put("completion_tokens", 20);
        return answer;
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
