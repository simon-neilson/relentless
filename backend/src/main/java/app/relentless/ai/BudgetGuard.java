package app.relentless.ai;

import java.util.UUID;

/**
 * Checked before every call to Claude (FR-SET-04). {@code coach.usage.BudgetService} implements it
 * with the monthly budget; it throws when AI features are paused.
 */
public interface BudgetGuard {

    /** Throws an {@link org.springframework.web.ErrorResponseException} when the user's AI use is paused. */
    void check(UUID userId);

    /**
     * As {@link #check}, for a call about to run on Relentless's AI even though the person has their
     * own (FR-OWN-04): {@link #check} lets someone with their own AI through, since it costs nothing.
     */
    default void checkRelentless(UUID userId) {
        check(userId);
    }
}
