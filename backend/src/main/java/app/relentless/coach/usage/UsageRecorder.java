package app.relentless.coach.usage;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Records one of the coach's calls to Claude in the AI core's usage ledger. M4's agent loop records
 * its own calls; the coach's loop runs apart from it, so it records through this.
 * {@link LedgerUsageRecorder} writes it.
 */
public interface UsageRecorder {

    /** @return the call's estimated cost in A$ */
    BigDecimal record(UUID userId, UsageRecord record);
}
