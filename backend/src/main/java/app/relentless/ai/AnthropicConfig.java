package app.relentless.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.util.StringUtils;

/**
 * The Anthropic API client (SPEC §6.1). Only the backend calls Claude, through this one client.
 *
 * <p>No AI features use it yet. It's created lazily, on first use, so it adds nothing to start-up
 * time and the app starts without an API key (locally, or before the key is added).
 */
@Configuration
class AnthropicConfig {

    @Bean
    @Lazy
    AnthropicClient anthropicClient(AnthropicProperties properties) {
        AnthropicOkHttpClient.Builder builder =
                AnthropicOkHttpClient.builder().timeout(properties.timeout()).maxRetries(properties.maxRetries());
        if (StringUtils.hasText(properties.apiKey())) {
            builder.apiKey(properties.apiKey());
        }
        return builder.build();
    }
}
