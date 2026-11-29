package app.relentless.ai;

import java.util.UUID;

/**
 * Checked before every call to Claude (FR-SET-04). The coaching milestone (M8) implements it with
 * the monthly budget; it throws when AI features are paused. Without an implementation, nothing is
 * paused.
 */
// INTEGRATION(M8): BudgetService implements this, with check() delegating to requireAvailable().
public interface BudgetGuard {

    /** Throws an {@link org.springframework.web.ErrorResponseException} when the user's AI use is paused. */
    void check(UUID userId);
}
