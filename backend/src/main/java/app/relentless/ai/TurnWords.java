package app.relentless.ai;

import java.util.UUID;

/**
 * What the person said in the turn under way, for tools that need their exact words rather than
 * Claude's reading of them, such as the nutritionist (FR-FOOD-01).
 */
public interface TurnWords {

    /**
     * The person's messages since the coach's last reply in the conversation, oldest first, one a
     * line: the message that started the turn and any answers given since. Empty if there are none.
     */
    String saidThisTurn(UUID userId, UUID conversationId);
}
