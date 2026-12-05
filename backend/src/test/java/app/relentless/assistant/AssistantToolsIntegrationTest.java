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
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** The universal input's tools, against recorded Claude responses (FR-NLI-02, FR-NLI-03, FR-FOOD-09). */
@Import(AiTestConfig.class)
class AssistantToolsIntegrationTest extends IntegrationTest {

    private static final ZoneId SYDNEY = ZoneId.of("Australia/Sydney");

    @Autowired
    private RecordedClaude claude;

    @Autowired
    private SealedValues sealed;

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void reset() {
        claude.reset();
    }

    @Test
    void oneMessageCanHoldSeveralIntentsAndEachIsConfirmed() {
        TestUser user = Consents.consentedUser(api);
        LocalDate today = today();
        String beer = log(user, today.minusDays(1), "Schooner of pale ale", 180);
        String conversation = start(user);
        claude.enqueue(
                        "assistant/multi_lookup",
                        Map.of("yesterday", today.minusDays(1).toString()))
                .enqueue("assistant/multi_apply", Map.of("beerId", beer))
                .enqueue("nutrition/coffee_banana")
                .enqueue("assistant/multi_reply");

        JsonNode turn = send(user, conversation, "coffee and a banana, weight 101.2, and remove last night's beer");

        List<JsonNode> applied = turn.get("events")
                .valueStream()
                .filter(e -> e.get("type").stringValue().equals("APPLIED"))
                .map(e -> e.get("applied"))
                .toList();
        assertThat(applied)
                .extracting(a -> a.get("summary").stringValue())
                .containsExactly(
                        "Logged Flat white, Banana at 8:15 am",
                        "Logged Weight",
                        "Removed Schooner of pale ale at 9:00 pm on "
                                + java.time.format.DateTimeFormatter.ofPattern(
                                                "EEE d MMM", java.util.Locale.forLanguageTag("en-AU"))
                                        .format(today.minusDays(1)));
        assertThat(applied)
                .allSatisfy(a -> assertThat(a.get("changesetId").isString()).isTrue());

        JsonNode day = api.body(api.get("/api/v1/days/" + today, user.accessToken()));
        // Calories follow from the nutritionist's macros: 4P + 4C + 9F + 2 fibre (FR-FOOD-01).
        // Flat white 4×7 + 4×10 + 9×6 = 122; banana 4×1 + 4×24 + 2×3 = 106.
        assertThat(day.get("totals").get("kcal").decimalValue()).isEqualByComparingTo("228");
        JsonNode banana = day.get("entries")
                .valueStream()
                .filter(e -> e.get("description").stringValue().equals("Banana"))
                .findFirst()
                .orElseThrow();
        assertThat(banana.get("source").stringValue()).isEqualTo("CHAT");
        assertThat(banana.get("provenance").stringValue()).isEqualTo("ESTIMATED");
        assertThat(banana.get("food").get("mealSlot").stringValue()).isEqualTo("BREAKFAST");
        assertThat(banana.get("assumptions").get(0).stringValue()).isEqualTo("Medium banana");
        assertThat(api.body(api.get("/api/v1/days/" + today.minusDays(1), user.accessToken()))
                        .get("entries"))
                .isEmpty();

        // The day Claude saw had the beer's id, so it could remove it.
        JsonNode results = body(1).get("messages").get(3).get("content");
        assertThat(results.get(1).get("content").toString()).contains(beer);
    }

    @Test
    void aLibraryFoodIsScaledInCodeAndCountedAsReused() {
        TestUser user = Consents.consentedUser(api);
        String food = api.body(api.post(
                        "/api/v1/library/foods",
                        user.accessToken(),
                        Map.of(
                                "name",
                                "Greek yoghurt",
                                "basis",
                                "PER_100G",
                                "kcal",
                                97,
                                "proteinG",
                                9,
                                "provenance",
                                "PRECISE")))
                .get("id")
                .stringValue();
        String conversation = start(user);
        claude.enqueue("assistant/library_log", Map.of("foodId", food)).enqueue("assistant/done_reply");

        send(user, conversation, "250 g of my usual yoghurt");

        JsonNode entry = api.body(api.get("/api/v1/days/" + today(), user.accessToken()))
                .get("entries")
                .get(0);
        assertThat(entry.get("description").stringValue()).isEqualTo("Greek yoghurt, 250 g");
        assertThat(entry.get("food").get("kcal").decimalValue()).isEqualByComparingTo("242.5");
        assertThat(entry.get("food").get("proteinG").decimalValue()).isEqualByComparingTo("22.5");
        assertThat(entry.get("provenance").stringValue()).isEqualTo("PRECISE");
        assertThat(entry.get("food").get("foodItemId").stringValue()).isEqualTo(food);
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select sum(estimates_reused) from app.usage_ledger where user_id = ?",
                                Integer.class,
                                user.id()))
                .isEqualTo(1);
    }

    @Test
    void aConfirmedEstimateIsCachedAndAnExactRepeatCanSkipClaude() {
        TestUser user = Consents.consentedUser(api);
        String conversation = start(user);
        claude.enqueue("assistant/two_flat_whites")
                .enqueue("nutrition/two_flat_whites")
                .enqueue("assistant/done_reply");
        send(user, conversation, "two flat whites");
        assertThat(opened(user, "estimate_cache", "phrase_normalised")).isEqualTo("two flat whites");

        // Off by default: the repeat goes to Claude, which can find the cached estimate.
        var patched = api.patch("/api/v1/settings", user.accessToken(), Map.of("ai.skipExactRepeats", true));
        assertThat(patched).as(api.text(patched)).hasStatusOk();
        int before = claude.requests().size();

        JsonNode turn = send(user, conversation, "Two flat whites.");

        assertThat(claude.requests()).hasSize(before);
        assertThat(turn.get("events").get(0).get("applied").get("summary").stringValue())
                .isEqualTo("Logged 2 flat whites");
        assertThat(api.body(api.get("/api/v1/days/" + today(), user.accessToken()))
                        .get("entries"))
                .hasSize(2);
        assertThat(opened(user, "estimate_cache", "hits")).isEqualTo("1");
    }

    @Test
    void theNutritionistEstimatesFromTheirWordsAndAKnownFoodScalesWithoutIt() {
        TestUser user = Consents.consentedUser(api);
        String conversation = start(user);
        claude.enqueue("assistant/two_flat_whites")
                .enqueue("nutrition/two_flat_whites")
                .enqueue("assistant/done_reply");
        send(user, conversation, "two flat whites");

        // The nutritionist got their words, today's log and the items, on its own model.
        JsonNode asked = body(1);
        assertThat(asked.get("model").stringValue()).isEqualTo("claude-haiku-5-5");
        assertThat(asked.get("system").toString()).contains("nutritionist").contains("10 g of alcohol");
        String prompt = asked.get("messages").get(0).get("content").toString();
        assertThat(prompt)
                .contains("<todays_log")
                .contains("Nothing logged yet.")
                .contains("<person_said>\\ntwo flat whites")
                .contains("1. 2 flat whites; amount 2 cup");
        JsonNode two = api.body(api.get("/api/v1/days/" + today(), user.accessToken()))
                .get("entries")
                .get(0);
        assertThat(two.get("food").get("kcal").decimalValue()).isEqualByComparingTo("244");

        // One flat white later: the kept estimate for "flat white" per cup, halved, with no AI call.
        claude.enqueue("assistant/one_flat_white").enqueue("assistant/done_reply");
        send(user, conversation, "a flat white");
        assertThat(claude.requests()).hasSize(5);
        JsonNode one = api.body(api.get("/api/v1/days/" + today(), user.accessToken()))
                .get("entries")
                .get(1);
        assertThat(one.get("food").get("kcal").decimalValue()).isEqualByComparingTo("122");
        assertThat(one.get("food").get("proteinG").decimalValue()).isEqualByComparingTo("7");
        assertThat(one.get("assumptions").get(0).stringValue()).isEqualTo("Regular size");
        assertThat(opened(user, "food_estimate", "food_normalised")).isEqualTo("flat white");
        assertThat(opened(user, "food_estimate", "hits")).isEqualTo("1");
        assertThat(ownerJdbc()
                        .queryForList(
                                "select task from app.usage_ledger where user_id = ? order by at",
                                String.class,
                                user.id()))
                .containsExactlyInAnyOrder("assistant", "nutritionist", "assistant", "assistant", "assistant");
    }

    @Test
    void aLogAfterAFailedTurnDoesntLogItsFoodAgain() {
        TestUser user = Consents.consentedUser(api);
        api.patch("/api/v1/ai/tasks/assistant", user.accessToken(), Map.of("escalation", "none"));
        String conversation = start(user);
        claude.enqueue("assistant/latte_again").enqueue("nutrition/skim_latte").enqueue("assistant/done_reply");
        send(user, conversation, "skim latte");
        // A later message fails before the coach does anything.
        claude.enqueue("haiku_refusal");
        send(user, conversation, "something declined");

        // The next message carries on in a new conversation. Its summary says the latte is saved,
        // and leaves out the message that got no reply. Even if the coach logs the latte again,
        // the nutritionist sees it isn't in their words and is already in today's log.
        claude.enqueue("assistant/latte_again")
                .enqueue("nutrition/latte_already_logged")
                .enqueue("assistant/done_reply");
        JsonNode turn = send(user, conversation, "weight 101.2");

        String summary =
                body(4).get("messages").get(0).get("content").get(0).get("text").stringValue();
        assertThat(summary)
                .contains("<earlier_today>")
                .contains("Don't log, change or redo anything from it")
                .contains("Person: skim latte")
                .contains("Saved: Logged Latte")
                .doesNotContain("something declined");
        assertThat(body(5).get("system").toString()).contains("Estimate only what their latest words describe");
        assertThat(body(5).get("messages").get(0).get("content").toString())
                .contains("<person_said>\\nweight 101.2\\n</person_said>");
        assertThat(turn.get("events").valueStream().map(e -> e.get("type").stringValue()))
                .doesNotContain("APPLIED");
        assertThat(api.body(api.get("/api/v1/days/" + today(), user.accessToken()))
                        .get("entries"))
                .hasSize(1);
    }

    @Test
    void withTheNutritionistOffTheCoachGivesTheNumbers() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.patch("/api/v1/ai/tasks/nutritionist", user.accessToken(), Map.of("enabled", false)))
                .hasStatusOk();
        String conversation = start(user);
        // First without numbers: told the nutritionist is off. Then with its own.
        claude.enqueue("assistant/two_flat_whites")
                .enqueue("assistant/two_flat_whites_coach")
                .enqueue("assistant/done_reply");
        send(user, conversation, "two flat whites");

        assertThat(body(1).get("messages").toString()).contains("The nutritionist is off");
        assertThat(claude.requests()).hasSize(3);
        JsonNode entry = api.body(api.get("/api/v1/days/" + today(), user.accessToken()))
                .get("entries")
                .get(0);
        assertThat(entry.get("food").get("kcal").decimalValue()).isEqualByComparingTo("240");
    }

    @Test
    void aNewAmountRescalesTheEntryWithoutAnAiCall() {
        TestUser user = Consents.consentedUser(api);
        String conversation = start(user);
        claude.enqueue("assistant/two_flat_whites")
                .enqueue("nutrition/two_flat_whites")
                .enqueue("assistant/done_reply");
        send(user, conversation, "two flat whites");
        String id = api.body(api.get("/api/v1/days/" + today(), user.accessToken()))
                .get("entries")
                .get(0)
                .get("id")
                .stringValue();

        claude.enqueue("assistant/only_one", Map.of("id", id)).enqueue("assistant/done_reply");
        send(user, conversation, "actually only one");

        assertThat(claude.requests()).hasSize(5);
        JsonNode entry = api.body(api.get("/api/v1/days/" + today(), user.accessToken()))
                .get("entries")
                .get(0);
        assertThat(entry.get("food").get("quantity").decimalValue()).isEqualByComparingTo("1");
        assertThat(entry.get("food").get("kcal").decimalValue()).isEqualByComparingTo("122");
        assertThat(entry.get("food").get("fatG").decimalValue()).isEqualByComparingTo("6");
    }

    @Test
    void aRevertShowsAPreviewAndWaitsForATap() throws InterruptedException {
        TestUser user = Consents.consentedUser(api);
        LocalDate day = today().minusDays(1);
        Thread.sleep(1100);
        LocalDateTime morning = LocalDateTime.now(SYDNEY).truncatedTo(ChronoUnit.SECONDS);
        Thread.sleep(1100);
        log(user, day, "Late snack", 400);
        String conversation = start(user);
        claude.enqueue("assistant/revert_yesterday", Map.of("day", day.toString(), "at", morning.toString()));

        JsonNode asked = send(user, conversation, "put yesterday back how it was this morning");

        assertThat(asked.get("status").stringValue()).isEqualTo("WAITING");
        JsonNode confirm = asked.get("events").get(0);
        assertThat(confirm.get("type").stringValue()).isEqualTo("CONFIRM");
        assertThat(confirm.get("question")
                        .get("preview")
                        .get("changes")
                        .get(0)
                        .get("description")
                        .stringValue())
                .isEqualTo("Late snack");
        assertThat(entries(user, day)).hasSize(1);

        claude.enqueue("assistant/done_reply");
        JsonNode done = api.body(api.post(
                "/api/v1/conversations/" + conversation + "/answers",
                user.accessToken(),
                Map.of("toolUseId", "toolu_r1", "confirmed", true)));

        assertThat(done.get("events").get(0).get("applied").get("kind").stringValue())
                .isEqualTo("reverted");
        assertThat(entries(user, day)).isEmpty();
    }

    @Test
    void settingsChangesWaitForConfirmationAndCanBeCancelled() {
        TestUser user = Consents.consentedUser(api);
        String conversation = start(user);
        claude.enqueue("assistant/settings_change");
        send(user, conversation, "give me 20 seconds to undo");

        claude.enqueue("assistant/done_reply");
        api.post(
                "/api/v1/conversations/" + conversation + "/answers",
                user.accessToken(),
                Map.of("toolUseId", "toolu_s1", "confirmed", false));

        assertThat(setting(user, "undo.seconds")).isEqualTo(10);
        assertThat(body(1).get("messages").toString()).contains("The person cancelled");

        claude.enqueue("assistant/settings_change");
        send(user, conversation, "give me 20 seconds to undo");
        claude.enqueue("assistant/done_reply");
        api.post(
                "/api/v1/conversations/" + conversation + "/answers",
                user.accessToken(),
                Map.of("toolUseId", "toolu_s1", "confirmed", true));
        assertThat(setting(user, "undo.seconds")).isEqualTo(20);
    }

    @Test
    void contextChangesAreProposalsTheyApprove() {
        TestUser user = Consents.consentedUser(api);
        String conversation = start(user);
        claude.enqueue("assistant/new_medication");
        claude.enqueue("assistant/done_reply");

        JsonNode turn = send(user, conversation, "trip to Bali 3 to 10 March");

        // Filed as a suggested edit (FR-CTX-08): nothing changes until they accept it.
        assertThat(turn.get("events")
                        .valueStream()
                        .map(e -> e.get("applied"))
                        .filter(a -> a != null && !a.isNull())
                        .map(a -> a.get("kind").stringValue()))
                .contains("context_proposed");
        assertThat(events(user)).doesNotContain("Bali");
        JsonNode proposal = api.body(api.get("/api/v1/context/proposals?status=PENDING", user.accessToken()))
                .get("proposals")
                .get(0);
        assertThat(proposal.get("sectionType").stringValue()).isEqualTo("events");
        assertThat(proposal.get("proposedBodyMd").stringValue()).endsWith("- Trip to Bali, 3 to 10 March.");
        assertThat(proposal.get("sourceOutputId").isNull()).isTrue();

        assertThat(api.post(
                        "/api/v1/context/proposals/" + proposal.get("id").stringValue() + "/accept",
                        user.accessToken(),
                        null))
                .hasStatusOk();

        assertThat(events(user)).contains("- Trip to Bali, 3 to 10 March.");
        String sectionId = proposal.get("sectionId").stringValue();
        JsonNode versions =
                api.body(api.get("/api/v1/context/sections/" + sectionId + "/versions", user.accessToken()));
        assertThat(versions.get("versions").get(0).get("changedBy").stringValue())
                .isEqualTo("COACH_APPROVED");
    }

    @Test
    void deviceDataCanBeOverriddenAndChangesUndone() {
        TestUser user = Consents.consentedUser(api);
        String conversation = start(user);
        claude.enqueue("assistant/override_steps").enqueue("assistant/done_reply");

        send(user, conversation, "the watch missed about 4,000 steps at golf");

        JsonNode effective = api.body(
                        api.get("/api/v1/effective?from=" + today() + "&to=" + today(), user.accessToken()))
                .get(0)
                .get("steps");
        assertThat(effective.get("value").intValue()).isEqualTo(4000);
        assertThat(effective.get("overridden").booleanValue()).isTrue();

        claude.enqueue("assistant/undo_last").enqueue("assistant/done_reply");
        send(user, conversation, "undo that");
        assertThat(api.body(api.get("/api/v1/effective?from=" + today() + "&to=" + today(), user.accessToken()))
                        .get(0)
                        .get("steps")
                        .get("overridden")
                        .booleanValue())
                .isFalse();
    }

    // --- Helpers ---

    private static LocalDate today() {
        return LocalDateTime.now(SYDNEY).minusHours(3).toLocalDate();
    }

    private String log(TestUser user, LocalDate day, String description, int kcal) {
        return api.body(api.post(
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
                                        "time",
                                        "21:00",
                                        "food",
                                        Map.of("kcal", kcal))))))
                .get("entries")
                .get(0)
                .get("id")
                .stringValue();
    }

    private JsonNode entries(TestUser user, LocalDate day) {
        return api.body(api.get("/api/v1/entries?from=" + day, user.accessToken()))
                .get("entries");
    }

    private int setting(TestUser user, String key) {
        return api.body(api.get("/api/v1/settings", user.accessToken()))
                .get("settings")
                .valueStream()
                .filter(s -> s.get("key").stringValue().equals(key))
                .findFirst()
                .orElseThrow()
                .get("value")
                .intValue();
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

    private String start(TestUser user) {
        return api.body(api.post("/api/v1/conversations", user.accessToken(), Map.of("task", "assistant")))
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

    @SuppressWarnings("unused")
    private static Instant now() {
        return Instant.now();
    }

    /** The one row's encrypted value, opened with the person's key (SPEC FR-KEY-01). */
    private String opened(TestUser user, String table, String column) {
        byte[] stored = ownerJdbc()
                .queryForObject(
                        "select " + column + " from app." + table + " where user_id = ?", byte[].class, user.id());
        assertThat(stored[0]).as("encrypted").isEqualTo((byte) 1);
        return new TransactionTemplate(transactionManager).execute(tx -> {
            rowLevelSecurity.bindUser(user.id());
            return sealed.open(user.id(), table + "." + column, stored);
        });
    }
}
