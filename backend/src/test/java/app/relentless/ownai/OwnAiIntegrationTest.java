package app.relentless.ownai;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Connecting and disconnecting a person's own AI (FR-OWN-01, FR-OWN-06, FR-OWN-07, FR-OWN-08). Made-up keys. */
class OwnAiIntegrationTest extends IntegrationTest {

    private static final String OWN = "/api/v1/ai/own";
    private static final String KEY = "sk-test-made-up-key-0000-abcd";

    @Test
    void theProvidersAreListedAndNothingIsConnected() {
        TestUser user = Consents.consentedUser(api);
        JsonNode status = api.body(api.get(OWN, user.accessToken()));
        assertThat(status.get("enabled").booleanValue()).isTrue();
        assertThat(status.get("providers")).hasSize(5);
        assertThat(status.get("connection").isNull()).isTrue();
    }

    @Test
    void aKeyIsStoredEncryptedAndNeverReturned() {
        TestUser user = Consents.consentedUser(api);
        JsonNode connection = api.body(api.put(OWN, user.accessToken(), connect("openai", null, KEY)));
        assertThat(connection.get("provider").stringValue()).isEqualTo("openai");
        assertThat(connection.get("keyLast4").stringValue()).isEqualTo("abcd");
        assertThat(connection.toString()).doesNotContain(KEY);
        assertThat(api.text(api.get(OWN, user.accessToken()))).doesNotContain(KEY);

        String stored = ownerJdbc()
                .queryForObject("select api_key from app.own_ai_connection where user_id = ?", String.class, user.id());
        assertThat(stored).startsWith("v1.").doesNotContain(KEY);

        // The consent names the provider (FR-OWN-08): it's granted with the connection.
        assertThat(consentCurrent(user)).isTrue();

        // Changing the models keeps the key when none is sent.
        Map<String, Object> change = connect("openai", null, null);
        assertThat(api.body(api.put(OWN, user.accessToken(), change))
                        .get("keyLast4")
                        .stringValue())
                .isEqualTo("abcd");
    }

    @Test
    void theExportNamesTheProviderButNeverTheKey() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put(OWN, user.accessToken(), connect("xai", null, KEY))).hasStatusOk();
        String export = api.text(api.post("/api/v1/me/export", user.accessToken(), null));
        assertThat(export).contains("ownAi").contains("xai").doesNotContain(KEY);
    }

    @Test
    void disconnectingErasesTheKeyAndWithdrawsTheConsent() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put(OWN, user.accessToken(), connect("anthropic", null, KEY)))
                .hasStatusOk();
        assertThat(api.delete(OWN, user.accessToken(), null)).hasStatus(HttpStatus.NO_CONTENT);
        Integer rows = ownerJdbc()
                .queryForObject(
                        "select count(*) from app.own_ai_connection where user_id = ?", Integer.class, user.id());
        assertThat(rows).isZero();
        assertThat(consentCurrent(user)).isFalse();
        assertThat(api.body(api.get(OWN, user.accessToken())).get("connection").isNull())
                .isTrue();
    }

    @Test
    void aKeyIsNeededWhereTheProviderNeedsOne() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put(OWN, user.accessToken(), connect("google", null, null)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.put(OWN, user.accessToken(), connect("nobody", null, KEY)))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aSelfHostedAddressMustBePublicHttps() {
        TestUser user = Consents.consentedUser(api);
        for (String bad : List.of("https://10.0.0.5/v1", "https://169.254.169.254/v1", "ftp://models.example.com")) {
            assertThat(api.put(OWN, user.accessToken(), connect("self-hosted", bad, null)))
                    .hasStatus(HttpStatus.BAD_REQUEST);
        }
        JsonNode ok = api.body(
                api.put(OWN, user.accessToken(), connect("self-hosted", "https://models.example.com/v1/", null)));
        assertThat(ok.get("baseUrl").stringValue()).isEqualTo("https://models.example.com/v1");
        assertThat(ok.get("keyLast4").isNull()).isTrue();
        String stored = ownerJdbc()
                .queryForObject(
                        "select base_url from app.own_ai_connection where user_id = ?", String.class, user.id());
        assertThat(stored).doesNotContain("example.com");
    }

    @Test
    void someoneElsesConnectionIsNeverSeen() {
        TestUser owner = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        assertThat(api.put(OWN, owner.accessToken(), connect("openai", null, KEY)))
                .hasStatusOk();
        assertThat(api.body(api.get(OWN, other.accessToken())).get("connection").isNull())
                .isTrue();
    }

    private static boolean consentCurrent(TestUser user) {
        List<Boolean> latest = ownerJdbc()
                .queryForList(
                        "select withdrawn_at is null from app.consent where user_id = ? and kind = 'OWN_AI'"
                                + " order by granted_at desc limit 1",
                        Boolean.class,
                        user.id());
        return !latest.isEmpty() && latest.getFirst();
    }

    private static Map<String, Object> connect(String provider, String baseUrl, String key) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("provider", provider);
        body.put("baseUrl", baseUrl);
        body.put("apiKey", key);
        body.put(
                "models", Map.of("quick", "model-quick", "everyday", "model-everyday", "strongest", "model-strongest"));
        body.put("whenUnable", "RELENTLESS");
        body.put("consentVersion", 1);
        return body;
    }
}
