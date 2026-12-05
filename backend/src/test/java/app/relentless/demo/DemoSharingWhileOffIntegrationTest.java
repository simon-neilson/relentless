package app.relentless.demo;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * While sharing's switch is off for everyone, the demo trainer and their people still show it (SPEC
 * FR-SHR-12, FR-SHR-13), and nobody else sees it at all.
 */
@TestPropertySource(properties = "relentless.sharing.enabled=false")
class DemoSharingWhileOffIntegrationTest extends IntegrationTest {

    @Test
    void theDemoTrainerSeesTheirPeopleAndARealAccountSeesNoSharing() {
        TestApi.TestUser real = api.registerUser();
        assertThat(api.get("/api/v1/me/shares", real.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.get("/api/v1/people", real.accessToken())).hasStatus(HttpStatus.NOT_FOUND);

        JsonNode trainer = null;
        for (JsonNode profile : api.body(api.get("/api/v1/auth/demo", null)).get("profiles")) {
            if (profile.get("name").asString().startsWith("Marco")) {
                trainer = profile;
            }
        }
        assertThat(trainer).isNotNull();
        MvcTestResult signedIn = api.post(
                "/api/v1/auth/demo",
                null,
                Map.of("profileId", trainer.get("id").asString(), "timezone", TestApi.TIMEZONE));
        String access = api.body(signedIn).get("accessToken").asString();

        assertThat(DemoAccountsIntegrationTest.people(api, access, 5).size()).isEqualTo(5);
    }
}
