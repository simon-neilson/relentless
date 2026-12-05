package app.relentless.support;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks every JSON response in the integration tests against the committed {@code openapi.json}.
 *
 * <p>The spec lists the properties a response always has. The app and web clients are generated from
 * it and trust it: a required property arrives as a non-null field, so a {@code null} the spec didn't
 * allow would crash the app when it reads the response. Every successful JSON response a test gets is
 * walked against its operation's schema, and the test fails on a required property that is missing,
 * or null without being nullable. Mark such a field {@code @Schema(nullable = true)}, then regenerate
 * the spec and the clients.
 */
@TestConfiguration(proxyBeanMethods = false)
public class ResponsesMatchTheSpec {

    /** The committed copy. Tests run in {@code backend/}. */
    private static final Path SPEC = Path.of("openapi.json");

    @Bean
    MockMvcBuilderCustomizer responsesMatchTheSpec(JsonMapper json) {
        Checker checker = new Checker(json.readTree(read()), json);
        return builder -> builder.alwaysDo(checker::check);
    }

    private static String read() {
        try {
            return Files.readString(SPEC);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Can't read " + SPEC.toAbsolutePath(), e);
        }
    }

    /** Walks responses against the spec. */
    static final class Checker {

        private final JsonNode schemas;
        private final JsonMapper json;
        private final List<Route> routes = new ArrayList<>();

        Checker(JsonNode spec, JsonMapper json) {
            this.schemas = spec.path("components").path("schemas");
            this.json = json;
            for (Map.Entry<String, JsonNode> path : spec.path("paths").properties()) {
                for (Map.Entry<String, JsonNode> operation : path.getValue().properties()) {
                    routes.add(new Route(operation.getKey().toUpperCase(), path.getKey(), operation.getValue()));
                }
            }
            // A literal segment beats a template: /goals/past before /goals/{id}.
            routes.sort(Comparator.comparingInt(Route::templates));
        }

        void check(MvcResult result) throws Exception {
            MockHttpServletRequest request = result.getRequest();
            MockHttpServletResponse response = result.getResponse();
            String type = response.getContentType();
            int status = response.getStatus();
            if (status < 200 || status >= 300 || type == null || !type.startsWith("application/json")) {
                return;
            }
            String body = response.getContentAsString();
            if (body.isEmpty()) {
                return;
            }
            JsonNode schema = responseSchema(request.getMethod(), request.getRequestURI(), status);
            if (schema == null) {
                return;
            }
            List<String> problems = new ArrayList<>();
            walk(json.readTree(body), schema, "$", problems);
            if (!problems.isEmpty()) {
                throw new AssertionError("The response to " + request.getMethod() + " " + request.getRequestURI()
                        + " doesn't match openapi.json:\n  " + String.join("\n  ", problems)
                        + "\nMark a field that can be null @Schema(nullable = true), then regenerate the spec.");
            }
        }

        private JsonNode responseSchema(String method, String uri, int status) {
            for (Route route : routes) {
                if (route.method.equals(method) && route.pattern.matcher(uri).matches()) {
                    JsonNode responses = route.operation.path("responses");
                    JsonNode answer = responses.has(String.valueOf(status))
                            ? responses.get(String.valueOf(status))
                            : responses.path("default");
                    for (JsonNode media : answer.path("content")) {
                        if (media.has("schema")) {
                            return media.get("schema");
                        }
                    }
                    return null;
                }
            }
            return null;
        }

        private void walk(JsonNode value, JsonNode schema, String where, List<String> problems) {
            if (value == null || value.isNull()) {
                return;
            }
            String name = null;
            if (schema.has("$ref")) {
                String ref = schema.get("$ref").asString();
                name = ref.substring(ref.lastIndexOf('/') + 1);
                schema = schemas.path(name);
            }
            if (value.isObject()) {
                JsonNode properties = schema.path("properties");
                for (JsonNode required : schema.path("required")) {
                    String property = required.asString();
                    JsonNode field = value.get(property);
                    if (field == null) {
                        problems.add(where + "." + property + " is missing" + in(name));
                    } else if (field.isNull() && !nullable(properties.path(property))) {
                        problems.add(where + "." + property + " is null" + in(name));
                    }
                }
                for (Map.Entry<String, JsonNode> field : value.properties()) {
                    JsonNode property = properties.get(field.getKey());
                    if (property != null) {
                        walk(field.getValue(), property, where + "." + field.getKey(), problems);
                    } else if (schema.path("additionalProperties").isObject()) {
                        walk(
                                field.getValue(),
                                schema.get("additionalProperties"),
                                where + "." + field.getKey(),
                                problems);
                    }
                }
            } else if (value.isArray() && schema.has("items")) {
                for (int i = 0; i < value.size(); i++) {
                    walk(value.get(i), schema.get("items"), where + "[" + i + "]", problems);
                }
            }
        }

        private static String in(String schema) {
            return schema == null ? "" : " (" + schema + ")";
        }

        private static boolean nullable(JsonNode property) {
            JsonNode type = property.path("type");
            if (property.path("nullable").asBoolean(false) || "null".equals(type.asString(""))) {
                return true;
            }
            for (JsonNode each : type) {
                if ("null".equals(each.asString())) {
                    return true;
                }
            }
            // No type and no reference: any value, null included.
            return !property.has("type") && !property.has("$ref");
        }
    }

    private record Route(String method, Pattern pattern, int templates, JsonNode operation) {

        private static final Pattern TEMPLATE = Pattern.compile("\\{[^/}]+}");

        Route(String method, String path, JsonNode operation) {
            this(method, toPattern(path), (int) TEMPLATE.matcher(path).results().count(), operation);
        }

        private static Pattern toPattern(String path) {
            StringBuilder regex = new StringBuilder();
            int at = 0;
            var matcher = TEMPLATE.matcher(path);
            while (matcher.find()) {
                regex.append(Pattern.quote(path.substring(at, matcher.start()))).append("[^/]+");
                at = matcher.end();
            }
            return Pattern.compile(
                    regex.append(Pattern.quote(path.substring(at))).toString());
        }
    }
}
