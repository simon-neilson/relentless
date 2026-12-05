package app.relentless.ai;

import app.relentless.context.SectionTemplates;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The AI tasks and their default settings (SPEC §6.2, FR-AI-01), from the versioned {@code
 * ai/tasks.yml}. Checked at start-up: every model must be in the catalogue, every effort one the
 * model accepts, and the tasks must be the ones context sections can feed.
 */
@Component
public final class TaskCatalogue {

    static final String RESOURCE = "ai/tasks.yml";

    private final Map<String, TaskDefaults> tasks;

    @Autowired
    public TaskCatalogue(ModelCatalogue models, SectionTemplates sections, TaskModelOverrides overrides) {
        this(new ClassPathResource(RESOURCE), models, sections.tasks(), overrides);
    }

    public TaskCatalogue(ModelCatalogue models, SectionTemplates sections) {
        this(models, sections, TaskModelOverrides.none(models));
    }

    TaskCatalogue(Resource resource, ModelCatalogue models, List<String> knownTasks) {
        this(resource, models, knownTasks, TaskModelOverrides.none(models));
    }

    TaskCatalogue(Resource resource, ModelCatalogue models, List<String> knownTasks, TaskModelOverrides overrides) {
        TasksFile file = read(resource);
        Map<String, TaskDefaults> byKey = new LinkedHashMap<>();
        for (TaskDefaults defaults : file.tasks()) {
            validate(defaults, models);
            TaskDefaults task = overrides
                    .model(defaults.key())
                    .map(model -> defaults.onModel(model, overrides.escalationFor(model, defaults.escalation())))
                    .orElse(defaults);
            validate(task, models);
            if (byKey.put(task.key(), task) != null) {
                throw new IllegalStateException("Duplicate task " + task.key() + " in " + RESOURCE);
            }
        }
        if (!byKey.keySet().equals(new java.util.LinkedHashSet<>(knownTasks))) {
            throw new IllegalStateException(RESOURCE + " must list exactly the tasks in context/section-templates.yml");
        }
        this.tasks = byKey;
    }

    public List<TaskDefaults> all() {
        return List.copyOf(tasks.values());
    }

    public Optional<TaskDefaults> find(String key) {
        return Optional.ofNullable(key == null ? null : tasks.get(key));
    }

    private static TasksFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder()
                    .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .build()
                    .readValue(in, TasksFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static void validate(TaskDefaults task, ModelCatalogue models) {
        String where = "Task " + task.key() + " in " + RESOURCE;
        ModelCatalogue.Model model = models.find(task.model())
                .orElseThrow(() -> new IllegalStateException(where + " names an unknown model"));
        if (task.escalation() != null && models.find(task.escalation()).isEmpty()) {
            throw new IllegalStateException(where + " names an unknown escalation model");
        }
        if (!model.efforts().contains(task.effort())) {
            throw new IllegalStateException(where + " uses an effort its model doesn't accept");
        }
        if (task.maxOutputTokens() < AiSettingsService.MIN_OUTPUT
                || task.maxOutputTokens() > AiSettingsService.MAX_OUTPUT) {
            throw new IllegalStateException(where + " has maxOutputTokens out of range");
        }
        if (task.timeoutSeconds() < AiSettingsService.MIN_TIMEOUT
                || task.timeoutSeconds() > AiSettingsService.MAX_TIMEOUT) {
            throw new IllegalStateException(where + " has timeoutSeconds out of range");
        }
    }

    /**
     * @param escalation the model a request moves to when it fails validation, isn't confident or
     *     is declined (FR-AI-03); null for none
     * @param contextScope the section types the task receives; null means each section's own task scope
     */
    public record TaskDefaults(
            String key,
            String description,
            String model,
            String effort,
            String escalation,
            int maxOutputTokens,
            int timeoutSeconds,
            List<String> contextScope) {

        /** The same task on another model (the operator's override, {@link TaskModelOverrides}). */
        TaskDefaults onModel(String newModel, String newEscalation) {
            return new TaskDefaults(
                    key, description, newModel, effort, newEscalation, maxOutputTokens, timeoutSeconds, contextScope);
        }
    }

    record TasksFile(int version, List<TaskDefaults> tasks) {}
}
