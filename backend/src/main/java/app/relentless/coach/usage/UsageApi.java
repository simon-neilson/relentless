package app.relentless.coach.usage;

import java.math.BigDecimal;
import java.time.Instant;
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
     * A month of AI use, by task (FR-AI-05).
     *
     * @param month as {@code yyyy-MM}, in the user's timezone
     * @param budget where the current month's budget stands, whichever month was asked for
     * @param tasks one row per task that was used, dearest first
     */
    public record UsageResponse(String month, BigDecimal totalCostAud, BudgetStatus budget, List<TaskUsage> tasks) {}

    /**
     * @param averageLatencyMs mean time per call
     * @param escalationRate share of calls retried on the escalation model, 0 to 1
     * @param estimatesReused calls answered from the library or estimate cache (FR-FOOD-09)
     * @param refusals calls Claude declined even after the fallback
     * @param failures calls that failed or timed out
     * @param cacheHitRate share of input tokens read from the prompt cache, 0 to 1
     */
    public record TaskUsage(
            String task,
            long calls,
            long averageLatencyMs,
            BigDecimal costAud,
            long escalations,
            double escalationRate,
            long estimatesReused,
            long refusals,
            long failures,
            long inputTokens,
            long outputTokens,
            long cacheReadTokens,
            long cacheWriteTokens,
            double cacheHitRate) {}

    /** One call, as it appears in the data export. */
    public record ExportedUsage(
            String task,
            String model,
            long inputTokens,
            long outputTokens,
            long cacheReadTokens,
            long cacheWriteTokens,
            BigDecimal estCostAud,
            int latencyMs,
            boolean escalated,
            boolean estimateReused,
            UsageOutcome outcome,
            Instant at) {}
}
