package app.relentless.coach;

import java.time.Duration;
import java.util.List;

/**
 * How one coaching task runs (FR-AI-01): from {@code coach/tasks.yml}.
 *
 * @param contextScope the task key whose context sections the prompt includes (FR-CTX-05)
 * @param tools the tools Claude may call, in the fixed order they're sent (SPEC §6.3)
 * @param requiredChart a chart the output always embeds, or null
 */
public record CoachTaskSettings(
        CoachTask task,
        String model,
        Effort effort,
        String contextScope,
        long maxOutputTokens,
        Duration timeout,
        int maxToolRounds,
        List<String> tools,
        RequiredChart requiredChart) {

    public enum Effort {
        LOW,
        MEDIUM,
        HIGH,
        XHIGH,
        MAX
    }

    /** A chart the output must embed (FR-COACH-04), covering the last {@code days} days of its period. */
    public record RequiredChart(String kind, int days) {}
}
