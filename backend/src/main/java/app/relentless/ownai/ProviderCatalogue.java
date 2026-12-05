package app.relentless.ownai;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The providers a person can connect as their own AI (FR-OWN-01). It's configuration, in the
 * versioned {@code ai/providers.yml}, so a provider that speaks one of the three formats is a
 * config change.
 */
@Component
public final class ProviderCatalogue {

    static final String RESOURCE = "ai/providers.yml";

    private final Map<String, Provider> providers;

    public ProviderCatalogue() {
        this(new ClassPathResource(RESOURCE));
    }

    ProviderCatalogue(Resource resource) {
        Map<String, Provider> byId = new LinkedHashMap<>();
        for (Provider provider : read(resource).providers()) {
            validate(provider);
            if (byId.put(provider.id(), provider) != null) {
                throw new IllegalStateException("Duplicate provider " + provider.id() + " in " + RESOURCE);
            }
        }
        this.providers = byId;
    }

    public List<Provider> all() {
        return List.copyOf(providers.values());
    }

    public Optional<Provider> find(String id) {
        return Optional.ofNullable(id == null ? null : providers.get(id));
    }

    private static CatalogueFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder()
                    .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .build()
                    .readValue(in, CatalogueFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static void validate(Provider p) {
        if (p.id() == null || !p.id().matches("[a-z][a-z0-9-]{0,39}") || p.label() == null) {
            throw new IllegalStateException("Every provider in " + RESOURCE + " needs an id and a label");
        }
        if (p.format() == null || p.key() == null || p.effort() == null) {
            throw new IllegalStateException("Provider " + p.id() + " needs a format, a key rule and an effort");
        }
        if (p.baseUrl() != null && !URI.create(p.baseUrl()).getScheme().equals("https")) {
            throw new IllegalStateException("Provider " + p.id() + " must be called over https");
        }
        if (p.suggested() == null) {
            throw new IllegalStateException("Provider " + p.id() + " needs suggested models (they may be empty)");
        }
    }

    /** How requests are sent to a provider (ADR 0013). */
    public enum Format {
        ANTHROPIC_MESSAGES,
        OPENAI_RESPONSES,
        OPENAI_CHAT;

        @com.fasterxml.jackson.annotation.JsonCreator
        static Format of(String value) {
            return valueOf(value.toUpperCase(java.util.Locale.ROOT).replace('-', '_'));
        }
    }

    public enum KeyRule {
        REQUIRED,
        OPTIONAL;

        @com.fasterxml.jackson.annotation.JsonCreator
        static KeyRule of(String value) {
            return valueOf(value.toUpperCase(java.util.Locale.ROOT));
        }
    }

    /** How a task's effort is passed. */
    public enum Effort {
        /** Anthropic's own effort setting. */
        NATIVE,
        /** OpenAI-style reasoning effort: low, medium or high. */
        REASONING,
        /** Not passed. */
        NONE;

        @com.fasterxml.jackson.annotation.JsonCreator
        static Effort of(String value) {
            return valueOf(value.toUpperCase(java.util.Locale.ROOT));
        }
    }

    /** The models filled in for each tier (FR-OWN-02); empty for a self-hosted server. */
    public record Suggested(String quick, String everyday, String strongest) {}

    /**
     * @param family what the provider's models are called, for the screens ("GPT", "Grok")
     * @param baseUrl the API's address; null when the person gives it (FR-OWN-07)
     * @param keyUrl where to make a key; null for none
     * @param documents it reads PDFs (FR-OWN-04)
     * @param schemaDrop JSON Schema keywords taken out of schemas before sending (FR-OWN-10)
     */
    public record Provider(
            String id,
            String label,
            String family,
            Format format,
            String baseUrl,
            KeyRule key,
            String keyUrl,
            Effort effort,
            boolean documents,
            List<String> schemaDrop,
            Suggested suggested) {

        public Provider {
            schemaDrop = schemaDrop == null ? List.of() : List.copyOf(schemaDrop);
        }

        /** What the person's messages call it (FR-OWN-05). */
        public String speaker() {
            return selfHosted() ? "Your server" : label;
        }

        /** The person gives the address. */
        public boolean selfHosted() {
            return baseUrl == null;
        }

        public Set<String> schemaDropSet() {
            return Set.copyOf(schemaDrop);
        }
    }

    record CatalogueFile(int version, List<Provider> providers) {}
}
