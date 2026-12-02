package app.relentless.sources;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.sources.SourceRegistry.Route;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

/** The source registry is configuration, checked when it loads (FR-SRC-01, FR-SRC-05). */
class SourceRegistryTest {

    @Test
    void theShippedRegistryLoadsAndTiesNoSourceToAType() {
        SourceRegistry registry = new SourceRegistry();
        assertThat(registry.all()).isNotEmpty();
        assertThat(registry.all()).allSatisfy(source -> {
            assertThat(source.reads()).isNotBlank();
            assertThat(source.why()).isNotBlank();
            if (source.route() == Route.API) {
                assertThat(source.termsReadOn()).isNotNull();
            }
        });
    }

    @Test
    void aServicesApiCantJoinBeforeItsTermsAreRead() {
        assertThatThrownBy(() -> load("""
                        version: 1
                        sources:
                          - key: made_up_service
                            name: Made-up service
                            route: api
                            records: [sessions]
                            coachSees: true
                            reads: What you did there.
                            why: So it counts.
                        """)).hasMessageContaining("terms");
    }

    @Test
    void aSourceWithTermsReadLoads() {
        SourceRegistry registry = load("""
                version: 1
                sources:
                  - key: made_up_service
                    name: Made-up service
                    route: api
                    records: [sessions, totals]
                    coachSees: false
                    platforms: [web]
                    reads: What you did there.
                    why: So it counts.
                    terms:
                      readOn: 2026-12-02
                      allow: Reading a person's own records for their own use.
                """);
        var source = registry.find("made_up_service").orElseThrow();
        assertThat(source.route().mapped()).isTrue();
        assertThat(source.records()).hasSize(2);
        assertThat(source.coachSees()).isFalse();
    }

    @Test
    void anUnknownRouteOrPlatformStopsStartUp() {
        String base = """
                version: 1
                sources:
                  - key: made_up
                    name: Made up
                    route: %s
                    records: [sessions]
                    coachSees: true
                    platforms: [%s]
                    reads: What.
                    why: Why.
                """;
        assertThatThrownBy(() -> load(base.formatted("telepathy", "android"))).hasMessageContaining("route");
        assertThatThrownBy(() -> load(base.formatted("timer", "toaster"))).hasMessageContaining("platform");
    }

    private static SourceRegistry load(String yaml) {
        return new SourceRegistry(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8)));
    }
}
