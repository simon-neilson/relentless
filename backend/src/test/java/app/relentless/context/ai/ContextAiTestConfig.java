package app.relentless.context.ai;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.json.JsonMapper;

/**
 * Puts {@link ScriptedContextModel} in place of Claude for every {@code @SpringBootTest}. It's a
 * plain configuration in the test sources, so component scanning finds it and every test shares
 * one application context.
 */
@Configuration
class ContextAiTestConfig {

    @Bean
    @Primary
    ScriptedContextModel scriptedContextModel(JsonMapper json) {
        return new ScriptedContextModel(json);
    }
}
