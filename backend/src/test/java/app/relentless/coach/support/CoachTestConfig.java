package app.relentless.coach.support;

import app.relentless.coach.tools.CoachTool;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.json.JsonMapper;

/**
 * Applies to every test that starts the app: Claude is a recording, so no test ever calls it, and the
 * tools other milestones will provide answer from fixtures.
 */
@Configuration(proxyBeanMethods = false)
public class CoachTestConfig {

    @Bean
    @Primary
    RecordedClaudeGateway recordedClaudeGateway() {
        return new RecordedClaudeGateway();
    }

    @Bean
    FixtureTools fixtureTools(JsonMapper json) {
        return new FixtureTools(json);
    }

    @Bean
    CoachTool fixtureGetStats(FixtureTools fixtures) {
        return fixtures.tool("get_stats");
    }

    @Bean
    CoachTool fixtureGetTrend(FixtureTools fixtures) {
        return fixtures.tool("get_trend");
    }

    @Bean
    CoachTool fixtureGetDay(FixtureTools fixtures) {
        return fixtures.tool("get_day");
    }

    @Bean
    CoachTool fixtureGetSession(FixtureTools fixtures) {
        return fixtures.tool("get_session");
    }

    @Bean
    CoachTool fixtureGetProgram(FixtureTools fixtures) {
        return fixtures.tool("get_program");
    }
}
