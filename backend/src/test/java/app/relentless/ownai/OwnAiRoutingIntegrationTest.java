package app.relentless.ownai;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiTestConfig;
import app.relentless.ai.RecordedClaude;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * A person's own AI answering the Log assistant (FR-OWN-03, FR-OWN-04, FR-OWN-05, FR-OWN-09),
 * against a self-hosted model on this machine. Claude is never called unless the person chose it
 * for what their model can't do.
 */
@Import(AiTestConfig.class)
class OwnAiRoutingIntegrationTest extends IntegrationTest {

    private static final String OWN = "/api/v1/ai/own";

    @Autowired
    private RecordedClaude claude;

    private FakeChatServer model;

    @BeforeEach
    void startModel() {
        model = new FakeChatServer();
    }

    @AfterEach
    void stopModel() {
        model.close();
        claude.reset();
    }

    @Test
    void theCheckSeesWhatTheModelCanDo() {
        TestUser user = Consents.consentedUser(api);
        JsonNode connection = api.body(api.put(OWN, user.accessToken(), connect("RELENTLESS")));
        JsonNode everyday = connection.get("checks").get("everyday");
        assertThat(everyday.get("answers").booleanValue()).isTrue();
        assertThat(everyday.get("tools").booleanValue()).isTrue();
        assertThat(everyday.get("images").booleanValue()).isTrue();
        assertThat(everyday.get("structured").booleanValue()).isTrue();
        // The check sent nothing about the person: only its own test requests.
        assertThat(model.requests.toString()).doesNotContain(user.email());
    }

    @Test
    void theLogAssistantRunsOnTheirOwnAiAndCostsRelentlessNothing() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put(OWN, user.accessToken(), connect("RELENTLESS"))).hasStatusOk();
        model.requests.clear();

        JsonNode turn = send(user, start(user), "a flat white");

        List<String> types = turn.get("events")
                .valueStream()
                .map(e -> e.get("type").stringValue())
                .toList();
        assertThat(types).contains("APPLIED", "TEXT");
        assertThat(turn.toString()).contains("Logged it on your own AI.");
        assertThat(claude.requests()).isEmpty();
        assertThat(model.requests).hasSize(2);
        assertThat(model.requests.getFirst().get("model").stringValue()).isEqualTo("model-quick");

        List<Map<String, Object>> ledger = ownerJdbc()
                .queryForList("select model, est_cost_aud from app.usage_ledger where user_id = ?", user.id());
        assertThat(ledger).isNotEmpty().allSatisfy(row -> {
            assertThat(row.get("model")).isEqualTo("own:self-hosted/model");
            assertThat((BigDecimal) row.get("est_cost_aud")).isZero();
        });
    }

    @Test
    void whatTheModelCantDoGoesToRelentlessOnlyIfTheyChoseIt() {
        model.usesTools = false;
        TestUser chose = Consents.consentedUser(api);
        assertThat(api.put(OWN, chose.accessToken(), connect("RELENTLESS"))).hasStatusOk();
        JsonNode connection = api.body(api.get(OWN, chose.accessToken())).get("connection");
        assertThat(connection.get("checks").get("quick").get("tools").booleanValue())
                .isFalse();
        claude.enqueue("logged_reply");
        send(chose, start(chose), "a flat white");
        assertThat(claude.requests()).hasSize(1);

        claude.reset();
        TestUser off = Consents.consentedUser(api);
        assertThat(api.put(OWN, off.accessToken(), connect("OFF"))).hasStatusOk();
        JsonNode turn = send(off, start(off), "a flat white");
        assertThat(claude.requests()).isEmpty();
        assertThat(turn.toString()).contains("can't use your data");
    }

    @Test
    void aFailureIsNeverRetriedOnRelentlessAndIsKeptWithTheConnection() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put(OWN, user.accessToken(), connect("RELENTLESS"))).hasStatusOk();
        model.failWith = 401;

        JsonNode turn = send(user, start(user), "a flat white");

        assertThat(claude.requests()).isEmpty();
        assertThat(turn.toString()).contains("refused your key");
        JsonNode connection = api.body(api.get(OWN, user.accessToken())).get("connection");
        assertThat(connection.get("lastFailure").stringValue()).isEqualTo("KEY_REFUSED");
    }

    @Test
    void aRefusedKeyIsNotSaved() {
        TestUser user = Consents.consentedUser(api);
        model.failWith = 401;
        MvcTestResult result = api.put(OWN, user.accessToken(), connect("RELENTLESS"));
        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(api.body(result).get("reason").stringValue()).isEqualTo("KEY_REFUSED");
        assertThat(api.body(api.get(OWN, user.accessToken())).get("connection").isNull())
                .isTrue();
    }

    private Map<String, Object> connect(String whenUnable) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("provider", "self-hosted");
        body.put("baseUrl", model.baseUrl());
        body.put("apiKey", null);
        body.put(
                "models", Map.of("quick", "model-quick", "everyday", "model-everyday", "strongest", "model-strongest"));
        body.put("whenUnable", whenUnable);
        body.put("consentVersion", 1);
        return body;
    }

    private String start(TestUser user) {
        MvcTestResult result =
                api.post("/api/v1/conversations", user.accessToken(), Map.of("task", "assistant", "fresh", true));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("id").stringValue();
    }

    private JsonNode send(TestUser user, String conversation, String text) {
        MvcTestResult result = api.post(
                "/api/v1/conversations/" + conversation + "/messages", user.accessToken(), Map.of("text", text));
        assertThat(result).hasStatusOk();
        return api.body(result);
    }
}
