package app.relentless.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.anthropic.client.AnthropicClient;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class AnthropicConfigTest {

    @Test
    void buildsTheClientWithoutCallingTheApi() {
        AnthropicClient client =
                new AnthropicConfig().anthropicClient(new AnthropicProperties("test-key", Duration.ofSeconds(30), 2));

        assertThat(client.messages()).isNotNull();
        client.close();
    }

    @Test
    void buildsTheClientWithoutAKey() {
        AnthropicClient client =
                new AnthropicConfig().anthropicClient(new AnthropicProperties("", Duration.ofSeconds(30), 2));

        assertThat(client).isNotNull();
        client.close();
    }

    @Test
    void propertiesNeverPrintTheKey() {
        assertThat(new AnthropicProperties("very-secret-value", Duration.ofSeconds(1), 0).toString())
                .doesNotContain("very-secret-value");
    }
}
