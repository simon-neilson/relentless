package app.relentless.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiTestConfig;
import app.relentless.ai.RecordedClaude;
import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import com.anthropic.core.ObjectMappers;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** Back-fills propose drafts the person reviews; photos save straight away (FR-BACK-03 to FR-BACK-05, FR-BACK-07, FR-FOOD-04). */
@Import(AiTestConfig.class)
class BackfillAndPhotoIntegrationTest extends IntegrationTest {

    @Autowired
    private RecordedClaude claude;

    @Autowired
    private SealedValues values;

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void reset() {
        claude.reset();
    }

    @Test
    void aBackfillAsksDrawsOnHistoryAndProposesADraftWithAnEvent() {
        TestUser user = Consents.consentedUser(api);
        LocalDate today = today();
        // Two finished weekdays of history, a week and more before the trip.
        LocalDate usual = weekday(today.minusDays(20));
        log(user, usual, "Usual day", 2300);
        log(user, weekday(usual.minusDays(1)), "Usual day", 2100);
        LocalDate from = today.minusDays(8);
        LocalDate to = today.minusDays(7);
        String conversation = start(user, "backfill");
        Map<String, String> dates = Map.of("from", from.toString(), "to", to.toString());
        claude.enqueue("drafting/backfill_look", dates).enqueue("drafting/backfill_ask");

        JsonNode asked = send(user, conversation, "I was away last week, ate out most meals, 3-4 beers a night");

        assertThat(asked.get("status").stringValue()).isEqualTo("WAITING");
        JsonNode typical = body(1).get("messages").get(3).get("content").get(0);
        assertThat(typical.get("content").toString())
                .contains("\\\"daysUsed\\\":2")
                .contains("Usual day");

        claude.enqueue("drafting/backfill_propose", dates).enqueue("drafting/ready");
        JsonNode answered = api.body(api.post(
                "/api/v1/conversations/" + conversation + "/answers",
                user.accessToken(),
                Map.of("toolUseId", "toolu_b3", "value", "3-4")));

        JsonNode proposed = answered.get("events")
                .valueStream()
                .filter(e -> e.get("type").stringValue().equals("APPLIED"))
                .findFirst()
                .orElseThrow()
                .get("applied");
        assertThat(proposed.get("kind").stringValue()).isEqualTo("draft_proposed");
        String draftId = proposed.get("detail").get("draftId").stringValue();
        JsonNode draft = api.body(api.get("/api/v1/drafts/" + draftId, user.accessToken()));
        assertThat(draft.get("origin").stringValue()).isEqualTo("BACKFILL");
        assertThat(draft.get("days")).hasSize(2);
        assertThat(draft.get("days").get(0).get("kcal").decimalValue()).isEqualByComparingTo("3150");
        assertThat(entries(user, from)).isEmpty();

        // Accepting the Events proposal adds it to the Events section.
        String proposal = draft.get("proposals").get(0).get("id").stringValue();
        api.patch(
                "/api/v1/drafts/" + draftId,
                user.accessToken(),
                Map.of("proposalDecisions", List.of(Map.of("id", proposal, "status", "ACCEPTED"))));
        assertThat(events(user)).contains("**Trip to Melbourne**").contains("treat as a holiday");

        api.post("/api/v1/drafts/" + draftId + "/commit", user.accessToken(), null);
        JsonNode saved = entries(user, from);
        assertThat(saved).hasSize(2);
        assertThat(saved.get(0).get("provenance").stringValue()).isEqualTo("RECONSTRUCTED");
        assertThat(api.body(api.get("/api/v1/days/" + from, user.accessToken()))
                        .get("status")
                        .stringValue())
                .isEqualTo("RECONSTRUCTED");
    }

    @Test
    void photosAreSentCleanedAndNeverStored() throws Exception {
        TestUser user = Consents.consentedUser(api);
        String conversation = start(user, "photo");
        claude.enqueue("assistant/photo_log", Map.of("today", today().toString()))
                .enqueue("nutrition/schnitzel_salad")
                .enqueue("assistant/photo_reply");

        MvcTestResult result = mvc.post()
                .uri("/api/v1/conversations/" + conversation + "/photos")
                .header("Authorization", "Bearer " + user.accessToken())
                .multipart()
                .file(new MockMultipartFile("photos", "dinner.png", "image/png", png(2400, 1600)))
                .file(new MockMultipartFile("text", "", "text/plain", "ate about half, light mayo".getBytes()))
                .exchange();

        assertThat(result).hasStatusOk();
        JsonNode first = body(0).get("messages").get(0).get("content");
        JsonNode image = first.get(0);
        assertThat(image.get("type").stringValue()).isEqualTo("image");
        assertThat(image.get("source").get("media_type").stringValue()).isEqualTo("image/jpeg");
        BufferedImage sent = ImageIO.read(new java.io.ByteArrayInputStream(
                Base64.getDecoder().decode(image.get("source").get("data").stringValue())));
        assertThat(Math.max(sent.getWidth(), sent.getHeight())).isEqualTo(1568);
        assertThat(first.get(1).get("text").stringValue()).contains("ate about half, light mayo");
        assertThat(body(0).get("model").stringValue()).isEqualTo("claude-sonnet-5-5");

        // The messages are sealed with the person's key (FR-KEY-01), so they're opened to look inside.
        List<byte[]> sealed = ownerJdbc()
                .queryForList(
                        "select content from app.conversation_message where conversation_id = ?::uuid",
                        byte[].class,
                        conversation);
        assertThat(sealed)
                .isNotEmpty()
                .allSatisfy(content -> assertThat(content[0]).isIn((byte) 1, (byte) 2));
        String stored = new TransactionTemplate(transactionManager).execute(tx -> {
            rowLevelSecurity.bindUser(user.id());
            StringBuilder all = new StringBuilder();
            sealed.forEach(content -> all.append(values.open(user.id(), "conversation_message.content", content)));
            return all.toString();
        });
        assertThat(stored)
                .contains("[[photo:")
                .doesNotContain(image.get("source").get("data").stringValue().substring(0, 200));

        // A photo saves straight away, like any everyday log, with Undo (FR-FOOD-04).
        JsonNode applied = api.body(result).get("events").get(0).get("applied");
        assertThat(applied.get("changesetId").isString()).isTrue();
        assertThat(applied.path("detail").path("draftId").isString()).isFalse();
        JsonNode saved = entries(user, today());
        assertThat(saved).hasSize(2);
        assertThat(saved.get(0).get("source").stringValue()).isEqualTo("PHOTO");
        assertThat(saved.get(0).get("provenance").stringValue()).isEqualTo("ESTIMATED");
        // The nutritionist estimated what the photo task read (FR-FOOD-04), without leaving any out:
        // a photo's items come from the photo, not the words. 4×30 + 4×20 + 9×19 + 2×1 = 373.
        assertThat(body(1).get("system").toString()).doesNotContain("Estimate only what their latest words");
        assertThat(saved.get(0).get("food").get("kcal").decimalValue()).isEqualByComparingTo("373");

        // Opening the Log chat again shows the photo and what it saved, with the assistant's chat.
        JsonNode chat = api.body(api.post("/api/v1/conversations", user.accessToken(), Map.of("task", "assistant")))
                .get("messages");
        assertThat(chat.get(0).get("from").stringValue()).isEqualTo("person");
        assertThat(chat.get(0).get("text").stringValue()).isEqualTo("1 photo: ate about half, light mayo");
        assertThat(chat.valueStream()
                        .flatMap(m -> m.get("events").valueStream())
                        .filter(e -> e.get("type").stringValue().equals("APPLIED"))
                        .map(e -> e.get("applied").get("changesetId").stringValue()))
                .containsExactly(applied.get("changesetId").stringValue());
    }

    @Test
    void onlyPhotosAreAccepted() {
        TestUser user = Consents.consentedUser(api);
        String conversation = start(user, "photo");

        MvcTestResult result = mvc.post()
                .uri("/api/v1/conversations/" + conversation + "/photos")
                .header("Authorization", "Bearer " + user.accessToken())
                .multipart()
                .file(new MockMultipartFile("photos", "notes.txt", "text/plain", "not a photo".getBytes()))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void recentUnloggedDaysArePromptedFor() {
        TestUser user = Consents.consentedUser(api);
        LocalDate today = today();
        log(user, today.minusDays(1), "Dinner", 700);
        log(user, today.minusDays(3), "Dinner", 700);
        startedOn(user, today.minusDays(10));
        api.patch("/api/v1/settings", user.accessToken(), Map.of("gaps.promptWindowDays", 4));

        JsonNode gaps = api.body(api.get("/api/v1/days/gaps", user.accessToken()));

        assertThat(gaps.get("windowDays").intValue()).isEqualTo(4);
        assertThat(gaps.get("days").valueStream().map(JsonNode::stringValue))
                .containsExactly(
                        today.minusDays(2).toString(), today.minusDays(4).toString());
    }

    @Test
    void daysBeforeTheFirstUseAreNeverGaps() {
        TestUser user = Consents.consentedUser(api);
        LocalDate today = today();

        assertThat(gaps(user)).as("nothing logged yet").isEmpty();

        // Back-dated on the first day: the earlier days don't become gaps.
        log(user, today.minusDays(1), "Dinner", 700);
        log(user, today.minusDays(5), "Dinner", 700);
        assertThat(gaps(user)).as("started today").isEmpty();

        // Started four days ago: only the unlogged days since then count, not the start day itself.
        startedOn(user, today.minusDays(4));
        assertThat(gaps(user))
                .containsExactly(
                        today.minusDays(2).toString(), today.minusDays(3).toString());
    }

    // --- Helpers ---

    private static LocalDate today() {
        return LocalDateTime.now(ZoneId.of("Australia/Sydney")).minusHours(3).toLocalDate();
    }

    private static LocalDate weekday(LocalDate day) {
        LocalDate d = day;
        while (d.getDayOfWeek().getValue() >= 6) {
            d = d.minusDays(1);
        }
        return d;
    }

    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(new Color(200, 120, 40));
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private void log(TestUser user, LocalDate day, String description, int kcal) {
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "FOOD",
                                        "occurredOn",
                                        day.toString(),
                                        "description",
                                        description,
                                        "food",
                                        Map.of("kcal", kcal))))))
                .hasStatus(HttpStatus.CREATED);
    }

    private List<String> gaps(TestUser user) {
        return api.body(api.get("/api/v1/days/gaps", user.accessToken()))
                .get("days")
                .valueStream()
                .map(JsonNode::stringValue)
                .toList();
    }

    /** Makes the user's entries look as if they were recorded at midday on {@code day}. */
    private static void startedOn(TestUser user, LocalDate day) {
        Timestamp at = Timestamp.from(
                day.atTime(LocalTime.NOON).atZone(ZoneId.of("Australia/Sydney")).toInstant());
        ownerJdbc().update("update app.food_entry set created_at = ? where user_id = ?", at, user.id());
    }

    private JsonNode entries(TestUser user, LocalDate day) {
        return api.body(api.get("/api/v1/entries?from=" + day, user.accessToken()))
                .get("entries");
    }

    private String events(TestUser user) {
        return api.body(api.get("/api/v1/context/sections", user.accessToken()))
                .get("sections")
                .valueStream()
                .filter(s -> s.get("type").stringValue().equals("events"))
                .findFirst()
                .orElseThrow()
                .get("bodyMd")
                .stringValue();
    }

    private String start(TestUser user, String task) {
        return api.body(api.post("/api/v1/conversations", user.accessToken(), Map.of("task", task)))
                .get("id")
                .stringValue();
    }

    private JsonNode send(TestUser user, String conversation, String text) {
        MvcTestResult result = api.post(
                "/api/v1/conversations/" + conversation + "/messages", user.accessToken(), Map.of("text", text));
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private JsonNode body(int request) {
        try {
            return json.readTree(ObjectMappers.jsonMapper()
                    .writeValueAsString(claude.requests().get(request)._body()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
