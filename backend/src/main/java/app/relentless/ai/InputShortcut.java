package app.relentless.ai;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Handles a message without calling Claude, when that's safe and the person has chosen it, such as
 * an exact repeat of a phrase they've confirmed before ({@code ai.skipExactRepeats}, FR-FOOD-09).
 * Called inside a transaction bound to the user.
 */
public interface InputShortcut {

    Optional<Handled> handle(UUID userId, UUID conversationId, String task, String text, LocalDate day);

    /** @param events what was done, such as entries logged with Undo, then the reply */
    record Handled(List<AgentEvent> events) {}
}
