package app.relentless.coach;

import app.relentless.ai.ModelCatalogue;
import app.relentless.ai.TaskModelOverrides;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.MapperFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The coaching tasks' settings, loaded at start-up from the versioned {@code coach/tasks.yml} rather
 * than Java constants (P1, FR-AI-01). A bad file stops the app from starting.
 */
@Component
public final class CoachTasks {

    static final String RESOURCE = "coach/tasks.yml";

    record TaskEntry(
            String key,
            String model,
            CoachTaskSettings.Effort effort,
            String contextScope,
            Long maxOutputTokens,
            Integer timeoutSeconds,
            Integer maxToolRounds,
            Integer maxCorrections,
            List<String> tools,
            String toolSet,
            CoachTaskSettings.RequiredChart requiredChart,
            String escalation) {}

    record TasksFile(int version, Map<String, List<String>> toolSets, List<TaskEntry> tasks) {}

    private final int version;
    private final Map<CoachTask, CoachTaskSettings> settings = new EnumMap<>(CoachTask.class);

    /** The defaults in {@code coach/tasks.yml}, with no operator overrides: for tests. */
    public CoachTasks() {
        this(new ClassPathResource(RESOURCE), null);
    }

    /**
     * The defaults with the operator's overrides applied (FR-AI-07). Every model, override and
     * escalation must be in the catalogue.
     */
    @Autowired
    public CoachTasks(ModelCatalogue models, TaskModelOverrides overrides) {
        this(new ClassPathResource(RESOURCE), models, overrides);
    }

    CoachTasks(Resource resource) {
        this(resource, null);
    }

    CoachTasks(Resource resource, ModelCatalogue models) {
        this(resource, models, models == null ? null : TaskModelOverrides.none(models));
    }

    private CoachTasks(Resource resource, ModelCatalogue models, TaskModelOverrides overrides) {
        TasksFile file = read(resource);
        for (TaskEntry entry : file.tasks()) {
            CoachTaskSettings defaults = check(entry, file.toolSets() == null ? Map.of() : file.toolSets());
            CoachTaskSettings task = overrides == null
                    ? defaults
                    : overrides
                            .model(defaults.task().key())
                            .map(model ->
                                    defaults.onModel(model, overrides.escalationFor(model, defaults.escalation())))
                            .orElse(defaults);
            if (models != null) {
                String where = "Task " + entry.key() + " in " + RESOURCE;
                if (models.find(task.model()).isEmpty()) {
                    throw new IllegalStateException(where + " names an unknown model " + task.model());
                }
                if (task.escalation() != null && models.find(task.escalation()).isEmpty()) {
                    throw new IllegalStateException(where + " names an unknown escalation model " + task.escalation());
                }
            }
            if (settings.put(task.task(), task) != null) {
                throw new IllegalStateException("Task " + entry.key() + " is in " + RESOURCE + " twice");
            }
        }
        for (CoachTask task : CoachTask.values()) {
            if (!settings.containsKey(task)) {
                throw new IllegalStateException(RESOURCE + " has no settings for " + task.key());
            }
        }
        this.version = file.version();
    }

    public int version() {
        return version;
    }

    public CoachTaskSettings get(CoachTask task) {
        return settings.get(task);
    }

    private static CoachTaskSettings check(TaskEntry entry, Map<String, List<String>> toolSets) {
        String where = "Task " + entry.key() + " in " + RESOURCE;
        CoachTask task;
        try {
            task = CoachTask.fromKey(entry.key());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(where + " isn't a coaching task", e);
        }
        if (entry.model() == null || entry.model().isBlank() || entry.effort() == null) {
            throw new IllegalStateException(where + " needs a model and an effort");
        }
        if (entry.contextScope() == null || entry.contextScope().isBlank()) {
            throw new IllegalStateException(where + " needs a contextScope");
        }
        if (entry.maxOutputTokens() == null || entry.maxOutputTokens() < 1_000 || entry.maxOutputTokens() > 128_000) {
            throw new IllegalStateException(where + " needs maxOutputTokens between 1,000 and 128,000");
        }
        if (entry.timeoutSeconds() == null || entry.timeoutSeconds() < 10 || entry.timeoutSeconds() > 900) {
            throw new IllegalStateException(where + " needs timeoutSeconds between 10 and 900");
        }
        if (entry.maxToolRounds() == null || entry.maxToolRounds() < 1 || entry.maxToolRounds() > 50) {
            throw new IllegalStateException(where + " needs maxToolRounds between 1 and 50");
        }
        if (entry.maxCorrections() == null || entry.maxCorrections() < 0 || entry.maxCorrections() > 2) {
            throw new IllegalStateException(where + " needs maxCorrections between 0 and 2");
        }
        if (entry.tools() != null && entry.toolSet() != null) {
            throw new IllegalStateException(where + " gives both tools and a toolSet");
        }
        if (entry.toolSet() != null && !toolSets.containsKey(entry.toolSet())) {
            throw new IllegalStateException(where + " names the unknown toolSet " + entry.toolSet());
        }
        List<String> tools = entry.toolSet() != null
                ? List.copyOf(toolSets.get(entry.toolSet()))
                : entry.tools() == null ? List.of() : List.copyOf(entry.tools());
        if (tools.stream().distinct().count() != tools.size()) {
            throw new IllegalStateException(where + " lists a tool twice");
        }
        CoachTaskSettings.RequiredChart chart = entry.requiredChart();
        if (chart != null && (chart.kind() == null || chart.days() < 1 || chart.days() > 365)) {
            throw new IllegalStateException(where + " has a requiredChart without a kind or with odd days");
        }
        return new CoachTaskSettings(
                task,
                entry.model(),
                entry.effort(),
                entry.contextScope(),
                entry.maxOutputTokens(),
                Duration.ofSeconds(entry.timeoutSeconds()),
                entry.maxToolRounds(),
                entry.maxCorrections(),
                tools,
                chart,
                entry.escalation() == null || entry.escalation().isBlank() ? null : entry.escalation());
    }

    private static TasksFile read(Resource resource) {
        YAMLMapper mapper = YAMLMapper.builder()
                .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
                .build();
        try (InputStream in = resource.getInputStream()) {
            return mapper.readValue(in, TasksFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }
}
