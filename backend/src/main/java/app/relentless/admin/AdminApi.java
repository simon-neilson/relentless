package app.relentless.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Response shapes for the admin console (SPEC §4.22). They hold counts, tokens, durations, costs and
 * labels only (FR-ADM-02); AdminContractTest fails when a field is added that isn't on its list.
 */
public final class AdminApi {

    private AdminApi() {}

    /** Whether you hold the admin role, so the web knows to show the console's link. */
    public record AdminAccessResponse(boolean admin) {}

    /**
     * AI use across every account for a period (FR-ADM-09).
     *
     * @param from the first day, in your timezone
     * @param to the last day, in your timezone
     * @param by what the groups are: agent, model, person or day
     * @param then what each group is split by, if anything
     * @param people how many people made AI calls in the period
     * @param costPerPersonMonthAud the period's cost per person with AI use, scaled to an average month
     */
    public record AdminAiUsageResponse(
            LocalDate from,
            LocalDate to,
            String by,
            @Schema(nullable = true) String then,
            AdminAiFigures total,
            int people,
            BigDecimal costPerPersonMonthAud,
            List<AdminAiGroup> groups) {}

    /**
     * One group of AI calls.
     *
     * @param key stable within its kind: an agent or model id, {@code member-3}, or an ISO date
     * @param label what to show: the agent or model, "Member 3" or "You", or the date
     * @param groups the group split by {@code then}; empty when there's no split
     */
    public record AdminAiGroup(String key, String label, AdminAiFigures figures, List<AdminAiGroup> groups) {}

    /**
     * Figures for a set of AI calls (FR-ADM-09).
     *
     * @param escalated calls retried on the task's escalation model (FR-AI-03)
     * @param refused calls that stopped on a refusal
     * @param estimatesReused known numbers reused from the library or estimate cache (FR-FOOD-09)
     */
    public record AdminAiFigures(
            long calls,
            long inputTokens,
            long outputTokens,
            long cacheReadTokens,
            long cacheWriteTokens,
            BigDecimal costAud,
            BigDecimal costPerCallAud,
            long meanLatencyMs,
            long p95LatencyMs,
            long escalated,
            long refused,
            long estimatesReused) {}
}
