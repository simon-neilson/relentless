package app.relentless.ai;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Connection settings for the Anthropic API ({@code relentless.anthropic}).
 *
 * @param apiKey from {@code ANTHROPIC_API_KEY} (Secret Manager); may be empty locally
 */
@Validated
@ConfigurationProperties("relentless.anthropic")
public record AnthropicProperties(
        String apiKey,
        @NotNull Duration timeout,
        @PositiveOrZero int maxRetries) {

    @Override
    public String toString() {
        return "AnthropicProperties[apiKey=***, timeout=" + timeout + ", maxRetries=" + maxRetries + "]";
    }
}
