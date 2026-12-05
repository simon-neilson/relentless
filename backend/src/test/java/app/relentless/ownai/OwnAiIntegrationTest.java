package app.relentless.ownai;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Connecting and disconnecting a person's own AI (FR-OWN-01, FR-OWN-06, FR-OWN-07, FR-OWN-08). Made-up
 * keys, and a fake self-hosted server, so nothing here calls a real provider.
 */
class OwnAiIntegrationTest extends IntegrationTest {

    private static final String OWN = "/api/v1/ai/own";
    private static final String KEY = "sk-test-made-up-key-0000-abcd";
    private static final String SELF_HOSTED = "self-hosted";

    private FakeChatServer model;

    @BeforeEach
    void startModel() {
        model = new FakeChatServer();
    }

    @AfterEach
    void stopModel() {
        model.close();
    }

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
        JsonNode connection = api.body(api.put(OWN, user.accessToken(), connect(SELF_HOSTED, model.baseUrl(), KEY)));
        assertThat(connection.get("provider").stringValue()).isEqualTo(SELF_HOSTED);
        assertThat(connection.get("keyLast4").stringValue()).isEqualTo("abcd");
        assertThat(connection.toString()).doesNotContain(KEY);
        assertThat(api.text(api.get(OWN, user.accessToken()))).doesNotContain(KEY);

        String stored = ownerJdbc()
                .queryForObject("select api_key from app.own_ai_connection where user_id = ?", String.class, user.id());
        assertThat(stored).startsWith("v1.").doesNotContain(KEY);

        // The consent names the provider (FR-OWN-08): it's granted with the connection.
        assertThat(consentCurrent(user)).isTrue();

        // Changing the models keeps the key when none is sent.
        Map<String, Object> change = connect(SELF_HOSTED, model.baseUrl(), null);
        assertThat(api.body(api.put(OWN, user.accessToken(), change))
                        .get("keyLast4")
                        .stringValue())
                .isEqualTo("abcd");
    }

    @Test
    void theExportNamesTheProviderButNeverTheKey() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put(OWN, user.accessToken(), connect(SELF_HOSTED, model.baseUrl(), KEY)))
                .hasStatusOk();
        String export = api.text(api.post("/api/v1/me/export", user.accessToken(), null));
        assertThat(export).contains("ownAi").contains(SELF_HOSTED).doesNotContain(KEY);
    }

    @Test
    void disconnectingErasesTheKeyAndWithdrawsTheConsent() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put(OWN, user.accessToken(), connect(SELF_HOSTED, model.baseUrl(), KEY)))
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
    void aCancelledAttemptNeverSavesAndALateCancelSaysItConnected() {
        TestUser user = Consents.consentedUser(api);
        UUID cancelled = UUID.randomUUID();
        // Cancelled while its check ran: the check finishes, but nothing is saved or consented.
        assertThat(api.post(OWN + "/attempts/" + cancelled + "/cancel", user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(api.post(OWN + "/attempts/" + cancelled + "/cancel", user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        Map<String, Object> body = connect(SELF_HOSTED, model.baseUrl(), KEY);
        body.put("attemptId", cancelled);
        assertThat(api.put(OWN, user.accessToken(), body)).hasStatus(HttpStatus.CONFLICT);
        assertThat(api.body(api.get(OWN, user.accessToken())).get("connection").isNull())
                .isTrue();
        assertThat(consentCurrent(user)).isFalse();

        // Saved before the cancel came: the cancel says so, and the connection stays for Disconnect.
        UUID saved = UUID.randomUUID();
        body.put("attemptId", saved);
        assertThat(api.put(OWN, user.accessToken(), body)).hasStatusOk();
        assertThat(api.post(OWN + "/attempts/" + saved + "/cancel", user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(api.body(api.get(OWN, user.accessToken())).get("connection").isNull())
                .isFalse();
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
        // The fake server is on this machine, which only tests allow; a trailing slash is dropped.
        JsonNode ok = api.body(api.put(OWN, user.accessToken(), connect("self-hosted", model.baseUrl() + "/", null)));
        assertThat(ok.get("baseUrl").stringValue()).isEqualTo(model.baseUrl());
        assertThat(ok.get("keyLast4").isNull()).isTrue();
        String stored = ownerJdbc()
                .queryForObject(
                        "select base_url from app.own_ai_connection where user_id = ?", String.class, user.id());
        assertThat(stored).doesNotContain("127.0.0.1");
    }

    @Test
    void someoneElsesConnectionIsNeverSeen() {
        TestUser owner = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        assertThat(api.put(OWN, owner.accessToken(), connect(SELF_HOSTED, model.baseUrl(), KEY)))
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
