package app.relentless.coach.agent;

import app.relentless.coach.CoachTaskSettings;
import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.StatRefs;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.BetaTextBlockParam;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * One coaching run.
 *
 * @param system the system prompt's blocks, the last one carrying the cache breakpoint (SPEC §6.3)
 * @param messages the conversation so far, ending with the new user message and the time
 * @param outputId the output being written, for anything tools propose
 * @param check looks at a finished answer, with the figures fetched for it, and returns what's wrong
 *     with it, if anything; the run then asks Claude once to fix it
 */
public record AgentRequest(
        UUID userId,
        CoachTaskSettings settings,
        List<BetaTextBlockParam> system,
        List<CoachTool> tools,
        List<BetaMessageParam> messages,
        LocalDate today,
        ZoneId zone,
        UUID outputId,
        BiFunction<String, StatRefs, List<String>> check) {}
