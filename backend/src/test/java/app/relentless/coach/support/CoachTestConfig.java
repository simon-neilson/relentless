package app.relentless.coach.support;

import app.relentless.ai.usage.RunSpendCap;
import app.relentless.coach.tools.CoachTool;
import com.anthropic.client.AnthropicClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import tools.jackson.databind.json.JsonMapper;

/**
 * Applies to every test that starts the app: Claude is a recording, so no test ever calls it, and the
 * coach's data tools answer from fixtures, unless the profile {@code real-tools} is active. The evals
 * keep the fixtures but call Claude.
 */
@Configuration(proxyBeanMethods = false)
public class CoachTestConfig {

    /** Tests with the profile {@code real-tools} get the real tools from the registry instead. */
    static final String FIXTURES = "!real-tools";

    /** Not for the evals (profile {@code eval}), which call Claude for real (SPEC §6.9). */
    @Bean
    @Primary
    @Profile("!eval")
    RecordedClaudeGateway recordedClaudeGateway(ObjectProvider<AnthropicClient> client, RunSpendCap cap) {
        return new RecordedClaudeGateway(client::getObject, cap);
    }

    @Bean
    FixtureTools fixtureTools(JsonMapper json) {
        return new FixtureTools(json);
    }

    @Bean
    @Profile(FIXTURES)
    CoachTool fixtureGetStats(FixtureTools fixtures) {
        return fixtures.tool("get_stats");
    }

    @Bean
    @Profile(FIXTURES)
    CoachTool fixtureGetTrend(FixtureTools fixtures) {
        return fixtures.tool("get_trend");
    }

    @Bean
    @Profile(FIXTURES)
    CoachTool fixtureGetDay(FixtureTools fixtures) {
        return fixtures.tool("get_day");
    }

    @Bean
    @Profile(FIXTURES)
    CoachTool fixtureGetSession(FixtureTools fixtures) {
        return fixtures.tool("get_session");
    }

    @Bean
    @Profile(FIXTURES)
    CoachTool fixtureGetProgram(FixtureTools fixtures) {
        return fixtures.tool("get_program");
    }
}
