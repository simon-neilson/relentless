package app.relentless.ai;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * A person's own AI (SPEC §4.24), as the AI core sees it. {@code ownai.OwnAiRouter} implements it;
 * without it every call runs on Relentless's Claude.
 */
public interface PersonalAi {

    /**
     * Starts the {@code data} of a redacted thinking block that carries what a person's own AI kept
     * to itself, such as encrypted reasoning or a thought signature (FR-OWN-10). It goes back only to
     * the provider that wrote it and is taken out before a request goes to anyone else.
     */
    String CARRIED = "relentless-own:";

    /** Starts the model a call on a person's own AI is recorded under, such as {@code own:openai/gpt-x} (FR-OWN-09). */
    String LEDGER_PREFIX = "own:";

    /**
     * The model to record a call under in the usage ledger: the person's own AI's when it answered,
     * so it costs Relentless nothing, or else the one asked for.
     */
    static String recordedModel(String asked, com.anthropic.models.messages.Message reply) {
        String answered = reply.model().asString();
        return answered.startsWith(LEDGER_PREFIX) ? answered : asked;
    }

    /**
     * Runs the request on the person's own AI when it should (FR-OWN-04).
     *
     * @param request the Messages API request as JSON, in the app's own form (§6.3)
     * @param headers the request's extra headers, such as {@code anthropic-beta}
     * @param onText receives the answer's text; until streaming is translated (FR-OWN-12) each text
     *     block arrives whole
     * @return the answer as a Messages API message in JSON, or empty when Relentless's Claude should
     *     answer instead, after the budget check for that has passed
     * @throws com.anthropic.errors.AnthropicException when the person's AI fails, or the request
     *     needs what it can't do and they turned those off
     */
    Optional<String> answer(
            AiCall call, String request, Map<String, String> headers, Duration timeout, Consumer<String> onText);

    /** Whether the person has their own AI connected, so Relentless's budget doesn't stop them (FR-OWN-09). */
    boolean connected(java.util.UUID userId);

    /** A provider's name for people, such as "OpenAI", from its id; the id when it isn't known. */
    default String providerLabel(String providerId) {
        return providerId;
    }
}
