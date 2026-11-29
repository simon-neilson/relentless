package app.relentless.coach.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

class ModelPricesTest {

    private final ModelPrices prices = new ModelPrices();

    @Test
    void theDefaultModelsHavePrices() {
        assertThat(prices.find("claude-opus-5-5")).isPresent();
        assertThat(prices.find("claude-sonnet-5-5")).isPresent();
        assertThat(prices.find("claude-haiku-5-5")).isPresent();
    }

    @Test
    void aCallIsCostedPerKindOfTokenInAustralianDollars() {
        // Opus 5.5: US$4 in, US$20 out, US$0.20 cache read, US$5 cache write, per million; A$1.55 per US$1.
        TokenUsage usage = new TokenUsage(10_000, 2_000, 50_000, 20_000);

        // 0.04 + 0.04 + 0.01 + 0.10 = US$0.19 = A$0.2945
        assertThat(prices.costAud("claude-opus-5-5", usage)).isEqualByComparingTo("0.294500");
    }

    @Test
    void anUnknownModelIsCostedAsTheDearestListedOne() {
        TokenUsage usage = new TokenUsage(0, 1_000_000, 0, 0);

        assertThat(prices.costAud("claude-made-up", usage))
                .isEqualByComparingTo(prices.costAud("claude-opus-5", usage));
    }

    @Test
    void nothingUsedCostsNothing() {
        assertThat(prices.costAud("claude-haiku-5-5", TokenUsage.NONE)).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void aModelWithoutAllFourPricesStopsStartUp() {
        String yaml = "version: 1\naudPerUsd: 1.55\nmodels:\n  claude-x:\n    input: 1\n    output: 2\n";

        assertThatThrownBy(() -> new ModelPrices(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("claude-x");
    }
}
