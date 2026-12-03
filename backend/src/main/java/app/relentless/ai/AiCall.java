package app.relentless.ai;

import java.util.UUID;

/**
 * Who an AI call is for and which task makes it, so it can run on the person's own AI when they
 * have one (SPEC §4.24).
 *
 * @param task the task's key from {@code ai/tasks.yml}, for the person's messages and the log
 */
public record AiCall(UUID userId, String task) {}
