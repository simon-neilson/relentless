package app.relentless.ai;

import java.util.List;

/**
 * One task's settings in effect for a user (FR-AI-01).
 *
 * @param escalation null for none
 * @param contextScope null when each section's own task scope decides (FR-CTX-05)
 */
public record TaskSettings(
        String task,
        String model,
        String effort,
        String escalation,
        int maxOutputTokens,
        int timeoutSeconds,
        boolean enabled,
        List<String> contextScope) {}
