package app.relentless.ai.usage;

import java.util.UUID;

/**
 * One call to Claude, for the ledger.
 *
 * @param escalated the call ran on the task's escalation model (FR-AI-03)
 * @param estimatesReused known numbers the call's tools reused from the library or estimate cache
 */
public record UsageRecord(
        UUID userId,
        String task,
        String model,
        UUID conversationId,
        long inputTokens,
        long outputTokens,
        long cacheReadTokens,
        long cacheWriteTokens,
        long latencyMs,
        boolean escalated,
        int estimatesReused,
        String stopReason) {}
