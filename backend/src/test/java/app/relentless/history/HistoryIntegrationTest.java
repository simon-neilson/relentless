package app.relentless.history;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Undo and revert restore the exact earlier state (FR-HIST-01 to FR-HIST-03, SPEC §5.7). */
class HistoryIntegrationTest extends IntegrationTest {

    private static final String DAY = "2026-11-21";

    @Test
    void undoingALogRemovesItsEntriesAndUndoingTheUndoBringsThemBack() {
        TestUser user = Consents.consentedUser(api);
        JsonNode logged = log(user, food("Coffee", 60), food("Banana", 105));

        JsonNode undo = api.body(api.post(undoPath(logged), user.accessToken(), null));
        assertThat(undo.get("changes")).hasSize(2);
        assertThat(undo.get("changeset").get("origin").stringValue()).isEqualTo("UNDO");
        assertThat(undo.get("changeset").get("description").stringValue()).startsWith("Undo: Logged Coffee");
        assertThat(entries(user)).isEmpty();
        assertThat(api.post(undoPath(logged), user.accessToken(), null)).hasStatus(HttpStatus.CONFLICT);

        String undoId = undo.get("changeset").get("id").stringValue();
        assertThat(api.post("/api/v1/changesets/" + undoId + "/undo", user.accessToken(), null))
                .hasStatusOk();
        assertThat(entries(user)).hasSize(2);
        JsonNode original = api.body(
                api.get("/api/v1/changesets/" + logged.get("changesetId").stringValue(), user.accessToken()));
        assertThat(original.get("revertedAt").isNull()).isTrue();
    }

    @Test
    void undoingAnEditPutsTheOldValuesBack() {
        TestUser user = Consents.consentedUser(api);
        String id = id(log(user, food("Rice", 200)));
        JsonNode edit = api.body(api.patch(
                "/api/v1/entries/" + id, user.accessToken(), Map.of("food", Map.of("kcal", 340, "proteinG", 7))));

        api.post(undoPath(edit), user.accessToken(), null);

        JsonNode rice = entries(user).get(0);
        assertThat(rice.get("food").get("kcal").decimalValue()).isEqualByComparingTo("200");
        assertThat(rice.get("food").get("proteinG").isNull()).isTrue();
    }

    @Test
    void undoingADeleteRestoresTheEntry() {
        TestUser user = Consents.consentedUser(api);
        String id = id(log(user, food("Beer", 150)));
        JsonNode deleted = api.body(api.delete("/api/v1/entries/" + id, user.accessToken(), null));

        api.post(undoPath(deleted), user.accessToken(), null);

        assertThat(entries(user)).hasSize(1);
    }

    @Test
    void undoLastUndoesTheMostRecentChange() {
        TestUser user = Consents.consentedUser(api);
        log(user, food("Coffee", 60));
        log(user, food("Muffin", 420));

        assertThat(api.post("/api/v1/changesets/last/undo", user.accessToken(), null))
                .hasStatusOk();

        assertThat(entries(user).valueStream().map(e -> e.get("description").stringValue()))
                .containsExactly("Coffee");
    }

    @Test
    void laterEditsToTheSameEntriesAreAConflictTheUserResolves() {
        TestUser user = Consents.consentedUser(api);
        JsonNode logged = log(user, food("Pasta", 600), food("Salad", 150));
        String pasta = logged.get("entries").get(0).get("id").stringValue();
        api.patch("/api/v1/entries/" + pasta, user.accessToken(), Map.of("food", Map.of("kcal", 450)));

        var asked = api.post(undoPath(logged), user.accessToken(), null);
        assertThat(asked).hasStatus(HttpStatus.CONFLICT);
        assertThat(api.body(asked).get("conflicts").get(0).get("description").stringValue())
                .isEqualTo("Pasta");
        assertThat(entries(user)).hasSize(2);

        JsonNode kept = api.body(api.post(undoPath(logged), user.accessToken(), Map.of("conflictMode", "KEEP_LATER")));
        assertThat(kept.get("conflicts")).hasSize(1);
        assertThat(entries(user).valueStream().map(e -> e.get("description").stringValue()))
                .containsExactly("Pasta");
    }

    @Test
    void discardingLaterEditsUndoesEverything() {
        TestUser user = Consents.consentedUser(api);
        JsonNode logged = log(user, food("Pasta", 600));
        api.patch("/api/v1/entries/" + id(logged), user.accessToken(), Map.of("food", Map.of("kcal", 450)));

        api.post(undoPath(logged), user.accessToken(), Map.of("conflictMode", "DISCARD_LATER"));

        assertThat(entries(user)).isEmpty();
    }

    @Test
    void aDayCanBePutBackExactlyAsItWasWithAPreviewFirst() throws InterruptedException {
        TestUser user = Consents.consentedUser(api);
        String toast = id(log(user, food("Toast", 200)));
        String juice = id(log(user, food("Juice", 110)));
        Thread.sleep(20);
        Instant morning = Instant.now();
        Thread.sleep(20);
        api.patch("/api/v1/entries/" + toast, user.accessToken(), Map.of("food", Map.of("kcal", 260)));
        api.delete("/api/v1/entries/" + juice, user.accessToken(), null);
        log(user, food("Biscuits", 300));
        // A change to another day isn't touched.
        Map<String, Object> otherDay = new HashMap<>(food("Dinner", 700));
        otherDay.put("occurredOn", "2026-11-22");
        log(user, otherDay);

        Map<String, Object> revert =
                Map.of("scope", Map.of("kind", "RANGE", "from", DAY), "at", morning.toString(), "dryRun", true);
        JsonNode preview = api.body(api.post("/api/v1/revert", user.accessToken(), revert));
        assertThat(preview.get("dryRun").booleanValue()).isTrue();
        assertThat(preview.get("changeset").isNull()).isTrue();
        assertThat(preview.get("changes")
                        .valueStream()
                        .map(c -> c.get("action").stringValue() + " "
                                + c.get("description").stringValue()))
                .containsExactlyInAnyOrder("CHANGED Toast", "RESTORED Juice", "DELETED Biscuits");
        assertThat(entries(user)).hasSize(2);

        Map<String, Object> apply = new HashMap<>(revert);
        apply.put("dryRun", false);
        JsonNode applied = api.body(api.post("/api/v1/revert", user.accessToken(), apply));
        assertThat(applied.get("changeset").get("origin").stringValue()).isEqualTo("REVERT");

        JsonNode day = entries(user);
        assertThat(day.valueStream()
                        .map(e -> e.get("description").stringValue() + " "
                                + e.get("food").get("kcal").decimalValue().intValue()))
                .containsExactlyInAnyOrder("Toast 200", "Juice 110");
        assertThat(api.body(api.get("/api/v1/entries?from=2026-11-22", user.accessToken()))
                        .get("entries"))
                .hasSize(1);

        // The revert is a change too, and can be undone.
        api.post(
                "/api/v1/changesets/" + applied.get("changeset").get("id").stringValue() + "/undo",
                user.accessToken(),
                null);
        assertThat(entries(user)).hasSize(2);
        assertThat(entries(user).valueStream().map(e -> e.get("description").stringValue()))
                .containsExactlyInAnyOrder("Toast", "Biscuits");
    }

    @Test
    void puttingBackABatchAsksAboutLaterEditsOutsideIt() throws InterruptedException {
        TestUser user = Consents.consentedUser(api);
        Thread.sleep(20);
        Instant before = Instant.now();
        Thread.sleep(20);
        JsonNode batch = log(user, food("Imported lunch", 500), food("Imported dinner", 800));
        String lunch = batch.get("entries").get(0).get("id").stringValue();
        api.patch("/api/v1/entries/" + lunch, user.accessToken(), Map.of("description", "Corrected lunch"));

        Map<String, Object> revert = new HashMap<>(Map.of(
                "scope",
                        Map.of(
                                "kind",
                                "CHANGESETS",
                                "changesetIds",
                                List.of(batch.get("changesetId").stringValue())),
                "at", before.toString(),
                "dryRun", true));
        JsonNode preview = api.body(api.post("/api/v1/revert", user.accessToken(), revert));
        assertThat(preview.get("conflicts")).hasSize(1);

        revert.put("dryRun", false);
        assertThat(api.post("/api/v1/revert", user.accessToken(), revert)).hasStatus(HttpStatus.CONFLICT);

        revert.put("conflictMode", "KEEP_LATER");
        api.post("/api/v1/revert", user.accessToken(), revert);
        assertThat(entries(user).valueStream().map(e -> e.get("description").stringValue()))
                .containsExactly("Corrected lunch");
    }

    @Test
    void theListCanComeWithCountsAndAChangeOpensWithItsChanges() {
        TestUser user = Consents.consentedUser(api);
        JsonNode logged = log(user, food("Coffee", 60), food("Banana", 105));
        String range = "/api/v1/history?from=" + DAY + "&to=" + DAY;

        JsonNode full =
                api.body(api.get(range, user.accessToken())).get("changesets").get(0);
        assertThat(full.get("changes")).hasSize(2);
        assertThat(full.get("changeCount").intValue()).isEqualTo(2);

        JsonNode brief = api.body(api.get(range + "&changes=false", user.accessToken()))
                .get("changesets")
                .get(0);
        assertThat(brief.get("id").stringValue())
                .isEqualTo(logged.get("changesetId").stringValue());
        assertThat(brief.get("changes")).isEmpty();
        assertThat(brief.get("changeCount").intValue()).isEqualTo(2);

        JsonNode opened =
                api.body(api.get("/api/v1/changesets/" + brief.get("id").stringValue(), user.accessToken()));
        assertThat(opened.get("changes")).hasSize(2);
    }

    @Test
    void anotherUsersChangesCantBeUndone() {
        TestUser owner = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        JsonNode logged = log(owner, food("Coffee", 60));

        assertThat(api.post(undoPath(logged), other.accessToken(), null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.body(api.get("/api/v1/history", other.accessToken())).get("changesets"))
                .isEmpty();
    }

    // --- Helpers ---

    private static Map<String, Object> food(String description, int kcal) {
        return Map.of("kind", "FOOD", "occurredOn", DAY, "description", description, "food", Map.of("kcal", kcal));
    }

    @SafeVarargs
    private JsonNode log(TestUser user, Map<String, Object>... entries) {
        var result = api.post("/api/v1/entries", user.accessToken(), Map.of("entries", List.of(entries)));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result);
    }

    private static String id(JsonNode result) {
        return result.get("entries").get(0).get("id").stringValue();
    }

    private static String undoPath(JsonNode result) {
        return "/api/v1/changesets/" + result.get("changesetId").stringValue() + "/undo";
    }

    private JsonNode entries(TestUser user) {
        return api.body(api.get("/api/v1/entries?from=" + DAY, user.accessToken()))
                .get("entries");
    }
}
