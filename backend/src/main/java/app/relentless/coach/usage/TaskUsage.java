package app.relentless.coach.usage;

import java.math.BigDecimal;

/**
 * One task's calls over a period, as the usage ledger reports them.
 *
 * @param estimatesReused calls answered from the library or estimate cache (FR-FOOD-09)
 */
// INTEGRATION(M4): replace with M4's app.relentless.ai.usage.TaskUsage, same fields.
public record TaskUsage(
        String task, long calls, long avgLatencyMs, BigDecimal costAud, long escalations, long estimatesReused) {}
