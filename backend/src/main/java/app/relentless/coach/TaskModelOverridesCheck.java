package app.relentless.coach;

import app.relentless.ai.TaskCatalogue;
import app.relentless.ai.TaskModelOverrides;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Stops the app at start-up when the operator's {@code relentless.ai.task-models} names a task that
 * doesn't exist, so a typo in a rollback can't silently leave a task where it was (FR-AI-07). The
 * tasks are those in {@code ai/tasks.yml} and the coaching tasks.
 */
@Component
final class TaskModelOverridesCheck {

    TaskModelOverridesCheck(TaskModelOverrides overrides, TaskCatalogue tasks) {
        Set<String> known = new HashSet<>();
        tasks.all().forEach(t -> known.add(t.key()));
        Arrays.stream(CoachTask.values()).forEach(t -> known.add(t.key()));
        for (String task : overrides.all().keySet()) {
            if (!known.contains(task)) {
                throw new IllegalStateException(
                        "relentless.ai.task-models names " + task + ", which isn't a task. Tasks: " + known);
            }
        }
    }
}
