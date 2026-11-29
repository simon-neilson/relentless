package app.relentless.ai;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builds tool input schemas as plain maps. Every object is closed ({@code additionalProperties:
 * false}) for strict tool use (§6.4). Bounds are checked by the services, not the schema.
 */
public final class ToolSchemas {

    private ToolSchemas() {}

    /** An object with these properties, of which {@code required} must be present. */
    public static Map<String, Object> object(Map<String, Object> properties, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        schema.put("additionalProperties", false);
        return schema;
    }

    public static Map<String, Object> string(String description) {
        return Map.of("type", "string", "description", description);
    }

    public static Map<String, Object> nullableString(String description) {
        return Map.of("type", List.of("string", "null"), "description", description);
    }

    public static Map<String, Object> number(String description) {
        return Map.of("type", "number", "description", description);
    }

    public static Map<String, Object> nullableNumber(String description) {
        return Map.of("type", List.of("number", "null"), "description", description);
    }

    public static Map<String, Object> integer(String description) {
        return Map.of("type", "integer", "description", description);
    }

    public static Map<String, Object> nullableInteger(String description) {
        return Map.of("type", List.of("integer", "null"), "description", description);
    }

    public static Map<String, Object> bool(String description) {
        return Map.of("type", "boolean", "description", description);
    }

    public static Map<String, Object> oneOf(String description, List<String> values) {
        return Map.of("type", "string", "enum", values, "description", description);
    }

    public static Map<String, Object> nullableOneOf(String description, List<String> values) {
        java.util.ArrayList<Object> withNull = new java.util.ArrayList<>(values);
        withNull.add(null);
        return Map.of("type", List.of("string", "null"), "enum", withNull, "description", description);
    }

    public static Map<String, Object> array(String description, Map<String, Object> items) {
        return Map.of("type", "array", "items", items, "description", description);
    }

    /** Properties in the order given. */
    @SafeVarargs
    public static Map<String, Object> properties(Map.Entry<String, Object>... entries) {
        Map<String, Object> properties = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : entries) {
            properties.put(e.getKey(), e.getValue());
        }
        return properties;
    }

    public static Map.Entry<String, Object> prop(String name, Map<String, Object> schema) {
        return Map.entry(name, schema);
    }

    private static final Set<String> UNSUPPORTED = Set.of(
            "minimum",
            "maximum",
            "exclusiveMinimum",
            "exclusiveMaximum",
            "multipleOf",
            "minLength",
            "maxLength",
            "maxItems");

    /**
     * A copy of a schema written for other uses, made fit for strict tool use: every object closed,
     * and the numeric and length bounds strict mode doesn't take left out. The services check them.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> strict(Map<String, Object> schema) {
        Map<String, Object> copy = new LinkedHashMap<>();
        schema.forEach((key, value) -> {
            if (UNSUPPORTED.contains(key)) {
                return;
            }
            if (key.equals("properties") && value instanceof Map<?, ?> properties) {
                Map<String, Object> strictProperties = new LinkedHashMap<>();
                ((Map<String, Object>) properties)
                        .forEach((name, property) -> strictProperties.put(name, strictValue(property)));
                copy.put(key, strictProperties);
            } else {
                copy.put(key, strictValue(value));
            }
        });
        if ("object".equals(copy.get("type"))) {
            copy.put("additionalProperties", false);
            copy.putIfAbsent("properties", Map.of());
            copy.putIfAbsent("required", List.of());
        }
        return copy;
    }

    @SuppressWarnings("unchecked")
    private static Object strictValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            return strict((Map<String, Object>) map);
        }
        if (value instanceof List<?> list) {
            return list.stream()
                    .map(item -> item == null ? null : strictValue(item))
                    .toList();
        }
        return value;
    }
}
