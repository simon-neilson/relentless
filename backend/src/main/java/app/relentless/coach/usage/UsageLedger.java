package app.relentless.coach.usage;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Reads the usage ledger (SPEC §6.8): what each user's calls to Claude cost.
 *
 * <p>The ledger is M4's ({@code app.relentless.ai.usage.UsageLedger}, table {@code usage_ledger}).
 * This interface has the same shape, so the budget (FR-SET-04) and the usage screen (FR-AI-05) can be
 * built before it lands; then this interface is replaced by M4's and {@link InMemoryUsageLedger}
 * goes. Both methods are for a transaction already bound to the user.
 */
// INTEGRATION(M4): replace with app.relentless.ai.usage.UsageLedger (M4 PR #39), same methods.
public interface UsageLedger {

    /** What the user has spent this calendar month, in their timezone, in A$. */
    BigDecimal monthToDateAud(UUID userId, ZoneId zone);

    /** Calls in {@code [from, to)}, by task. */
    List<TaskUsage> byTask(UUID userId, Instant from, Instant to);
}
