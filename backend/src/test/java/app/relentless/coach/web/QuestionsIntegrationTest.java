package app.relentless.coach.web;

import static app.relentless.coach.support.CoachTesting.consentedUser;
import static app.relentless.coach.support.CoachTesting.events;
import static app.relentless.coach.support.CoachTesting.last;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.support.CoachTesting.Event;
import app.relentless.coach.support.RecordedClaudeGateway;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import com.anthropic.core.ObjectMappers;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Ask anything, and warning signs in a question (FR-COACH-05, FR-COACH-08). */
class QuestionsIntegrationTest extends IntegrationTest {

    private static final String QUESTIONS = "/api/v1/coach/questions";

    @Autowired
    private RecordedClaudeGateway claude;

    private TestUser user;

    @BeforeEach
    void setUp() {
        claude.reset();
        user = consentedUser(api);
    }

    @AfterEach
    void nothingLeftToPlay() {
        assertThat(claude.remaining()).as("recorded responses not used").isZero();
    }

    @Test
    void aQuestionIsAnsweredAndKeptWithItsQuestion() {
        claude.play("ask-first");

        JsonNode answer =
                last(events(api, json, ask("Are eggs OK for me?", null))).data();

        assertThat(answer.get("task").stringValue()).isEqualTo("ask");
        assertThat(answer.get("question").stringValue()).isEqualTo("Are eggs OK for me?");
        assertThat(answer.get("bodyMd").stringValue()).startsWith("Yes.");
        assertThat(answer.get("alerts")).isEmpty();
        JsonNode list = api.body(api.get(QUESTIONS, user.accessToken())).get("outputs");
        assertThat(list)
                .singleElement()
                .satisfies(q -> assertThat(q.get("title").stringValue()).isEqualTo("Are eggs OK for me?"));
        byte[] stored = ownerJdbc()
                .queryForObject("select question from app.coach_output where user_id = ?", byte[].class, user.id());
        assertThat(stored[0]).isIn((byte) 1, (byte) 2);
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("eggs");
    }

    @Test
    void anAnswerWithEverydayAdviceIsWrittenOnceAndNotReplaced() {
        claude.play("ask-advice");

        List<Event> stream = events(api, json, ask("How should I spread my protein?", null));

        // One call: the answer isn't sent back over the uncited "30 g", so nothing replaces it.
        assertThat(claude.requests()).hasSize(1);
        assertThat(stream).extracting(Event::name).doesNotContain("reset");
        JsonNode answer = last(stream).data();
        assertThat(answer.get("bodyMd").stringValue()).startsWith("Spread it out");
        assertThat(answer.get("uncitedFigures"))
                .singleElement()
                .satisfies(figure -> assertThat(figure.stringValue()).contains("30 g"));
    }

    @Test
    void aFollowUpCarriesOnTheConversationExactlyAsItWas() {
        claude.play("ask-first");
        JsonNode first =
                last(events(api, json, ask("Are eggs OK for me?", null))).data();
        claude.play("ask-follow-up");

        JsonNode second = last(events(
                        api, json, ask("How many a day?", first.get("id").stringValue())))
                .data();

        assertThat(second.get("subjectId").stringValue())
                .isEqualTo(first.get("id").stringValue());
        JsonNode messages = json.readTree(ObjectMappers.jsonMapper()
                        .valueToTree(claude.requests().get(1)._body())
                        .toString())
                .get("messages");
        assertThat(messages.findValuesAsString("role"))
                .containsExactly("user", "system", "assistant", "user", "system");
        assertThat(messages.get(0).get("content").stringValue()).isEqualTo("Are eggs OK for me?");
        // §6.5: the earlier answer is replayed unchanged, thinking block and all.
        assertThat(messages.get(2).get("content").get(0).get("signature").stringValue())
                .isEqualTo("rec-sig-q1");
        assertThat(messages.get(3).get("content").stringValue()).isEqualTo("How many a day?");
    }

    @Test
    void aWarningSignInTheQuestionAlwaysGetsAnAlert() {
        claude.play("ask-chest-pain");

        JsonNode answer = last(events(api, json, ask("Had chest pain on the rower today, should I still train?", null)))
                .data();

        // The coach was told before it answered...
        assertThat(json.readTree(ObjectMappers.jsonMapper()
                                .valueToTree(claude.requests().getFirst()._body())
                                .toString())
                        .get("messages")
                        .get(1)
                        .get("content")
                        .stringValue())
                .contains("possible warning signs (chest pain)");
        // ...and it didn't raise an alert itself, so the output carries the standard one.
        assertThat(answer.get("alerts")).singleElement().satisfies(alert -> {
            assertThat(alert.get("level").stringValue()).isEqualTo("URGENT");
            assertThat(alert.get("signs").stringValue()).isEqualTo("chest pain");
            assertThat(alert.get("careLine").stringValue()).contains("000");
        });
    }

    @Test
    void theCoachCanRaiseAnAlertItself() {
        claude.play("ask-alert");

        JsonNode answer = last(events(api, json, ask("I felt faint and dizzy after legs, is that normal?", null)))
                .data();

        assertThat(answer.get("alerts")).singleElement().satisfies(alert -> {
            assertThat(alert.get("signs").stringValue()).isEqualTo("Fainting after training");
            assertThat(alert.get("advice").stringValue()).isEqualTo("Stop training and get checked today.");
            assertThat(alert.get("careLine").stringValue()).contains("emergency department");
        });
        assertThat(api.body(api.get(QUESTIONS, user.accessToken()))
                        .get("outputs")
                        .get(0)
                        .get("hasAlert")
                        .booleanValue())
                .isTrue();
    }

    @Test
    void anEmptyOrHugeQuestionIsRefused() {
        assertThat(ask(" ", null)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(ask("x".repeat(2001), null)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void onlyAnAnswerCanBeFollowedUp() {
        assertThat(ask("And then?", java.util.UUID.randomUUID().toString())).hasStatus(HttpStatus.NOT_FOUND);
    }

    private org.springframework.test.web.servlet.assertj.MvcTestResult ask(String question, String followUpOf) {
        Map<String, Object> body = new HashMap<>();
        body.put("question", question);
        body.put("followUpOf", followUpOf);
        return api.post(QUESTIONS, user.accessToken(), body);
    }
}
