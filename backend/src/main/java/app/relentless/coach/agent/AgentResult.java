package app.relentless.coach.agent;

import app.relentless.coach.tools.RunNotes;
import app.relentless.coach.tools.StatRefs;
import app.relentless.coach.usage.TokenUsage;
import com.anthropic.models.beta.messages.BetaMessageParam;
import java.util.List;

/**
 * A finished coaching run.
 *
 * @param text the final answer
 * @param transcript every message, exactly as sent and returned, to replay unchanged (SPEC §6.5)
 * @param model the model that wrote the final answer
 * @param corrections how many times the answer was sent back to be fixed
 * @param unresolved what the check still found wrong after the last correction
 */
public record AgentResult(
        String text,
        List<BetaMessageParam> transcript,
        StatRefs refs,
        RunNotes notes,
        String model,
        TokenUsage tokens,
        int corrections,
        List<String> unresolved) {}
