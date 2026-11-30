package app.relentless.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.RequestOptions;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Checks, for the connection health screen (FR-SET-05), that Anthropic answers and that a model can
 * be used. It reads the model through the Models API, which costs no tokens.
 */
@Component
public class AiServiceProbe {

    private static final Logger log = LoggerFactory.getLogger(AiServiceProbe.class);

    /** What a check of one model found. */
    public enum Outcome {
        /** Anthropic answered and the model is there. */
        OK,
        /** No API key is set on the server. */
        NOT_CONFIGURED,
        /** Anthropic refused the server's API key. */
        KEY_REJECTED,
        /** Anthropic answered, but doesn't offer the model. */
        MODEL_UNAVAILABLE,
        /** Anthropic is rate-limiting or overloaded for now. */
        BUSY,
        /** Anthropic couldn't be reached in time. */
        UNREACHABLE,
        /** Anything else. */
        FAILED
    }

    private final ObjectProvider<AnthropicClient> client;
    private final AnthropicProperties properties;
    private final ModelCatalogue models;

    AiServiceProbe(ObjectProvider<AnthropicClient> client, AnthropicProperties properties, ModelCatalogue models) {
        this.client = client;
        this.properties = properties;
        this.models = models;
    }

    /** Asks Anthropic about one model, waiting at most {@code timeout}. Never throws. */
    public Outcome check(String modelId, Duration timeout) {
        if (!StringUtils.hasText(properties.apiKey())) {
            return Outcome.NOT_CONFIGURED;
        }
        try {
            client.getObject()
                    .models()
                    .retrieve(
                            modelId,
                            com.anthropic.models.models.ModelRetrieveParams.none(),
                            RequestOptions.builder().timeout(timeout).build());
            return Outcome.OK;
        } catch (RuntimeException e) {
            Outcome outcome = classify(e);
            // The class only: an error's message can echo the request.
            log.warn(
                    "AI service check of {} found {}: {}",
                    modelId,
                    outcome,
                    e.getClass().getSimpleName());
            return outcome;
        }
    }

    /** The model's name as people know it, such as "Claude Opus 5.5". */
    public Optional<String> label(String modelId) {
        return models.find(modelId).map(ModelCatalogue.Model::label);
    }

    static Outcome classify(RuntimeException e) {
        if (e instanceof AnthropicServiceException service) {
            int status = service.statusCode();
            if (status == 401 || status == 403) {
                return Outcome.KEY_REJECTED;
            }
            if (status == 404) {
                return Outcome.MODEL_UNAVAILABLE;
            }
            if (status == 429 || status == 529 || status == 503) {
                return Outcome.BUSY;
            }
            return Outcome.FAILED;
        }
        if (e instanceof AnthropicIoException) {
            return Outcome.UNREACHABLE;
        }
        return Outcome.FAILED;
    }
}
