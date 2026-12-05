package app.relentless.stats;

import app.relentless.engine.EngineParams;
import app.relentless.settings.SettingsApi;
import app.relentless.settings.SettingsService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * The engine parameters in effect for a user: their settings, over the defaults in {@code
 * settings/defaults.yml} (P1, FR-SET-02). Also names each parameter set by a hash of its values, so
 * every result can record the set it used (FR-ENG-04).
 */
@Component
public class EngineSettings {

    private final SettingsService settings;

    EngineSettings(SettingsService settings) {
        this.settings = settings;
    }

    /** The user's parameter set, inside a transaction already bound to them. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public EngineParams forUser(UUID userId) {
        Map<String, Object> values = new HashMap<>();
        for (SettingsApi.SettingValue setting : settings.getBound(userId).settings()) {
            if (EngineParams.KEYS.contains(setting.key())) {
                values.put(setting.key(), plain(setting.value()));
            }
        }
        return EngineParams.from(values);
    }

    /** The settings the movement measures read (FR-ACT-06), inside a transaction bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public MovementSettings movement(UUID userId) {
        Map<String, Object> values = new HashMap<>();
        for (SettingsApi.SettingValue setting : settings.getBound(userId).settings()) {
            if (setting.key().startsWith("activity.")) {
                values.put(setting.key(), plain(setting.value()));
            }
        }
        return new MovementSettings(
                whole(values, "activity.activeHourSteps"),
                whole(values, "activity.wakingFromHour"),
                whole(values, "activity.wakingToHour"));
    }

    private static int whole(Map<String, Object> values, String key) {
        if (!(values.get(key) instanceof Number number)) {
            throw new IllegalStateException("Missing setting " + key);
        }
        return number.intValue();
    }

    /**
     * What the movement measures read from settings (FR-ACT-06).
     *
     * @param activeHourSteps steps that make an hour active
     * @param wakingFromHour the waking day's first hour, on a day with no sleep recorded
     * @param wakingToHour the hour after its last, on a night with no sleep recorded
     */
    public record MovementSettings(int activeHourSteps, int wakingFromHour, int wakingToHour) {}

    /** Each engine setting's description, from the defaults file, for Show the working. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<String, String> descriptions(UUID userId) {
        Map<String, String> descriptions = new HashMap<>();
        for (SettingsApi.SettingValue setting : settings.getBound(userId).settings()) {
            if (EngineParams.KEYS.contains(setting.key())) {
                descriptions.put(setting.key(), setting.description());
            }
        }
        return descriptions;
    }

    /**
     * A short, stable name for a parameter set: the first 16 hex digits of a SHA-256 of its values in
     * {@link EngineParams#KEYS} order. 7700 and 7700.0 hash the same.
     */
    public static String hash(EngineParams params) {
        StringBuilder canonical = new StringBuilder();
        params.asSettings()
                .forEach((key, value) -> canonical
                        .append(key)
                        .append('=')
                        .append(canonical(value))
                        .append('\n'));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    /** A setting value as a plain number, string or null. */
    static Object plain(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isNull()) {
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
        return value;
    }

    private static String canonical(Object value) {
        if (value instanceof Number number) {
            return new BigDecimal(number.toString()).stripTrailingZeros().toPlainString();
        }
        return String.valueOf(value);
    }
}
