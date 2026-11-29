package app.relentless.coach.usage;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Records a call to Claude in the usage ledger.
 *
 * <p>Only the coach's own agent loop uses this, until M4's agent loop, which records every call
 * itself, takes over coaching. Then this goes too.
 */
// INTEGRATION(M4): delete with InMemoryUsageLedger; M4's AgentLoop records usage itself.
public interface UsageRecorder {

    /** @return the call's estimated cost in A$ */
    BigDecimal record(UUID userId, UsageRecord record);
}
