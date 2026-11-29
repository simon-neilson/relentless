package app.relentless.drafts;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** Drafts are reviewed day by day, then saved as a batch that can be undone (FR-BACK-03, FR-HIST-02). */
class DraftsIntegrationTest extends IntegrationTest {

    @Autowired
    private DraftService drafts;

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void aDraftIsReviewedAndSavedDayByDay() {
        TestUser user = Consents.consentedUser(api);
        UUID id = backfill(user);

        JsonNode draft = api.body(api.get("/api/v1/drafts/" + id, user.accessToken()));
        assertThat(draft.get("days")).hasSize(2);
        assertThat(draft.get("days").get(0).get("kcal").decimalValue()).isEqualByComparingTo("2400");
        assertThat(draft.get("proposals").get(0).get("title").stringValue()).isEqualTo("Trip to Melbourne");
        assertThat(api.body(api.get("/api/v1/drafts", user.accessToken()))
                        .get("drafts")
                        .get(0)
                        .get("items")
                        .intValue())
                .isEqualTo(3);

        String beers = draft.get("days").get(0).get("items").get(1).get("id").stringValue();
        JsonNode edited = api.body(api.patch(
                "/api/v1/drafts/" + id,
                user.accessToken(),
                Map.of("items", List.of(Map.of("op", "EXCLUDE", "id", beers)))));
        assertThat(edited.get("days").get(0).get("kcal").decimalValue()).isEqualByComparingTo("2000");

        JsonNode first = api.body(api.post(
                "/api/v1/drafts/" + id + "/commit", user.accessToken(), Map.of("dates", List.of("2026-02-08"))));
        assertThat(first.get("changesetId").isString()).isTrue();
        assertThat(first.get("draft").get("status").stringValue()).isEqualTo("OPEN");
        JsonNode saved = entries(user, "2026-02-08");
        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).get("provenance").stringValue()).isEqualTo("RECONSTRUCTED");
        assertThat(saved.get(0).get("source").stringValue()).isEqualTo("BACKFILL");

        JsonNode rest = api.body(api.post("/api/v1/drafts/" + id + "/commit", user.accessToken(), null));
        assertThat(rest.get("draft").get("status").stringValue()).isEqualTo("COMMITTED");
        assertThat(entries(user, "2026-02-09")).hasSize(1);
        assertThat(api.body(api.get("/api/v1/drafts", user.accessToken())).get("drafts"))
                .isEmpty();

        // The batch is one change, and undoing it removes the day's entries.
        api.post("/api/v1/changesets/" + first.get("changesetId").stringValue() + "/undo", user.accessToken(), null);
        assertThat(entries(user, "2026-02-08")).isEmpty();
    }

    @Test
    void aSavedDraftListsItsChangesetsAndCanBePutBackWhole() {
        TestUser user = Consents.consentedUser(api);
        UUID id = backfill(user);
        assertThat(api.body(api.get("/api/v1/drafts/" + id, user.accessToken())).get("changesets"))
                .isEmpty();

        JsonNode first = api.body(api.post(
                "/api/v1/drafts/" + id + "/commit", user.accessToken(), Map.of("dates", List.of("2026-02-08"))));
        JsonNode rest = api.body(api.post("/api/v1/drafts/" + id + "/commit", user.accessToken(), null));

        JsonNode changesets = rest.get("draft").get("changesets");
        assertThat(changesets.valueStream().map(c -> c.get("id").stringValue()))
                .containsExactly(
                        first.get("changesetId").stringValue(),
                        rest.get("changesetId").stringValue());
        assertThat(changesets.get(0).get("revertedAt").isNull()).isTrue();

        // Put back as it was just before the first batch: both days' entries go.
        Instant before =
                Instant.parse(changesets.get(0).get("createdAt").stringValue()).minusMillis(1);
        JsonNode reverted = api.body(api.post(
                "/api/v1/revert",
                user.accessToken(),
                Map.of(
                        "scope",
                        Map.of(
                                "kind",
                                "CHANGESETS",
                                "changesetIds",
                                changesets
                                        .valueStream()
                                        .map(c -> c.get("id").stringValue())
                                        .toList()),
                        "at",
                        before.toString(),
                        "dryRun",
                        false)));
        assertThat(reverted.get("changes")).hasSize(3);
        assertThat(entries(user, "2026-02-08")).isEmpty();
        assertThat(entries(user, "2026-02-09")).isEmpty();
    }

    @Test
    void itemsCanBeAddedAndChangedAndProposalsDecided() {
        TestUser user = Consents.consentedUser(api);
        UUID id = backfill(user);
        JsonNode draft = api.body(api.get("/api/v1/drafts/" + id, user.accessToken()));
        String proposal = draft.get("proposals").get(0).get("id").stringValue();
        String dinner = draft.get("days").get(1).get("items").get(0).get("id").stringValue();

        JsonNode edited = api.body(api.patch(
                "/api/v1/drafts/" + id,
                user.accessToken(),
                Map.of(
                        "items",
                                List.of(
                                        Map.of(
                                                "op",
                                                "UPDATE",
                                                "id",
                                                dinner,
                                                "entry",
                                                food("2026-02-09", "Pub dinner", 1100)),
                                        Map.of("op", "ADD", "entry", food("2026-02-09", "Late kebab", 900))),
                        "proposalDecisions", List.of(Map.of("id", proposal, "status", "ACCEPTED")))));

        assertThat(edited.get("days").get(1).get("kcal").decimalValue()).isEqualByComparingTo("2000");
        assertThat(edited.get("proposals").get(0).get("status").stringValue()).isEqualTo("ACCEPTED");
        assertThat(api.patch(
                        "/api/v1/drafts/" + id,
                        user.accessToken(),
                        Map.of("items", List.of(Map.of("op", "ADD", "entry", Map.of("kind", "FOOD"))))))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aDiscardedDraftSavesNothingAndItsSourcesCanComeInAgain() {
        TestUser user = Consents.consentedUser(api);
        UUID id = backfill(user);
        assertThat(known(user, Set.of("row-1", "row-9"))).containsExactly("row-1");

        assertThat(api.delete("/api/v1/drafts/" + id, user.accessToken(), null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(api.post("/api/v1/drafts/" + id + "/commit", user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(entries(user, "2026-02-08")).isEmpty();
        assertThat(known(user, Set.of("row-1"))).isEmpty();
    }

    @Test
    void anotherUsersDraftIsHidden() {
        TestUser owner = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        UUID id = backfill(owner);

        assertThat(api.get("/api/v1/drafts/" + id, other.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.post("/api/v1/drafts/" + id + "/commit", other.accessToken(), null))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    // --- Helpers ---

    private UUID backfill(TestUser user) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(user.id());
            return drafts.createBound(
                            user.id(),
                            DraftOrigin.BACKFILL,
                            "Melbourne trip",
                            List.of(
                                    new DraftService.NewItem(input("2026-02-08", "Meals out", 2000), "row-1", null),
                                    new DraftService.NewItem(input("2026-02-08", "Four beers", 400), "row-2", null),
                                    new DraftService.NewItem(input("2026-02-09", "Dinner", 900), "row-3", null)),
                            List.of(new DraftService.NewProposal(
                                    DraftsApi.ProposalKind.CONTEXT_EVENT,
                                    "Trip to Melbourne",
                                    "Away 8 to 9 Feb, ate out.",
                                    LocalDate.parse("2026-02-08"),
                                    LocalDate.parse("2026-02-09"))),
                            null,
                            null)
                    .id();
        });
    }

    private Set<String> known(TestUser user, Set<String> refs) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(user.id());
            return drafts.knownSourceRefs(user.id(), refs);
        });
    }

    private static EntriesApi.EntryInput input(String day, String description, int kcal) {
        return new EntriesApi.EntryInput(
                EntryKind.FOOD,
                LocalDate.parse(day),
                null,
                description,
                null,
                new BigDecimal("0.5"),
                List.of("Usual restaurant portions"),
                new EntriesApi.FoodFields(
                        null, null, null, BigDecimal.valueOf(kcal), null, null, null, null, null, null, null),
                null,
                null);
    }

    private static Map<String, Object> food(String day, String description, int kcal) {
        return Map.of("kind", "FOOD", "occurredOn", day, "description", description, "food", Map.of("kcal", kcal));
    }

    private JsonNode entries(TestUser user, String day) {
        return api.body(api.get("/api/v1/entries?from=" + day, user.accessToken()))
                .get("entries");
    }
}
