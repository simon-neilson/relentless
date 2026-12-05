package app.relentless.ownai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

/** The providers are data, checked when they load (FR-OWN-01). */
class ProviderCatalogueTest {

    private final ProviderCatalogue catalogue = new ProviderCatalogue();

    @Test
    void theFiveProvidersTheOwnerAskedForAreThere() {
        assertThat(catalogue.all())
                .extracting(ProviderCatalogue.Provider::id)
                .containsExactly("anthropic", "openai", "xai", "google", "self-hosted");
        assertThat(catalogue.find("openai").orElseThrow().format())
                .isEqualTo(ProviderCatalogue.Format.OPENAI_RESPONSES);
        assertThat(catalogue.find("xai").orElseThrow().format()).isEqualTo(ProviderCatalogue.Format.OPENAI_RESPONSES);
        assertThat(catalogue.find("google").orElseThrow().format()).isEqualTo(ProviderCatalogue.Format.OPENAI_CHAT);
        assertThat(catalogue.find("anthropic").orElseThrow().format())
                .isEqualTo(ProviderCatalogue.Format.ANTHROPIC_MESSAGES);
        ProviderCatalogue.Provider selfHosted = catalogue.find("self-hosted").orElseThrow();
        assertThat(selfHosted.selfHosted()).isTrue();
        assertThat(selfHosted.key()).isEqualTo(ProviderCatalogue.KeyRule.OPTIONAL);
    }

    @Test
    void everyBuiltInProviderIsCalledOverHttpsAndSuggestsThreeModels() {
        for (ProviderCatalogue.Provider p : catalogue.all()) {
            if (!p.selfHosted()) {
                assertThat(p.baseUrl()).startsWith("https://");
                assertThat(p.suggested().quick()).isNotBlank();
                assertThat(p.suggested().everyday()).isNotBlank();
                assertThat(p.suggested().strongest()).isNotBlank();
                assertThat(p.key()).isEqualTo(ProviderCatalogue.KeyRule.REQUIRED);
            }
        }
    }

    @Test
    void aProviderMustBeCalledOverHttps() {
        String yaml = """
                version: 1
                providers:
                  - id: plain
                    label: Plain
                    format: openai-chat
                    baseUrl: http://example.com/v1
                    key: required
                    effort: none
                    suggested: {quick: a, everyday: b, strongest: c}
                """;
        assertThatThrownBy(() -> new ProviderCatalogue(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8))))
                .hasMessageContaining("https");
    }
}
