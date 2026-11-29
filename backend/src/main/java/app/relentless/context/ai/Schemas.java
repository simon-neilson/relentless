package app.relentless.context.ai;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the JSON schemas Claude's answers are held to. They keep to what structured outputs
 * support: every object closed, no numeric or string bounds.
 */
public final class Schemas {

    private Schemas() {}

    /** A closed object. Every property is required unless named in {@code optional}. */
    public static Map<String, Object> object(Map<String, Object> properties, String... optional) {
        List<String> skip = List.of(optional);
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put(
                "required",
                properties.keySet().stream().filter(k -> !skip.contains(k)).toList());
        schema.put("additionalProperties", false);
        return schema;
    }

    public static Map<String, Object> string(String description) {
        return described("string", description);
    }

    public static Map<String, Object> number(String description) {
        return described("number", description);
    }

    public static Map<String, Object> bool(String description) {
        return described("boolean", description);
    }

    public static Map<String, Object> oneOf(String description, String... values) {
        Map<String, Object> schema = described("string", description);
        schema.put("enum", List.of(values));
        return schema;
    }

    public static Map<String, Object> array(String description, Map<String, Object> items) {
        Map<String, Object> schema = described("array", description);
        schema.put("items", items);
        return schema;
    }

    /** Properties in the order given, which is the order Claude writes them in. */
    public static Map<String, Object> properties(Object... namesAndSchemas) {
        Map<String, Object> properties = new LinkedHashMap<>();
        for (int i = 0; i < namesAndSchemas.length; i += 2) {
            properties.put((String) namesAndSchemas[i], namesAndSchemas[i + 1]);
        }
        return properties;
    }

    private static Map<String, Object> described(String type, String description) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", type);
        if (description != null && !description.isEmpty()) {
            schema.put("description", description);
        }
        return schema;
    }
}
