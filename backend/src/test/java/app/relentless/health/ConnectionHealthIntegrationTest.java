package app.relentless.health;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** The detailed connection health check (FR-SET-05), against a real database. */
class ConnectionHealthIntegrationTest extends IntegrationTest {

    private static final String HEALTH = "/api/v1/health";

    @Test
    void theDetailedCheckNeedsSignIn() {
        assertThat(mvc.get().uri(HEALTH)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void thePublicCheckSaysOnlyUpOrDown() {
        JsonNode body = api.body(mvc.get().uri("/actuator/health").exchange());

        assertThat(body.get("status").stringValue()).isEqualTo("UP");
        assertThat(body.has("components")).isFalse();
        assertThat(body.has("details")).isFalse();
    }

    @Test
    void eachServiceIsReportedInOrder() {
        TestUser user = Consents.consentedUser(api);

        JsonNode body = api.body(api.get(HEALTH, user.accessToken()));

        assertThat(body.get("checkedAt").isString()).isTrue();
        assertThat(keys(body))
                .containsExactly(
                        "DATABASE",
                        "ENCRYPTION",
                        "AI_SERVICE",
                        "COACH",
                        "NUTRITIONIST",
                        "LOG_ASSISTANT",
                        "AI_BUDGET",
                        "DEVICE_SYNC");
        Map<String, JsonNode> byKey = byKey(body);
        assertThat(byKey.get("DATABASE").get("state").stringValue()).isIn("OK", "SLOW");
        assertThat(byKey.get("DATABASE").get("latencyMs").isInt()).isTrue();
        // Tests wrap data keys with a local key.
        assertThat(byKey.get("ENCRYPTION").get("state").stringValue()).isIn("OK", "SLOW");
        // Tests have no Anthropic key, so nothing is sent to Anthropic.
        assertThat(byKey.get("AI_SERVICE").get("reason").stringValue()).isEqualTo("NOT_CONFIGURED");
        assertThat(byKey.get("NUTRITIONIST").get("state").stringValue()).isEqualTo("DOWN");
        assertThat(byKey.get("NUTRITIONIST").get("model").stringValue()).startsWith("Claude ");
        assertThat(byKey.get("AI_BUDGET").get("state").stringValue()).isEqualTo("OK");
        assertThat(byKey.get("AI_BUDGET").get("percentUsed").intValue()).isZero();
        assertThat(byKey.get("DEVICE_SYNC").get("state").stringValue()).isEqualTo("OFF");
        assertThat(byKey.get("DEVICE_SYNC").get("reason").stringValue()).isEqualTo("NEVER_SYNCED");
    }

    @Test
    void withoutConsentToAiTheHelpersAreOffNotBroken() {
        TestUser user = api.registerUser();

        Map<String, JsonNode> byKey = byKey(api.body(api.get(HEALTH, user.accessToken())));

        for (String helper : List.of("COACH", "NUTRITIONIST", "LOG_ASSISTANT", "AI_BUDGET")) {
            assertThat(byKey.get(helper).get("state").stringValue()).as(helper).isEqualTo("OFF");
            assertThat(byKey.get(helper).get("reason").stringValue()).as(helper).isEqualTo("CONSENT_WITHDRAWN");
        }
    }

    @Test
    void nothingInternalIsSaid() {
        TestUser user = Consents.consentedUser(api);

        String text = api.text(api.get(HEALTH, user.accessToken()));

        assertThat(text)
                .doesNotContainIgnoringCase("exception")
                .doesNotContain("jdbc")
                .doesNotContain("projects/");
    }

    private static List<String> keys(JsonNode body) {
        return body.get("services")
                .valueStream()
                .map(s -> s.get("key").stringValue())
                .toList();
    }

    private static Map<String, JsonNode> byKey(JsonNode body) {
        Map<String, JsonNode> byKey = new HashMap<>();
        body.get("services").forEach(s -> byKey.put(s.get("key").stringValue(), s));
        return byKey;
    }
}
