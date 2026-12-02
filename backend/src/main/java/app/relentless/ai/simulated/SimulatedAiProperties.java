package app.relentless.ai.simulated;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * What answers when the app calls Claude ({@code relentless.ai}, TEST-STRATEGY §4.2, SPEC D40).
 *
 * @param gateway {@code anthropic}, the real API and the only value prod accepts, or
 *     {@code simulated}, canned answers that cost nothing
 * @param simulated how simulated answers behave
 */
@Validated
@ConfigurationProperties("relentless.ai")
public record SimulatedAiProperties(
        @DefaultValue("anthropic") @NotNull Gateway gateway,
        @DefaultValue Simulated simulated) {

    /** Who answers. */
    public enum Gateway {
        ANTHROPIC,
        SIMULATED
    }

    /**
     * @param firstToken the wait before the first words, as Claude's time to first token
     * @param tokensPerSecond how fast the words then arrive
     * @param failureRate the share of calls that fail as Claude does when it can't be reached, 0
     *     to 1, to test retries and the graceful message under load
     */
    public record Simulated(
            @DefaultValue("300ms") @NotNull Duration firstToken,
            @DefaultValue("80") @Positive int tokensPerSecond,

            @DefaultValue("0") @DecimalMin("0") @DecimalMax("1")
            double failureRate) {}
}
