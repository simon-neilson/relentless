package app.relentless.coach.prompt;

import app.relentless.coach.CoachTaskSettings;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Adds a block of the user's own data to the cached part of the system prompt, after their context
 * sections (SPEC §6.3), such as their confirmed derived targets.
 */
public interface PromptContributor {

    /** The block's text, or empty to add nothing. It's data, inside {@code <user_context>}. */
    Optional<String> block(UUID userId, CoachTaskSettings task, LocalDate today);
}
