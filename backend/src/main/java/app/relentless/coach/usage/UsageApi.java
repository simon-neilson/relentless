package app.relentless.coach.usage;

import app.relentless.ai.usage.TaskUsage;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Response shapes for {@code /api/v1/usage} (FR-SET-04, FR-AI-05). */
public final class UsageApi {

    private UsageApi() {}

    /**
     * Where the month's AI budget stands (FR-SET-04).
     *
     * @param limitAud the monthly budget, the {@code ai.monthlyBudgetAud} setting
     * @param spentAud the estimated cost of this month's calls so far
     * @param percentUsed spent as a whole percentage of the budget; can pass 100
     * @param state {@code WARNING} from 80%; {@code PAUSED} from 100%, when AI features stop
     * @param monthStart the first day of the budget month, in the user's timezone
     * @param resetsOn the first day of the next month, when a paused budget starts again
     */
    public record BudgetStatus(
            BigDecimal limitAud,
            BigDecimal spentAud,
            int percentUsed,
            BudgetState state,
            LocalDate monthStart,
            LocalDate resetsOn) {}

    public enum BudgetState {
        OK,
        WARNING,
        PAUSED
    }

    /**
     * A month of AI use, or all of it, by task (FR-AI-05).
     *
     * @param month as {@code yyyy-MM}, in the user's timezone; null when all time was asked for
     * @param budget where the current month's budget stands, whichever period was asked for
     * @param tasks one row per task that was used, dearest first
     * @param cache what reusing earlier estimates saved, one row per estimate that can be reused
     * @param months the history: every month with AI use, and always the current one, newest first
     * @param ownAi calls on the person's own AI over the period, apart from Relentless's (SPEC
     *     FR-OWN-09): in tokens, never in dollars, since prices are the provider's
     */
    public record UsageResponse(
            @Schema(nullable = true) String month,
            BigDecimal totalCostAud,
            BudgetStatus budget,
            List<TaskSpend> tasks,
            List<CacheSaving> cache,
            List<UsageMonth> months,
            List<OwnAiSpend> ownAi) {}

    /**
     * One provider and model's calls on the person's own AI (SPEC FR-OWN-09).
     *
     * @param provider the provider's id, such as {@code openai} or {@code self-hosted}
     * @param providerLabel its name, such as "OpenAI"
     * @param model the model's name; empty for self-hosted, whose names aren't kept
     */
    public record OwnAiSpend(
            String provider, String providerLabel, String model, long calls, long inputTokens, long outputTokens) {}

    /**
     * One month of AI use in the history (FR-AI-05), so a new month never hides the ones before it.
     *
     * @param month as {@code yyyy-MM}, in the user's timezone
     * @param calls calls to the AI that month
     * @param costAud their estimated cost
     * @param savedAud what reused estimates saved that month, each counted as one average call of its
     *     task, as in {@link CacheSaving}
     */
    public record UsageMonth(String month, long calls, BigDecimal costAud, BigDecimal savedAud) {}

    /**
     * What reusing earlier estimates saved over the month (FR-AI-05, FR-FOOD-09, D14). A hit is an
     * estimate reused, scaled or as it was; a miss is a call made to the AI for a new one. The saved
     * figures take each hit to save one average call of the task, so they're estimates.
     *
     * @param task the AI task whose calls were saved: {@code nutritionist} for food, {@code
     *     session_burn} for gym session burns
     * @param hits estimates reused instead of asking the AI
     * @param misses calls made to the AI for a new estimate
     * @param hitRate hits as a share of hits and misses, 0 to 1
     * @param tokensSaved hits times the task's average tokens per call
     * @param savedAud hits times the task's average cost per call
     */
    public record CacheSaving(
            String task, long hits, long misses, double hitRate, long tokensSaved, BigDecimal savedAud) {}

    /**
     * @param averageLatencyMs mean time per call
     * @param escalationRate share of calls retried on the escalation model, 0 to 1
     * @param estimatesReused calls answered from the library or estimate cache (FR-FOOD-09)
     */
    public record TaskSpend(
            String task,
            long calls,
            long averageLatencyMs,
            BigDecimal costAud,
            long escalations,
            double escalationRate,
            long estimatesReused) {

        static TaskSpend from(TaskUsage usage) {
            return new TaskSpend(
                    usage.task(),
                    usage.calls(),
                    usage.avgLatencyMs(),
                    usage.costAud().setScale(2, java.math.RoundingMode.HALF_UP),
                    usage.escalations(),
                    usage.calls() == 0 ? 0 : Math.round(1000.0 * usage.escalations() / usage.calls()) / 1000.0,
                    usage.estimatesReused());
        }
    }
}
