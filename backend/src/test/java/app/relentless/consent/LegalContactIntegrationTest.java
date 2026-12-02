package app.relentless.consent;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/** Who runs Relentless, from deploy-time settings, for the privacy notice (SPEC §9.1). */
@TestPropertySource(
        properties = {
            "relentless.operator.name=Example Operator",
            "relentless.operator.privacy-email= privacy@example.com "
        })
class LegalContactIntegrationTest extends IntegrationTest {

    @Test
    void aSignedInUserGetsTheOperatorsNameAndPrivacyEmail() {
        TestUser user = api.registerUser();

        JsonNode contact = api.body(api.get("/api/v1/legal/contact", user.accessToken()));

        assertThat(contact.get("operatorName").asString()).isEqualTo("Example Operator");
        assertThat(contact.get("privacyEmail").asString()).isEqualTo("privacy@example.com");
    }

    @Test
    void itIsOnlyForSignedInUsers() {
        assertThat(api.get("/api/v1/legal/contact", null)).hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
