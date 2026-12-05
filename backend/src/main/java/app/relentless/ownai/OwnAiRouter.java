package app.relentless.ownai;

import app.relentless.ai.AiCall;
import app.relentless.ai.BudgetGuard;
import app.relentless.ai.ModelCatalogue;
import app.relentless.ai.PersonalAi;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Decides where each AI call runs for a person with their own AI (FR-OWN-04): on their model for
 * the request's tier when it can do what the request needs, and otherwise on Relentless's Claude
 * or nowhere, as they chose. A failure of their AI is never retried on Relentless's (FR-OWN-05).
 */
@Component
class OwnAiRouter implements PersonalAi {

    private static final Logger log = LoggerFactory.getLogger(OwnAiRouter.class);

    private final OwnAiService connections;
    private final OwnAiClient client;
    private final ModelCatalogue models;
    private final ObjectProvider<BudgetGuard> budget;

    OwnAiRouter(
            OwnAiService connections, OwnAiClient client, ModelCatalogue models, ObjectProvider<BudgetGuard> budget) {
        this.connections = connections;
        this.client = client;
        this.models = models;
        this.budget = budget;
    }

    @Override
    public boolean connected(UUID userId) {
        return connections.connected(userId);
    }

    @Override
    public String providerLabel(String providerId) {
        return connections.providerLabel(providerId);
    }

    @Override
    public Optional<String> answer(
            AiCall call, String request, Map<String, String> headers, Duration timeout, Consumer<String> onText) {
        Optional<OwnAiService.Saved> found = connections.saved(call.userId());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        OwnAiService.Saved saved = found.get();
        JsonNode parsed;
        try {
            parsed = Translation.JSON.readTree(request);
        } catch (JacksonException e) {
            throw new OwnAiException(OwnAiException.Reason.BAD_ANSWER, "The request couldn't be read.", e);
        }
        String tier = models.find(parsed.path("model").asString(null))
                .map(ModelCatalogue.Model::tier)
                .orElse("everyday");
        String model = saved.model(tier);
        Abilities abilities = saved.abilitiesOf(model);
        String missing = Needs.of(parsed).missing(abilities, saved.provider());
        if (missing != null) {
            if (saved.whenUnable() == OwnAiApi.WhenUnable.RELENTLESS) {
                log.info("Own AI can't {} for {}; running it on Relentless's AI", missing, call.task());
                budget.ifAvailable(guard -> guard.checkRelentless(call.userId()));
                return Optional.empty();
            }
            throw new OwnAiException(
                    OwnAiException.Reason.CANT_DO,
                    "Your " + saved.provider().family() + " model can't " + missing
                            + " here, and you chose to turn those features off. You can change that in Your own AI.");
        }

        Target target = new Target(saved.provider(), saved.base(), saved.key(), model, abilities);
        ObjectNode answer;
        try {
            answer = client.send(target, parsed, headers, timeout);
        } catch (OwnAiException e) {
            log.warn(
                    "Own AI call for {} on {} failed: {}",
                    call.task(),
                    saved.provider().id(),
                    e.reason());
            connections.recordFailure(call.userId(), e.reason());
            throw e;
        }
        connections.recordOk(call.userId(), saved.lastOkAt());
        // Until streaming is translated, each piece of text arrives whole (FR-OWN-12).
        for (JsonNode block : answer.path("content")) {
            if ("text".equals(block.path("type").asString())
                    && !block.path("text").asString("").isEmpty()) {
                onText.accept(block.path("text").asString());
            }
        }
        return Optional.of(Translation.JSON.writeValueAsString(answer));
    }
}
