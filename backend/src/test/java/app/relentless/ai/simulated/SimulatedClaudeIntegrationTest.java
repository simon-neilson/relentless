package app.relentless.ai.simulated;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;

/** With the switch on, the app's own gateways answer from SimulatedClaude and the real ones aren't made. */
@TestPropertySource(properties = "relentless.ai.gateway=simulated")
class SimulatedClaudeIntegrationTest extends IntegrationTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void theSwitchReplacesBothGateways() {
        Map<String, app.relentless.ai.ClaudeGateway> gateways =
                context.getBeansOfType(app.relentless.ai.ClaudeGateway.class);
        Map<String, app.relentless.coach.agent.ClaudeGateway> coach =
                context.getBeansOfType(app.relentless.coach.agent.ClaudeGateway.class);

        assertThat(gateways.values()).hasAtLeastOneElementOfType(SimulatedClaudeGateway.class);
        assertThat(coach.values()).hasAtLeastOneElementOfType(SimulatedCoachGateway.class);
        assertThat(gateways.values())
                .noneMatch(g -> g.getClass().getSimpleName().equals("AnthropicClaudeGateway"));
        assertThat(coach.values()).noneMatch(g -> g.getClass().getSimpleName().equals("StreamingClaudeGateway"));
    }

    @Test
    void theAppIsToldClaudeIsSimulated() {
        var user = api.registerUser();

        assertThat(api.body(api.get("/api/v1/ai/status", user.accessToken()))
                        .get("simulated")
                        .asBoolean())
                .isTrue();
    }
}
