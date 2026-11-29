package app.relentless.ai;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Each task's settings, changeable in the app without a release (FR-AI-01, FR-SET-03): the model,
 * effort, escalation model, context scope, output length and timeout, and whether it's on.
 * Defaults come from {@link TaskCatalogue}; only a user's changes are stored.
 */
@Service
public class AiSettingsService {

    static final int MIN_OUTPUT = 256;
    static final int MAX_OUTPUT = 64_000;
    static final int MIN_TIMEOUT = 5;
    static final int MAX_TIMEOUT = 600;
    private static final List<String> KEYS =
            List.of("model", "effort", "escalation", "maxOutputTokens", "timeoutSeconds", "enabled", "contextScope");

    private final AiTaskSettingRepository settings;
    private final TaskCatalogue tasks;
    private final ModelCatalogue models;
    private final RowLevelSecurity rowLevelSecurity;
    private final JsonMapper json;

    AiSettingsService(
            AiTaskSettingRepository settings,
            TaskCatalogue tasks,
            ModelCatalogue models,
            RowLevelSecurity rowLevelSecurity,
            JsonMapper json) {
        this.settings = settings;
        this.tasks = tasks;
        this.models = models;
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
    }

    public AiSettingsApi.ModelsResponse models() {
        return new AiSettingsApi.ModelsResponse(models.all().stream()
                .map(m -> new AiSettingsApi.ModelView(
                        m.id(),
                        m.label(),
                        m.prices().input(),
                        m.prices().output(),
                        m.prices().cacheWrite(),
                        m.prices().cacheRead(),
                        m.images(),
                        m.efforts()))
                .toList());
    }

    @Transactional(readOnly = true)
    public AiSettingsApi.TasksResponse list(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return new AiSettingsApi.TasksResponse(
                tasks.all().stream().map(t -> view(userId, t)).toList());
    }

    /**
     * Applies a JSON merge patch to one task's settings: each key sets it, and null puts it back to
     * the default. For escalation, "none" means no escalation.
     */
    @Transactional
    public AiSettingsApi.TaskSettingsView update(UUID userId, String task, Map<String, JsonNode> changes) {
        rowLevelSecurity.bindUser(userId);
        TaskCatalogue.TaskDefaults defaults = tasks.find(task).orElseThrow(() -> Problems.notFound("No such task"));
        AiTaskSetting row = settings.findByUserIdAndTask(userId, task)
                .orElseGet(() -> new AiTaskSetting(UUID.randomUUID(), userId, task, "{}"));
        ObjectNode overrides = (ObjectNode) json.readTree(row.getOverrides());
        for (Map.Entry<String, JsonNode> change : changes.entrySet()) {
            if (!KEYS.contains(change.getKey())) {
                throw Problems.badRequest(change.getKey() + " is not a task setting.");
            }
            if (change.getValue() == null || change.getValue().isNull()) {
                overrides.remove(change.getKey());
            } else {
                overrides.set(change.getKey(), change.getValue());
            }
        }
        TaskSettings merged = merge(defaults, overrides);
        check(merged);
        row.setOverrides(json.writeValueAsString(overrides));
        settings.saveAndFlush(row);
        return view(defaults, merged, overrides);
    }

    /** The settings in effect for a task, for callers in a transaction bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public TaskSettings settings(UUID userId, String task) {
        TaskCatalogue.TaskDefaults defaults =
                tasks.find(task).orElseThrow(() -> new IllegalArgumentException("Unknown task " + task));
        return merge(defaults, overrides(userId, task));
    }

    private AiSettingsApi.TaskSettingsView view(UUID userId, TaskCatalogue.TaskDefaults defaults) {
        ObjectNode overrides = overrides(userId, defaults.key());
        return view(defaults, merge(defaults, overrides), overrides);
    }

    private static AiSettingsApi.TaskSettingsView view(
            TaskCatalogue.TaskDefaults defaults, TaskSettings s, ObjectNode overrides) {
        return new AiSettingsApi.TaskSettingsView(
                s.task(),
                defaults.description(),
                s.model(),
                s.effort(),
                s.escalation(),
                s.maxOutputTokens(),
                s.timeoutSeconds(),
                s.enabled(),
                s.contextScope(),
                new ArrayList<>(overrides.propertyNames()));
    }

    private ObjectNode overrides(UUID userId, String task) {
        return settings.findByUserIdAndTask(userId, task)
                .map(s -> (ObjectNode) json.readTree(s.getOverrides()))
                .orElseGet(json::createObjectNode);
    }

    private TaskSettings merge(TaskCatalogue.TaskDefaults d, ObjectNode o) {
        String escalation = d.escalation();
        if (o.has("escalation")) {
            String value = o.get("escalation").asString();
            escalation = "none".equals(value) ? null : value;
        }
        List<String> scope = d.contextScope();
        if (o.has("contextScope")) {
            List<String> given = new ArrayList<>();
            o.get("contextScope").valueStream().forEach(v -> given.add(v.asString()));
            scope = given;
        }
        return new TaskSettings(
                d.key(),
                o.has("model") ? o.get("model").asString() : d.model(),
                o.has("effort") ? o.get("effort").asString() : d.effort(),
                escalation,
                o.has("maxOutputTokens") ? o.get("maxOutputTokens").asInt() : d.maxOutputTokens(),
                o.has("timeoutSeconds") ? o.get("timeoutSeconds").asInt() : d.timeoutSeconds(),
                !o.has("enabled") || o.get("enabled").asBoolean(),
                scope);
    }

    private void check(TaskSettings s) {
        ModelCatalogue.Model model =
                models.find(s.model()).orElseThrow(() -> Problems.badRequest("model is not in the catalogue."));
        if (s.escalation() != null && models.find(s.escalation()).isEmpty()) {
            throw Problems.badRequest("escalation is not in the catalogue; use \"none\" for no escalation.");
        }
        if (!model.efforts().contains(s.effort())) {
            throw Problems.badRequest("effort must be one of " + model.efforts() + " for " + model.id() + ".");
        }
        if (s.maxOutputTokens() < MIN_OUTPUT || s.maxOutputTokens() > MAX_OUTPUT) {
            throw Problems.badRequest("maxOutputTokens must be between " + MIN_OUTPUT + " and " + MAX_OUTPUT + ".");
        }
        if (s.timeoutSeconds() < MIN_TIMEOUT || s.timeoutSeconds() > MAX_TIMEOUT) {
            throw Problems.badRequest("timeoutSeconds must be between " + MIN_TIMEOUT + " and " + MAX_TIMEOUT + ".");
        }
        if (s.contextScope() != null && s.contextScope().size() > 50) {
            throw Problems.badRequest("contextScope lists at most 50 section types.");
        }
    }

    Map<String, TaskSettings> allSettings(UUID userId) {
        Map<String, TaskSettings> all = new LinkedHashMap<>();
        tasks.all().forEach(t -> all.put(t.key(), merge(t, overrides(userId, t.key()))));
        return all;
    }
}
