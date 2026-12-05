package app.relentless.settings;

import app.relentless.common.db.RowLevelSecurity;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * User settings (FR-SET-01, FR-SET-02). Defaults come from {@link SettingsCatalog}; the database
 * holds only the values a user has changed.
 */
@Service
public class SettingsService {

    private final SettingRepository settings;
    private final SettingsCatalog catalog;
    private final RowLevelSecurity rowLevelSecurity;
    private final JsonMapper json;
    private final ApplicationEventPublisher events;

    SettingsService(
            SettingRepository settings,
            SettingsCatalog catalog,
            RowLevelSecurity rowLevelSecurity,
            JsonMapper json,
            ApplicationEventPublisher events) {
        this.settings = settings;
        this.catalog = catalog;
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public SettingsApi.SettingsResponse get(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return response(userId);
    }

    /**
     * As {@link #get}, under the binding the caller's transaction already has: the user's own, or a
     * share a manager reads through (FR-SHR-07), which it never widens.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public SettingsApi.SettingsResponse getBound(UUID userId) {
        return response(userId);
    }

    /**
     * Applies a JSON merge patch: each key sets that setting, and null puts it back to the default.
     * Nothing changes unless every entry is valid.
     */
    @Transactional
    public SettingsApi.SettingsResponse update(UUID userId, Map<String, JsonNode> changes) {
        rowLevelSecurity.bindUser(userId);
        List<Map<String, String>> errors = new ArrayList<>();
        changes.forEach((key, value) -> {
            if (value == null || value.isNull()) {
                return;
            }
            catalog.find(key)
                    .ifPresentOrElse(
                            definition -> definition
                                    .problemWith(value)
                                    .ifPresent(problem -> errors.add(Map.of("field", key, "message", problem))),
                            () -> errors.add(Map.of("field", key, "message", "is not a setting")));
        });
        if (!errors.isEmpty()) {
            throw new InvalidSettingsException(errors);
        }

        Map<String, Setting> stored = overrides(userId);
        changes.forEach((key, value) -> {
            Setting existing = stored.get(key);
            if (value == null || value.isNull()) {
                if (existing != null) {
                    settings.delete(existing);
                }
            } else if (existing != null) {
                existing.setValue(json.writeValueAsString(value));
            } else {
                settings.save(new Setting(UUID.randomUUID(), userId, key, json.writeValueAsString(value)));
            }
        });
        settings.flush();
        if (!changes.isEmpty()) {
            events.publishEvent(new SettingsChangedEvent(userId, changes.keySet()));
        }
        return response(userId);
    }

    /** The value in effect for one setting, for use inside a transaction already bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public JsonNode value(UUID userId, String key) {
        SettingDefinition definition =
                catalog.find(key).orElseThrow(() -> new IllegalArgumentException("Unknown setting " + key));
        return settings.findByUserIdAndKey(userId, key)
                .map(setting -> json.readTree(setting.getValue()))
                .orElse(definition.defaultValue());
    }

    /** The user's changed settings, keyed by setting key, for the data export. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Map<String, JsonNode> overriddenValues(UUID userId) {
        return overrides(userId).values().stream()
                .collect(Collectors.toMap(Setting::getKey, s -> json.readTree(s.getValue())));
    }

    private Map<String, Setting> overrides(UUID userId) {
        return settings.findByUserId(userId).stream().collect(Collectors.toMap(Setting::getKey, Function.identity()));
    }

    private SettingsApi.SettingsResponse response(UUID userId) {
        Map<String, Setting> stored = overrides(userId);
        List<SettingsApi.SettingValue> values = catalog.all().stream()
                .map(definition -> {
                    Setting override = stored.get(definition.key());
                    JsonNode value = override == null ? definition.defaultValue() : json.readTree(override.getValue());
                    return new SettingsApi.SettingValue(
                            definition.key(),
                            definition.type(),
                            value,
                            definition.defaultValue(),
                            override != null,
                            definition.min(),
                            definition.max(),
                            definition.choices(),
                            definition.nullable(),
                            definition.description(),
                            definition.title(),
                            definition.category(),
                            definition.level(),
                            definition.also(),
                            definition.clients(),
                            definition.home());
                })
                .toList();
        return new SettingsApi.SettingsResponse(catalog.version(), values);
    }
}
