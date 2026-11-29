package app.relentless.consent;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** First-run consent and withdrawal (FR-ACC-03, FR-DATA-04, SPEC §9.4). */
class ConsentIntegrationTest extends IntegrationTest {

    @Test
    void aNewUserHasNoConsentsYet() {
        TestUser user = api.registerUser();

        JsonNode consents = api.body(api.get("/api/v1/me/consents", user.accessToken()));

        assertThat(consents.get("complete").booleanValue()).isFalse();
        assertThat(consents.get("consents").findValuesAsString("kind"))
                .containsExactly("TERMS", "PRIVACY", "HEALTH_DATA", "AI_PROCESSING");
        assertThat(consents.get("consents").findValues("currentVersion")).allMatch(v -> v.intValue() == 1);
    }

    @Test
    void grantingAllFourCompletesOnboarding() {
        TestUser user = api.registerUser();

        MvcTestResult result = grantAll(user);

        assertThat(result).hasStatusOk();
        JsonNode consents = api.body(result);
        assertThat(consents.get("complete").booleanValue()).isTrue();
        assertThat(consents.get("consents").findValues("grantedAt")).allMatch(v -> !v.isNull());
        assertThat(auditActions(user.id()).stream().filter("CONSENT_GRANTED"::equals))
                .hasSize(4);
    }

    @Test
    void grantingIsIdempotent() {
        TestUser user = api.registerUser();
        grantAll(user);

        grantAll(user);

        assertThat(consentRows(user.id())).isEqualTo(4);
    }

    @Test
    void grantingNeedsTheCurrentVersion() {
        TestUser user = api.registerUser();

        MvcTestResult result =
                api.post("/api/v1/me/consents", user.accessToken(), decisions(decision("TERMS", "GRANT", 2)));

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(api.body(result).get("currentVersion").intValue()).isEqualTo(1);
        assertThat(api.post(
                        "/api/v1/me/consents",
                        user.accessToken(),
                        decisions(Map.of("kind", "TERMS", "action", "GRANT"))))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void aiProcessingCanBeWithdrawnAndGrantedAgainKeepingHistory() {
        TestUser user = api.registerUser();
        grantAll(user);

        JsonNode withdrawn = api.body(api.post(
                "/api/v1/me/consents", user.accessToken(), decisions(decision("AI_PROCESSING", "WITHDRAW", null))));

        assertThat(withdrawn.get("complete").booleanValue()).isFalse();
        JsonNode ai = withdrawn.get("consents").get(3);
        assertThat(ai.get("current").booleanValue()).isFalse();
        assertThat(ai.get("withdrawnAt").isNull()).isFalse();
        assertThat(auditActions(user.id())).contains("CONSENT_WITHDRAWN");

        api.post("/api/v1/me/consents", user.accessToken(), decisions(decision("AI_PROCESSING", "GRANT", 1)));

        assertThat(consentRows(user.id())).isEqualTo(5);
        assertThat(api.body(api.get("/api/v1/me/consents", user.accessToken()))
                        .get("complete")
                        .booleanValue())
                .isTrue();
    }

    @Test
    void termsAndPrivacyCannotBeWithdrawn() {
        TestUser user = api.registerUser();
        grantAll(user);

        assertThat(api.post("/api/v1/me/consents", user.accessToken(), decisions(decision("TERMS", "WITHDRAW", null))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post(
                        "/api/v1/me/consents", user.accessToken(), decisions(decision("PRIVACY", "WITHDRAW", null))))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void anEmptyRequestIsRefused() {
        TestUser user = api.registerUser();

        assertThat(api.post("/api/v1/me/consents", user.accessToken(), Map.of("decisions", List.of())))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    private MvcTestResult grantAll(TestUser user) {
        return api.post(
                "/api/v1/me/consents",
                user.accessToken(),
                decisions(
                        decision("TERMS", "GRANT", 1),
                        decision("PRIVACY", "GRANT", 1),
                        decision("HEALTH_DATA", "GRANT", 1),
                        decision("AI_PROCESSING", "GRANT", 1)));
    }

    @SafeVarargs
    private static Map<String, Object> decisions(Map<String, Object>... decisions) {
        return Map.of("decisions", List.of(decisions));
    }

    private static Map<String, Object> decision(String kind, String action, Integer version) {
        return version == null
                ? Map.of("kind", kind, "action", action)
                : Map.of("kind", kind, "action", action, "version", version);
    }

    private static int consentRows(UUID userId) {
        return ownerJdbc().queryForObject("select count(*) from app.consent where user_id = ?", Integer.class, userId);
    }

    private static List<String> auditActions(UUID userId) {
        return ownerJdbc()
                .queryForList("select action from app.audit_event where user_id = ? order by at", String.class, userId);
    }
}
