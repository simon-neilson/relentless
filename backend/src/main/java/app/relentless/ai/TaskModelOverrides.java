package app.relentless.ai;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Puts tasks on another model without a release (FR-AI-07): the operator's setting {@code
 * relentless.ai.task-models} ({@code AI_TASK_MODELS}), such as {@code
 * nutritionist=claude-opus-5-5,briefing=claude-sonnet-5-5}. A task named here runs on that model instead of
 * its default in {@code ai/tasks.yml} or {@code coach/tasks.yml}, for everyone. It's how a task goes
 * back to its old model if its quality drops on the cheaper one, and how the evals compare models.
 * A person's own change to a task's model (FR-AI-01) still wins over it.
 *
 * <p>Model ids are checked against the catalogue at start-up, and task keys by {@code
 * coach.TaskModelOverridesCheck}, so a typo stops the app rather than doing nothing.
 */
@Component
public final class TaskModelOverrides {

    private final Map<String, String> models;
    private final ModelCatalogue catalogue;

    @Autowired
    public TaskModelOverrides(@Value("${relentless.ai.task-models:}") String setting, ModelCatalogue catalogue) {
        this.catalogue = catalogue;
        this.models = parse(setting, catalogue);
    }

    /** No overrides: every task on its default. */
    public static TaskModelOverrides none(ModelCatalogue catalogue) {
        return new TaskModelOverrides("", catalogue);
    }

    /** The model the operator put a task on, if any. */
    public Optional<String> model(String task) {
        return Optional.ofNullable(models.get(task));
    }

    /** Every override, by task key. */
    public Map<String, String> all() {
        return Map.copyOf(models);
    }

    /**
     * The escalation to keep once a task is on {@code model}: none when the escalation model costs
     * no more than the model itself, since escalating sideways or down gains nothing.
     */
    public String escalationFor(String model, String escalation) {
        if (escalation == null) {
            return null;
        }
        ModelCatalogue.Model from = catalogue.get(model);
        ModelCatalogue.Model to = catalogue.get(escalation);
        return to.prices().output().compareTo(from.prices().output()) > 0 ? escalation : null;
    }

    static Map<String, String> parse(String setting, ModelCatalogue catalogue) {
        Map<String, String> parsed = new LinkedHashMap<>();
        if (setting == null || setting.isBlank()) {
            return parsed;
        }
        for (String pair : setting.split(",")) {
            if (pair.isBlank()) {
                continue;
            }
            String[] parts = pair.split("=", -1);
            if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
                throw new IllegalStateException(
                        "relentless.ai.task-models takes task=model pairs separated by commas, not \"" + pair.strip()
                                + "\"");
            }
            String task = parts[0].strip();
            String model = parts[1].strip();
            if (catalogue.find(model).isEmpty()) {
                throw new IllegalStateException(
                        "relentless.ai.task-models puts " + task + " on " + model + ", which isn't in the catalogue");
            }
            if (parsed.put(task, model) != null) {
                throw new IllegalStateException("relentless.ai.task-models names " + task + " twice");
            }
        }
        return parsed;
    }
}
