package app.relentless.common.crypto;

import java.util.List;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** A list of strings kept as a JSON array inside a sealed value. */
final class StringLists {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};

    private StringLists() {}

    static String format(Object strings) {
        return JSON.writeValueAsString(strings);
    }

    static Object parse(String text) {
        return strings(text);
    }

    static List<String> strings(String text) {
        return JSON.readValue(text, STRINGS);
    }
}
