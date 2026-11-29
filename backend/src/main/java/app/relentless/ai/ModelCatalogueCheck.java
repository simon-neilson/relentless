package app.relentless.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.models.ModelInfo;
import java.util.HashSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Checks the model catalogue against Anthropic's Models API once the app has started (FR-AI-04),
 * on a background thread so it never slows start-up. A model the API doesn't list is logged as a
 * warning; nothing else changes. Skipped without an API key.
 */
@Component
class ModelCatalogueCheck {

    private static final Logger log = LoggerFactory.getLogger(ModelCatalogueCheck.class);

    private final ModelCatalogue catalogue;
    private final ObjectProvider<AnthropicClient> client;
    private final AnthropicProperties properties;

    ModelCatalogueCheck(
            ModelCatalogue catalogue, ObjectProvider<AnthropicClient> client, AnthropicProperties properties) {
        this.catalogue = catalogue;
        this.client = client;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    void check() {
        if (!StringUtils.hasText(properties.apiKey())) {
            return;
        }
        Thread.ofVirtual().name("model-catalogue-check").start(this::compare);
    }

    void compare() {
        try {
            Set<String> listed = new HashSet<>();
            client.getObject().models().list().autoPager().forEach((ModelInfo m) -> listed.add(m.id()));
            catalogue.all().stream()
                    .map(ModelCatalogue.Model::id)
                    .filter(id -> !listed.contains(id))
                    .forEach(id -> log.warn("Model {} is in ai/models.yml but not in Anthropic's Models API", id));
        } catch (RuntimeException e) {
            log.warn("Couldn't check the model catalogue: {}", e.getClass().getSimpleName());
        }
    }
}
