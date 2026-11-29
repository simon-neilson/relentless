package app.relentless.coach.tools;

import app.relentless.coach.CoachTask;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * One call of a tool. Tools only ever reach this user's data (SPEC §6.7).
 *
 * @param input Claude's input, as JSON
 * @param today the user's local date
 * @param outputId the coaching output being written, for anything the tool proposes
 * @param notes where a tool records what the output should carry, such as a medical alert
 */
public record ToolCall(
        UUID userId, CoachTask task, JsonNode input, LocalDate today, ZoneId zone, UUID outputId, RunNotes notes) {}
