package app.relentless.coach.usage;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Records a call to Claude in M4's usage ledger, for callers outside M4's agent loop: the coach's
 * own loop and the context model. {@link LedgerUsageRecorder} writes it.
 */
public interface UsageRecorder {

    /** @return the call's estimated cost in A$ */
    BigDecimal record(UUID userId, UsageRecord record);
}
