package app.relentless.coach.usage;

import app.relentless.ai.usage.UsageLedger;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Records the coach's calls to Claude, and the context model's, in M4's usage ledger, so the budget
 * and the usage screen count them with every other AI task.
 */
// INTEGRATION(M4): once coaching runs on M4's AgentLoop, which records its own calls, only the
// context model (M3) still needs this.
@Component
class LedgerUsageRecorder implements UsageRecorder {

    private final UsageLedger ledger;

    LedgerUsageRecorder(UsageLedger ledger) {
        this.ledger = ledger;
    }

    @Override
    public BigDecimal record(UUID userId, UsageRecord record) {
        TokenUsage tokens = record.tokens();
        return ledger.record(new app.relentless.ai.usage.UsageRecord(
                userId,
                record.task(),
                record.model(),
                null,
                tokens.inputTokens(),
                tokens.outputTokens(),
                tokens.cacheReadTokens(),
                tokens.cacheWriteTokens(),
                record.latency().toMillis(),
                record.escalated(),
                record.estimateReused() ? 1 : 0,
                switch (record.outcome()) {
                    case OK -> null;
                    case REFUSED -> "refusal";
                    case FAILED -> "failed";
                }));
    }
}
