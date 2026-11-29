package app.relentless.coach.usage;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * One call to Claude, to record in the ledger.
 *
 * @param task the AI task of SPEC §6.2, such as {@code briefing}
 * @param model the model that answered
 * @param latency from sending the request to the last byte of the answer
 * @param escalated retried on the task's escalation model (FR-AI-03)
 * @param estimateReused answered from the library or estimate cache (FR-FOOD-09)
 */
public record UsageRecord(
        String task,
        String model,
        TokenUsage tokens,
        Duration latency,
        boolean escalated,
        boolean estimateReused,
        UsageOutcome outcome,
        Instant at) {

    public UsageRecord {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(tokens, "tokens");
        Objects.requireNonNull(latency, "latency");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(at, "at");
    }

    public static UsageRecord ok(String task, String model, TokenUsage tokens, Duration latency, Instant at) {
        return new UsageRecord(task, model, tokens, latency, false, false, UsageOutcome.OK, at);
    }
}
