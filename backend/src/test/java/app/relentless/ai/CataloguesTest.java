package app.relentless.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.ai.usage.UsageRecord;
import app.relentless.context.SectionTemplates;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

/** The model catalogue and task defaults are configuration, checked when they load (FR-AI-01, FR-AI-04). */
class CataloguesTest {

    private final ModelCatalogue models = new ModelCatalogue();

    @Test
    void theShippedFilesLoad() {
        TaskCatalogue tasks = new TaskCatalogue(models, new SectionTemplates());

        assertThat(models.all())
                .extracting(ModelCatalogue.Model::id)
                .containsExactly("claude-haiku-5-5", "claude-sonnet-5-5", "claude-opus-5-5");
        assertThat(tasks.find("assistant").orElseThrow().model()).isEqualTo("claude-haiku-5-5");
        assertThat(tasks.find("assistant").orElseThrow().escalation()).isEqualTo("claude-sonnet-5-5");
        assertThat(tasks.find("photo").orElseThrow().model()).isEqualTo("claude-sonnet-5-5");
        assertThat(tasks.find("backfill").orElseThrow().effort()).isEqualTo("medium");
        assertThat(tasks.find("import_map").orElseThrow().escalation()).isEqualTo("claude-opus-5-5");
        // D66: the nutritionist on Haiku, the briefing on Sonnet, Ask still on Opus.
        assertThat(tasks.find("briefing").orElseThrow().model()).isEqualTo("claude-sonnet-5-5");
        assertThat(tasks.find("nutritionist").orElseThrow().model()).isEqualTo("claude-haiku-5-5");
        assertThat(tasks.find("nutritionist").orElseThrow().escalation()).isEqualTo("claude-sonnet-5-5");
        assertThat(tasks.find("ask").orElseThrow().model()).isEqualTo("claude-opus-5-5");
        assertThat(tasks.find("context_extract").orElseThrow().model()).isEqualTo("claude-opus-5-5");
        assertThat(models.get("claude-haiku-5-5").serverFallback()).isFalse();
        assertThat(models.get("claude-opus-5-5").serverFallback()).isTrue();
        assertThat(models.get("claude-haiku-5-5").tier()).isEqualTo("quick");
        assertThat(models.get("claude-sonnet-5-5").tier()).isEqualTo("everyday");
        assertThat(models.get("claude-opus-5-5").tier()).isEqualTo("strongest");
    }

    @Test
    void theOperatorsOverridePutsATaskOnAnotherModel() {
        TaskCatalogue tasks = new TaskCatalogue(
                models,
                new SectionTemplates(),
                new TaskModelOverrides("nutritionist=claude-opus-5-5,assistant=claude-sonnet-5-5", models));

        assertThat(tasks.find("nutritionist").orElseThrow().model()).isEqualTo("claude-opus-5-5");
        // Escalating from Opus to the cheaper Sonnet would gain nothing, so it's dropped.
        assertThat(tasks.find("nutritionist").orElseThrow().escalation()).isNull();
        assertThat(tasks.find("nutritionist").orElseThrow().effort()).isEqualTo("medium");
        // Sonnet to Sonnet is no escalation either.
        assertThat(tasks.find("assistant").orElseThrow().model()).isEqualTo("claude-sonnet-5-5");
        assertThat(tasks.find("assistant").orElseThrow().escalation()).isNull();
        assertThat(tasks.find("briefing").orElseThrow().model()).isEqualTo("claude-sonnet-5-5");
    }

    @Test
    void aBadOverrideStopsTheApp() {
        assertThatThrownBy(() -> new TaskModelOverrides("briefing=claude-opus-9", models))
                .hasMessageContaining("isn't in the catalogue");
        assertThatThrownBy(() -> new TaskModelOverrides("briefing", models)).hasMessageContaining("task=model pairs");
        assertThatThrownBy(() -> new TaskModelOverrides("ask=claude-opus-5-5,ask=claude-sonnet-5-5", models))
                .hasMessageContaining("twice");
        assertThat(new TaskModelOverrides(" ", models).all()).isEmpty();
    }

    @Test
    void aModelNeedsATier() {
        String yaml = """
                version: 1
                audPerUsd: 1.5
                models:
                  - id: claude-x
                    label: X
                    prices: {input: 1, output: 2, cacheWrite: 1.25, cacheRead: 0.1}
                    efforts: [low]
                """;
        assertThatThrownBy(() -> new ModelCatalogue(resource(yaml))).hasMessageContaining("needs a tier");
    }

    @Test
    void aModelNeedsItsPrices() {
        String yaml = """
                version: 1
                audPerUsd: 1.5
                models:
                  - id: claude-x
                    label: X
                    prices: {input: 1, output: 2, cacheWrite: 1.25}
                    efforts: [low]
                """;
        assertThatThrownBy(() -> new ModelCatalogue(resource(yaml))).hasMessageContaining("four prices");
    }

    @Test
    void aTaskMustUseAKnownModelAndEffort() {
        String unknownModel = """
                version: 1
                tasks:
                  - {key: assistant, model: claude-nope, effort: low, maxOutputTokens: 4096, timeoutSeconds: 30}
                """;
        assertThatThrownBy(() -> new TaskCatalogue(resource(unknownModel), models, List.of("assistant")))
                .hasMessageContaining("unknown model");
        String badEffort = """
                version: 1
                tasks:
                  - {key: assistant, model: claude-haiku-5-5, effort: turbo, maxOutputTokens: 4096, timeoutSeconds: 30}
                """;
        assertThatThrownBy(() -> new TaskCatalogue(resource(badEffort), models, List.of("assistant")))
                .hasMessageContaining("effort");
        String missingTask = """
                version: 1
                tasks:
                  - {key: assistant, model: claude-haiku-5-5, effort: low, maxOutputTokens: 4096, timeoutSeconds: 30}
                """;
        assertThatThrownBy(() -> new TaskCatalogue(resource(missingTask), models, List.of("assistant", "ask")))
                .hasMessageContaining("exactly the tasks");
    }

    @Test
    void callsAreCostedInAustralianDollarsFromTheCatalogue() {
        var ledger = new app.relentless.ai.usage.UsageLedger(
                null, null, models, null, null, null, app.relentless.ai.usage.RunSpendCap.none());

        // A million input tokens on Haiku is US$0.10; on Opus, a million output tokens is US$20.
        assertThat(ledger.costAud(usage("claude-haiku-5-5", 1_000_000, 0, 0, 0)))
                .isEqualByComparingTo("0.155");
        assertThat(ledger.costAud(usage("claude-opus-5-5", 0, 1_000_000, 0, 0))).isEqualByComparingTo("31.00");
        assertThat(ledger.costAud(usage("claude-sonnet-5-5", 0, 0, 1_000_000, 1_000_000)))
                .isEqualByComparingTo(String.valueOf((0.10 + 2.50) * 1.55));
        assertThat(ledger.costAud(usage("claude-unknown", 1_000_000, 0, 0, 0))).isZero();
    }

    private static UsageRecord usage(String model, long in, long out, long cacheRead, long cacheWrite) {
        return new UsageRecord(
                UUID.randomUUID(), "assistant", model, null, in, out, cacheRead, cacheWrite, 10, false, 0, null);
    }

    private static ByteArrayResource resource(String yaml) {
        return new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8));
    }
}
