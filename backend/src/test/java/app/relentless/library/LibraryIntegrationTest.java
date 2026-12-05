package app.relentless.library;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.MealSlot;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Library items scale in code and log with one tap, with no AI call (FR-FOOD-05, FR-FOOD-09, FR-ACT-04). */
class LibraryIntegrationTest extends IntegrationTest {

    private static final String DAY = "2026-11-19";

    @Autowired
    private EntryService entryService;

    @Test
    void systemMadeEntriesAreNeverSuggested() {
        TestUser user = Consents.consentedUser(api);
        LocalDate today = java.time.LocalDateTime.now(java.time.ZoneId.of("Australia/Sydney"))
                .minusHours(3)
                .toLocalDate();
        for (ChangeOrigin origin : List.of(ChangeOrigin.IMPORT, ChangeOrigin.ESTIMATE)) {
            for (int i = 0; i < 3; i++) {
                entryService.log(
                        user.id(),
                        new EntriesApi.LogRequest(
                                List.of(new EntriesApi.EntryInput(
                                        EntryKind.FOOD,
                                        today.minusDays(i),
                                        null,
                                        "Made by " + origin,
                                        null,
                                        null,
                                        null,
                                        new EntriesApi.FoodFields(
                                                MealSlot.SNACK,
                                                null,
                                                null,
                                                BigDecimal.valueOf(1800),
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null),
                                        null,
                                        null)),
                                null),
                        ChangeMeta.of(origin));
            }
        }
        JsonNode suggestions = api.body(api.get("/api/v1/library/suggestions", user.accessToken()));
        assertThat(suggestions.get("foods")).isEmpty();
    }

    @Test
    void aFoodScalesToAnyQuantity() {
        TestUser user = Consents.consentedUser(api);
        String oats =
                createFood(user, Map.of("name", "Rolled oats", "basis", "PER_100G", "kcal", 375, "proteinG", 12.5));
        String egg = createFood(user, Map.of("name", "Egg", "basis", "PER_PIECE", "servingNote", "large", "kcal", 78));

        JsonNode oatsEntry = logFood(user, oats, Map.of("occurredOn", DAY, "quantity", 60));
        assertThat(oatsEntry.get("description").stringValue()).isEqualTo("Rolled oats, 60 g");
        assertThat(oatsEntry.get("food").get("kcal").decimalValue()).isEqualByComparingTo("225");
        assertThat(oatsEntry.get("food").get("proteinG").decimalValue()).isEqualByComparingTo("7.5");
        assertThat(oatsEntry.get("source").stringValue()).isEqualTo("FORM");

        JsonNode eggs = logFood(user, egg, Map.of("occurredOn", DAY, "quantity", 2));
        assertThat(eggs.get("description").stringValue()).isEqualTo("2 × Egg");
        assertThat(eggs.get("food").get("kcal").decimalValue()).isEqualByComparingTo("156");
        assertThat(logFood(user, egg, Map.of("occurredOn", DAY))
                        .get("food")
                        .get("kcal")
                        .decimalValue())
                .isEqualByComparingTo("78");

        assertThat(api.post(
                        "/api/v1/library/foods/" + oats + "/log",
                        user.accessToken(),
                        Map.of("quantity", 2, "unit", "piece")))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post(
                        "/api/v1/library/foods/" + oats + "/log",
                        user.accessToken(),
                        Map.of("quantity", 0.5, "unit", "kg")))
                .hasStatus(HttpStatus.CREATED);
    }

    @Test
    void aMealLogsAllItsItemsAsOneChange() {
        TestUser user = Consents.consentedUser(api);
        String oats = createFood(user, Map.of("name", "Rolled oats", "basis", "PER_100G", "kcal", 375));
        JsonNode meal = api.body(api.post(
                "/api/v1/library/meals",
                user.accessToken(),
                Map.of(
                        "name", "Usual breakfast",
                        "mealSlot", "BREAKFAST",
                        "items",
                                List.of(
                                        Map.of("foodItemId", oats, "description", "Oats", "quantity", 60, "unit", "g"),
                                        Map.of("description", "Flat white", "kcal", 120)))));
        assertThat(meal.get("kcal").decimalValue()).isEqualByComparingTo("345");

        JsonNode result = api.body(api.post(
                "/api/v1/library/meals/" + meal.get("id").stringValue() + "/log",
                user.accessToken(),
                Map.of("occurredOn", DAY)));

        assertThat(result.get("entries")).hasSize(2);
        assertThat(result.get("entries")
                        .valueStream()
                        .map(e -> e.get("food").get("mealSlot").stringValue()))
                .containsOnly("BREAKFAST");
        api.post("/api/v1/changesets/" + result.get("changesetId").stringValue() + "/undo", user.accessToken(), null);
        assertThat(api.body(api.get("/api/v1/entries?from=" + DAY, user.accessToken()))
                        .get("entries"))
                .isEmpty();
    }

    @Test
    void anActivityUsesItsTypicalBurnScaledByDuration() {
        TestUser user = Consents.consentedUser(api);
        String mowing = api.body(api.post(
                        "/api/v1/library/activities",
                        user.accessToken(),
                        Map.of(
                                "name",
                                "Mowing",
                                "type",
                                "mowing",
                                "basis",
                                "PER_HOUR",
                                "typicalActiveKcal",
                                300,
                                "typicalDurationMin",
                                60)))
                .get("id")
                .stringValue();

        JsonNode entry = api.body(api.post(
                        "/api/v1/library/activities/" + mowing + "/log",
                        user.accessToken(),
                        Map.of("occurredOn", DAY, "durationMin", 90)))
                .get("entries")
                .get(0);

        assertThat(entry.get("activity").get("activeKcal").decimalValue()).isEqualByComparingTo("450");
        assertThat(entry.get("activity").get("activityItemId").stringValue()).isEqualTo(mowing);
    }

    @Test
    void chipsPutTheMostUsedFirstAndRepeatsAreOfferedForSaving() {
        TestUser user = Consents.consentedUser(api);
        String rare = createFood(user, Map.of("name", "Muesli bar", "basis", "PER_PIECE", "kcal", 180));
        String often = createFood(user, Map.of("name", "Apple", "basis", "PER_PIECE", "kcal", 80));
        logFood(user, often, Map.of("occurredOn", DAY));
        logFood(user, often, Map.of("occurredOn", DAY));
        logFood(user, rare, Map.of("occurredOn", DAY));

        JsonNode chips = api.body(api.get("/api/v1/library/chips", user.accessToken()));
        assertThat(chips.get("foods").valueStream().map(f -> f.get("name").stringValue()))
                .containsExactly("Apple", "Muesli bar");

        String today = java.time.LocalDateTime.now(java.time.ZoneId.of("Australia/Sydney"))
                .minusHours(3)
                .toLocalDate()
                .toString();
        for (int i = 0; i < 3; i++) {
            api.post(
                    "/api/v1/entries",
                    user.accessToken(),
                    Map.of(
                            "entries",
                            List.of(
                                    Map.of(
                                            "kind",
                                            "FOOD",
                                            "occurredOn",
                                            today,
                                            "description",
                                            "Banana bread",
                                            "food",
                                            Map.of("kcal", 320, "mealSlot", "SNACK")),
                                    Map.of(
                                            "kind",
                                            "FOOD",
                                            "occurredOn",
                                            today,
                                            "description",
                                            "Latte",
                                            "food",
                                            Map.of("kcal", 150, "mealSlot", "SNACK")))));
        }
        JsonNode suggestions = api.body(api.get("/api/v1/library/suggestions", user.accessToken()));
        assertThat(suggestions
                        .get("foods")
                        .valueStream()
                        .map(f -> f.get("description").stringValue()))
                .contains("Banana bread", "Latte");
        assertThat(suggestions.get("foods").get(0).get("times").intValue()).isEqualTo(3);
    }

    @Test
    void aLibrarysNamesAndFiguresAreStoredEncrypted() {
        TestUser user = Consents.consentedUser(api);
        String oats = createFood(user, Map.of("name", "Rolled oats", "basis", "PER_100G", "kcal", 375));
        assertThat(api.post(
                        "/api/v1/library/meals",
                        user.accessToken(),
                        Map.of(
                                "name",
                                "Usual breakfast",
                                "items",
                                List.of(Map.of(
                                        "foodItemId", oats, "description", "Oats", "quantity", 60, "unit", "g")))))
                .hasStatus(HttpStatus.CREATED);
        assertThat(api.post(
                        "/api/v1/library/activities",
                        user.accessToken(),
                        Map.of("name", "Mowing", "type", "mowing", "basis", "PER_SESSION", "typicalActiveKcal", 310)))
                .hasStatus(HttpStatus.CREATED);

        assertSealed("select name, aliases, kcal, use_count from app.food_item where user_id = ?", user, "oats", "375");
        // The item's description, not its 2-digit quantity: random ciphertext holds any 2 given characters often enough
        // to fail now and then.
        assertSealed(
                "select name, items, use_count from app.meal_template where user_id = ?", user, "breakfast", "Oats");
        assertSealed(
                "select name, type, typical_active_kcal, samples from app.activity_item where user_id = ?",
                user,
                "owing",
                "310");
        assertThat(api.body(api.get("/api/v1/library/foods", user.accessToken()))
                        .get("foods")
                        .get(0)
                        .get("name")
                        .stringValue())
                .isEqualTo("Rolled oats");
    }

    @Test
    void anotherUsersLibraryIsHidden() {
        TestUser owner = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        String apple = createFood(owner, Map.of("name", "Apple", "basis", "PER_PIECE", "kcal", 80));

        assertThat(api.body(api.get("/api/v1/library/foods", other.accessToken()))
                        .get("foods"))
                .isEmpty();
        assertThat(api.post("/api/v1/library/foods/" + apple + "/log", other.accessToken(), Map.of()))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void aLoggedFoodSavesPerHundredGramsAndLinksItsEntriesInAnyAmount() {
        TestUser user = Consents.consentedUser(api);
        String today = java.time.LocalDateTime.now(java.time.ZoneId.of("Australia/Sydney"))
                .minusHours(3)
                .toLocalDate()
                .toString();
        JsonNode first = logEntry(user, today, "80 g test crisps", 80, "g", 400);
        logEntry(user, today, "test crisps, 100 g", 100, "g", 500);
        logEntry(user, today, "Test crisps 50g", 50, "g", 250);
        logEntry(user, today, "1 cup test crisps", 1, "cup", 300);

        JsonNode suggestions = api.body(api.get("/api/v1/library/suggestions", user.accessToken()));
        JsonNode crisps = suggestions.get("foods").get(0);
        assertThat(crisps.get("times").intValue()).isEqualTo(4);
        assertThat(crisps.get("food").get("name").stringValue()).isEqualToIgnoringCase("test crisps");

        var saved =
                api.post("/api/v1/library/foods/from-entry/" + first.get("id").stringValue(), user.accessToken(), null);
        assertThat(saved).hasStatus(HttpStatus.OK);
        JsonNode body = api.body(saved);
        assertThat(body.get("created").booleanValue()).isTrue();
        assertThat(body.get("linked").intValue())
                .as("the cup can't scale per 100 g")
                .isEqualTo(3);
        assertThat(body.get("food").get("name").stringValue()).isEqualTo("test crisps");
        assertThat(body.get("food").get("basis").stringValue()).isEqualTo("PER_100G");
        assertThat(body.get("food").get("kcal").decimalValue()).isEqualByComparingTo("500");

        String food = body.get("food").get("id").stringValue();
        JsonNode more = logFood(user, food, Map.of("occurredOn", DAY, "quantity", 30));
        assertThat(more.get("food").get("kcal").decimalValue()).isEqualByComparingTo("150");

        JsonNode suggestionsAfter = api.body(api.get("/api/v1/library/suggestions", user.accessToken()));
        assertThat(suggestionsAfter.get("foods")).isEmpty();

        JsonNode again = api.body(api.post(
                "/api/v1/library/foods/from-entry/" + first.get("id").stringValue(), user.accessToken(), null));
        assertThat(again.get("created").booleanValue()).isFalse();
        assertThat(again.get("food").get("id").stringValue()).isEqualTo(food);
        assertThat(again.get("linked").intValue()).isZero();
    }

    private JsonNode logEntry(TestUser user, String day, String description, double quantity, String unit, int kcal) {
        var result = api.post(
                "/api/v1/entries",
                user.accessToken(),
                Map.of(
                        "entries",
                        List.of(Map.of(
                                "kind",
                                "FOOD",
                                "occurredOn",
                                day,
                                "description",
                                description,
                                "food",
                                Map.of("kcal", kcal, "quantity", quantity, "unit", unit, "mealSlot", "SNACK")))));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("entries").get(0);
    }

    private void assertSealed(String query, TestUser user, String... hidden) {
        for (Object stored : ownerJdbc().queryForMap(query, user.id()).values()) {
            byte[] bytes = (byte[]) stored;
            assertThat(bytes[0]).as("encrypted").isIn((byte) 1, (byte) 2);
            assertThat(new String(bytes, StandardCharsets.ISO_8859_1)).doesNotContain(hidden);
        }
    }

    private String createFood(TestUser user, Map<String, Object> food) {
        var result = api.post("/api/v1/library/foods", user.accessToken(), food);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("id").stringValue();
    }

    private JsonNode logFood(TestUser user, String id, Map<String, Object> request) {
        var result = api.post("/api/v1/library/foods/" + id + "/log", user.accessToken(), request);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("entries").get(0);
    }
}
