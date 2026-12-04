package app.relentless.coach;

import java.time.Duration;
import java.util.List;

/**
 * How one coaching task runs (FR-AI-01): from {@code coach/tasks.yml}.
 *
 * @param contextScope the task key whose context sections the prompt includes (FR-CTX-05)
 * @param maxCorrections how many times a finished answer that fails the citation check is sent back
 *     to be written again. Each one is another full call, and the app sees the first answer replaced,
 *     so a question or a reaction to a log gets none: what's still uncited is listed under it.
 * @param tools the tools Claude may call, in the fixed order they're sent (SPEC §6.3)
 * @param requiredChart a chart the output always embeds, or null
 * @param escalation the model a run moves to when its model declines and has no server-side fallback
 *     (SPEC §6.6, FR-AI-03), or null for none
 */
public record CoachTaskSettings(
        CoachTask task,
        String model,
        Effort effort,
        String contextScope,
        long maxOutputTokens,
        Duration timeout,
        int maxToolRounds,
        int maxCorrections,
        List<String> tools,
        RequiredChart requiredChart,
        String escalation) {

    /** The same task on another model and escalation (the operator's override, FR-AI-07). */
    public CoachTaskSettings onModel(String newModel, String newEscalation) {
        return new CoachTaskSettings(
                task,
                newModel,
                effort,
                contextScope,
                maxOutputTokens,
                timeout,
                maxToolRounds,
                maxCorrections,
                tools,
                requiredChart,
                newEscalation);
    }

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
