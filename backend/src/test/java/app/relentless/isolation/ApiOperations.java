package app.relentless.isolation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * Every operation in the app's OpenAPI document, and sample values that satisfy its schemas, so a
 * sweep can call each one without a hand-written case (TEST-STRATEGY §5.2). New endpoints join the
 * sweep on their own.
 */
final class ApiOperations {

    private static final Pattern PATH_PARAM = Pattern.compile("\\{(\\w+)}");
    private static final int MAX_DEPTH = 5;

    private final JsonNode spec;

    ApiOperations(JsonNode spec) {
        this.spec = spec;
    }

    /** One method on one path. */
    record Operation(String method, String path, JsonNode definition) {

        List<String> pathParams() {
            List<String> names = new ArrayList<>();
            Matcher m = PATH_PARAM.matcher(path);
            while (m.find()) {
                names.add(m.group(1));
            }
            return names;
        }

        boolean hasBody() {
            return definition.has("requestBody");
        }

        @Override
        public String toString() {
            return method.toUpperCase(Locale.ROOT) + " " + path;
        }
    }

    List<Operation> all() {
        List<Operation> ops = new ArrayList<>();
        JsonNode paths = spec.get("paths");
        for (String path : paths.propertyNames()) {
            JsonNode item = paths.get(path);
            for (String method : List.of("get", "post", "put", "patch", "delete")) {
                if (item.has(method)) {
                    ops.add(new Operation(method, path, item.get(method)));
                }
            }
        }
        return ops;
    }

    Optional<Operation> find(String method, String path) {
        return all().stream()
                .filter(op -> op.method().equals(method) && op.path().equals(path))
                .findFirst();
    }

    /** The schema of a path parameter, or an empty object when it isn't described. */
    JsonNode pathParamSchema(Operation op, String name) {
        for (JsonNode param : parameters(op)) {
            if ("path".equals(text(param, "in")) && name.equals(text(param, "name"))) {
                return resolve(param.path("schema"));
            }
        }
        return tools.jackson.databind.node.MissingNode.getInstance();
    }

    boolean isUuid(Operation op, String name) {
        return "uuid".equals(text(pathParamSchema(op, name), "format"));
    }

    /** Required query parameters, each with a sample value. */
    Map<String, String> requiredQuery(Operation op, Function<JsonNode, Object> leaf) {
        Map<String, String> query = new LinkedHashMap<>();
        for (JsonNode param : parameters(op)) {
            if ("query".equals(text(param, "in")) && param.path("required").asBoolean(false)) {
                query.put(text(param, "name"), String.valueOf(sample(param.path("schema"), leaf, 0)));
            }
        }
        return query;
    }

    /** A request body that satisfies the operation's schema, or null when it takes none. */
    Object body(Operation op, Function<JsonNode, Object> leaf) {
        if (!op.hasBody()) {
            return null;
        }
        JsonNode content = op.definition().path("requestBody").path("content");
        JsonNode media = content.has("application/json")
                ? content.get("application/json")
                : content.propertyNames().stream()
                        .findFirst()
                        .map(content::get)
                        .orElse(tools.jackson.databind.node.MissingNode.getInstance());
        Object body = sample(media.path("schema"), leaf, 0);
        return body == null ? Map.of() : body;
    }

    /**
     * A sample value for a schema: objects with their required properties, arrays with one item,
     * and leaves (strings, numbers, booleans) from {@code leaf}, which sees the resolved schema.
     */
    Object sample(JsonNode schema, Function<JsonNode, Object> leaf, int depth) {
        JsonNode s = resolve(schema);
        if (depth > MAX_DEPTH) {
            return null;
        }
        for (String combinator : List.of("oneOf", "anyOf", "allOf")) {
            if (s.has(combinator)) {
                for (JsonNode option : s.get(combinator)) {
                    if (!"null".equals(type(resolve(option)))) {
                        return sample(option, leaf, depth + 1);
                    }
                }
            }
        }
        String type = type(s);
        if ("object".equals(type) || (type == null && s.has("properties"))) {
            Map<String, Object> object = new LinkedHashMap<>();
            for (JsonNode required : s.path("required")) {
                String name = required.stringValue();
                Object value = sample(s.path("properties").path(name), leaf, depth + 1);
                if (value != null) {
                    object.put(name, value);
                }
            }
            return object;
        }
        if ("array".equals(type)) {
            Object item = sample(s.path("items"), leaf, depth + 1);
            return item == null ? List.of() : List.of(item);
        }
        return leaf.apply(s);
    }

    /** The schema's type, ignoring "null" in a type list. */
    static String type(JsonNode schema) {
        JsonNode type = schema.path("type");
        if (type.isArray()) {
            for (JsonNode t : type) {
                if (!"null".equals(t.stringValue())) {
                    return t.stringValue();
                }
            }
            return "null";
        }
        return type.isString() ? type.stringValue() : null;
    }

    JsonNode resolve(JsonNode schema) {
        JsonNode s = schema;
        while (s.has("$ref")) {
            String name = s.get("$ref").stringValue().substring("#/components/schemas/".length());
            s = spec.path("components").path("schemas").path(name);
        }
        return s;
    }

    private static List<JsonNode> parameters(Operation op) {
        List<JsonNode> params = new ArrayList<>();
        op.definition().path("parameters").forEach(params::add);
        return params;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isString() ? value.stringValue() : null;
    }
}
