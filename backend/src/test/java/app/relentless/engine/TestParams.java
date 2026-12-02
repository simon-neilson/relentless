package app.relentless.engine;

import app.relentless.settings.SettingDefinition;
import app.relentless.settings.SettingsCatalog;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** Engine parameters for tests, from the real defaults in settings/defaults.yml (P1). */
final class TestParams {

    private static final Map<String, Object> DEFAULTS = readDefaults();

    private TestParams() {}

    static EngineParams defaults() {
        return EngineParams.from(DEFAULTS);
    }

    /** The defaults with some settings changed. Pairs of key and value; a null value unsets. */
    static EngineParams with(Object... keysAndValues) {
        Map<String, Object> changes = new HashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            changes.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return defaults().with(changes);
    }

    static Map<String, Object> defaultValues() {
        return DEFAULTS;
    }

    private static Map<String, Object> readDefaults() {
        SettingsCatalog catalog = new SettingsCatalog();
        Map<String, Object> values = new LinkedHashMap<>();
        for (String key : EngineParams.KEYS) {
            SettingDefinition definition = catalog.find(key).orElseThrow();
            values.put(key, plain(definition.defaultValue()));
        }
        return values;
    }

    private static Object plain(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isIntegralNumber()) {
            return node.intValue();
        }
        if (node.isNumber()) {
            return node.doubleValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        return node.stringValue();
    }
}
