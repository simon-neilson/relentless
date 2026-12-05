package app.relentless.logging;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** Logging, changing and reading entries and days (FR-FOOD-06, FR-FOOD-07, FR-ACT-02, FR-MEAS-02, FR-MEAS-03). */
class EntriesIntegrationTest extends IntegrationTest {

    static final String DAY = "2026-11-20";

    @Test
    void entriesLoggedTogetherAreOneChangeAndShowOnTheirDay() {
        TestUser user = Consents.consentedUser(api);

        JsonNode result = api.body(log(
                user,
                food("Flat white", 120, "08:10"),
                Map.of(
                        "kind",
                        "ACTIVITY",
                        "occurredOn",
                        DAY,
                        "description",
                        "Mowing the lawn",
                        "activity",
                        Map.of("type", "mowing", "durationMin", 60, "activeKcal", 310)),
                measurement("weight", 101.4, null)));

        assertThat(result.get("changesetId").isString()).isTrue();
        assertThat(result.get("undoSeconds").intValue()).isEqualTo(10);
        assertThat(result.get("entries")).hasSize(3);
        JsonNode coffee = result.get("entries").get(0);
        assertThat(coffee.get("provenance").stringValue()).isEqualTo("PRECISE");
        assertThat(coffee.get("confidence").decimalValue()).isEqualByComparingTo("1");
        assertThat(coffee.get("food").get("mealSlot").stringValue()).isEqualTo("BREAKFAST");
        assertThat(coffee.get("time").stringValue()).isEqualTo("08:10:00");

        JsonNode day = api.body(api.get("/api/v1/days/" + DAY, user.accessToken()));
        assertThat(day.get("entries")).hasSize(3);
        assertThat(day.get("totals").get("kcal").decimalValue()).isEqualByComparingTo("120");
        assertThat(day.get("totals").get("activeKcal").decimalValue()).isEqualByComparingTo("310");
        assertThat(day.get("totals").get("measurementCount").intValue()).isEqualTo(1);
        // A past day closes on its own after the cut-off hour the next day.
        assertThat(day.get("status").stringValue()).isEqualTo("CLOSED");
        assertThat(day.get("autoClosed").booleanValue()).isTrue();

        JsonNode history = api.body(api.get("/api/v1/history?from=" + DAY, user.accessToken()));
        assertThat(history.get("changesets")).hasSize(1);
        assertThat(history.get("changesets").get(0).get("origin").stringValue()).isEqualTo("FORM");
        assertThat(history.get("changesets").get(0).get("description").stringValue())
                .isEqualTo("Logged Flat white, Mowing the lawn, a measurement");
        assertThat(history.get("changesets").get(0).get("changes")).hasSize(3);
    }

    @Test
    void aRetryWithTheSameIdempotencyKeyLogsNothingNew() {
        TestUser user = Consents.consentedUser(api);
        Map<String, Object> body = Map.of("entries", List.of(food("Banana", 105, null)));

        JsonNode first = api.body(postWithKey(user, body, "key-1"));
        JsonNode second = api.body(postWithKey(user, body, "key-1"));

        assertThat(second.get("changesetId")).isEqualTo(first.get("changesetId"));
        assertThat(second.get("entries").get(0).get("id"))
                .isEqualTo(first.get("entries").get(0).get("id"));
        assertThat(entries(user)).hasSize(1);
    }

    @Test
    void measurementsConvertUnitsAndAreNeverEstimated() {
        TestUser user = Consents.consentedUser(api);

        JsonNode weight = api.body(log(user, measurement("weight", 220, "lb")))
                .get("entries")
                .get(0);
        assertThat(weight.get("measurement").get("value").decimalValue()).isEqualByComparingTo("99.79");
        assertThat(weight.get("measurement").get("unit").stringValue()).isEqualTo("kg");
        // The figure as typed is kept with its unit (FR-MEAS-02, D63).
        assertThat(weight.get("measurement").get("entered").decimalValue()).isEqualByComparingTo("220");
        assertThat(weight.get("measurement").get("enteredUnit").stringValue()).isEqualTo("lb");
        assertThat(weight.get("provenance").isNull()).isTrue();
        JsonNode inKg = api.body(log(user, measurement("weight", 99.5, "kg")))
                .get("entries")
                .get(0)
                .get("measurement");
        assertThat(inKg.get("entered").isNull()).isTrue();
        assertThat(inKg.get("enteredUnit").isNull()).isTrue();

        Map<String, Object> estimated = Map.of(
                "kind",
                "MEASUREMENT",
                "occurredOn",
                DAY,
                "provenance",
                "ESTIMATED",
                "measurement",
                Map.of("typeKey", "waist", "value", 95));
        assertThat(log(user, estimated)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(log(user, measurement("waist", 37, "lb"))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(log(user, measurement("no_such_type", 1, null))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void bloodPressureIsStoredEncryptedAndReturnedInTheClear() {
        TestUser user = Consents.consentedUser(api);

        JsonNode bp = api.body(log(
                        user,
                        Map.of(
                                "kind",
                                "MEASUREMENT",
                                "occurredOn",
                                DAY,
                                "measurement",
                                Map.of("typeKey", "blood_pressure", "value", 128, "value2", 82))))
                .get("entries")
                .get(0);

        assertThat(bp.get("measurement").get("value").decimalValue()).isEqualByComparingTo("128");
        assertThat(bp.get("measurement").get("value2").decimalValue()).isEqualByComparingTo("82");
        Map<String, Object> row = ownerJdbc()
                .queryForMap(
                        "select value_num, value_text, value_encrypted from app.measurement where user_id = ?",
                        user.id());
        assertThat(row.get("value_num")).isNull();
        assertThat(row.get("value_encrypted")).isEqualTo(true);
        assertThat(new String((byte[]) row.get("value_text"), java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("128");
        // The history's states are sealed too, so the value can't be read from them either.
        List<byte[]> revisions = ownerJdbc()
                .queryForList(
                        "select after from app.entity_revision where user_id = ? and after is not null",
                        byte[].class,
                        user.id());
        assertThat(revisions).isNotEmpty().allSatisfy(after -> {
            assertThat(after[0]).isIn((byte) 1, (byte) 2);
            assertThat(new String(after, java.nio.charset.StandardCharsets.ISO_8859_1))
                    .doesNotContain("128");
        });

        assertThat(entries(user).get(0).get("measurement").get("value").decimalValue())
                .isEqualByComparingTo("128");
        Integer reads = ownerJdbc()
                .queryForObject(
                        "select count(*) from app.audit_event where user_id = ? and action = 'SENSITIVE_MEASUREMENT_READ'",
                        Integer.class,
                        user.id());
        assertThat(reads).isPositive();
    }

    @Test
    void entriesCanBeChangedDeletedAndRestored() {
        TestUser user = Consents.consentedUser(api);
        String id = api.body(log(user, food("Beer", 150, "19:30")))
                .get("entries")
                .get(0)
                .get("id")
                .stringValue();

        JsonNode changed = api.body(api.patch(
                        "/api/v1/entries/" + id,
                        user.accessToken(),
                        Map.of("description", "Schooner of pale ale", "food", Map.of("kcal", 180, "alcoholStd", 1.6))))
                .get("entries")
                .get(0);
        assertThat(changed.get("description").stringValue()).isEqualTo("Schooner of pale ale");
        assertThat(changed.get("food").get("kcal").decimalValue()).isEqualByComparingTo("180");
        assertThat(changed.get("food").get("mealSlot").stringValue()).isEqualTo("DINNER");

        assertThat(api.delete("/api/v1/entries/" + id, user.accessToken(), null))
                .hasStatusOk();
        assertThat(entries(user)).isEmpty();
        JsonNode withDeleted =
                api.body(api.get("/api/v1/entries?from=" + DAY + "&includeDeleted=true", user.accessToken()));
        assertThat(withDeleted.get("entries").get(0).get("deleted").booleanValue())
                .isTrue();

        assertThat(api.post("/api/v1/entries/" + id + "/restore", user.accessToken(), null))
                .hasStatusOk();
        assertThat(entries(user)).hasSize(1);
    }

    @Test
    void movingAnEntryToAnotherDayKeepsItsTime() {
        TestUser user = Consents.consentedUser(api);
        String id = api.body(log(user, food("Toast", 200, "07:45")))
                .get("entries")
                .get(0)
                .get("id")
                .stringValue();

        JsonNode moved = api.body(
                        api.patch("/api/v1/entries/" + id, user.accessToken(), Map.of("occurredOn", "2026-11-19")))
                .get("entries")
                .get(0);

        assertThat(moved.get("occurredOn").stringValue()).isEqualTo("2026-11-19");
        assertThat(moved.get("time").stringValue()).isEqualTo("07:45:00");
    }

    @Test
    void healthDataNeedsConsent() {
        TestUser user = api.registerUser();

        assertThat(log(user, food("Apple", 80, null))).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void anotherUsersEntryCantBeSeenOrChanged() {
        TestUser owner = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        String id = api.body(log(owner, food("Apple", 80, null)))
                .get("entries")
                .get(0)
                .get("id")
                .stringValue();

        assertThat(api.get("/api/v1/entries/" + id, other.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.delete("/api/v1/entries/" + id, other.accessToken(), null))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.body(api.get("/api/v1/days/" + DAY, other.accessToken())).get("entries"))
                .isEmpty();
    }

    @Test
    void daysCanBeClosedAndReopenedAndShowWhenTheyWereReconstructed() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.body(api.get("/api/v1/days/2026-11-27", user.accessToken()))
                        .get("status")
                        .stringValue())
                .isEqualTo("UNLOGGED");

        log(
                user,
                Map.of(
                        "kind", "FOOD",
                        "occurredOn", "2026-11-27",
                        "description", "A usual weekday",
                        "provenance", "RECONSTRUCTED",
                        "food", Map.of("kcal", 2300)));
        assertThat(api.body(api.get("/api/v1/days/2026-11-27", user.accessToken()))
                        .get("status")
                        .stringValue())
                .isEqualTo("RECONSTRUCTED");

        JsonNode reopened = api.body(api.post("/api/v1/days/2026-11-27/reopen", user.accessToken(), null));
        assertThat(reopened.get("status").stringValue()).isEqualTo("OPEN");
        JsonNode closed = api.body(api.post("/api/v1/days/2026-11-27/close", user.accessToken(), null));
        assertThat(closed.get("status").stringValue()).isEqualTo("RECONSTRUCTED");
        assertThat(closed.get("autoClosed").booleanValue()).isFalse();

        JsonNode range = api.body(api.get("/api/v1/days?from=2026-11-26&to=2026-11-27", user.accessToken()));
        assertThat(range.get("days").get(0).get("status").stringValue()).isEqualTo("UNLOGGED");
        assertThat(range.get("days").get(1).get("kcal").decimalValue()).isEqualByComparingTo("2300");
    }

    @Test
    void measurementTypesAreSeededAndDefinitionChangesStartAVersion() {
        TestUser user = Consents.consentedUser(api);
        JsonNode types = api.body(api.get("/api/v1/measurement-types", user.accessToken()))
                .get("types");
        assertThat(types.valueStream().map(t -> t.get("key").stringValue()))
                .contains("weight", "waist", "hip", "blood_pressure", "skeletal_muscle_mass");
        JsonNode waist = types.valueStream()
                .filter(t -> t.get("key").stringValue().equals("waist"))
                .findFirst()
                .orElseThrow();
        assertThat(waist.get("definitionConfirmed").booleanValue()).isFalse();
        assertThat(waist.get("definition").get("what").stringValue()).contains("just below the navel");

        log(user, measurement("waist", 104, null));
        JsonNode updated = api.body(api.patch(
                "/api/v1/measurement-types/" + waist.get("id").stringValue(),
                user.accessToken(),
                Map.of(
                        "definition",
                        Map.of(
                                "what", "Around the belly at the navel",
                                "how", "Relaxed breath out",
                                "timing", "Morning",
                                "equipment", "Tape"))));
        assertThat(updated.get("definitionVersion").intValue()).isEqualTo(2);
        assertThat(updated.get("definitionConfirmed").booleanValue()).isTrue();

        log(user, measurement("waist", 103, null));
        assertThat(entries(user)
                        .valueStream()
                        .map(e -> e.get("measurement").get("definitionVersion").intValue()))
                .containsExactly(1, 2);
        JsonNode history = api.body(api.get(
                "/api/v1/measurement-types/" + waist.get("id").stringValue() + "/versions", user.accessToken()));
        assertThat(history.get("versions")).hasSize(2);
    }

    @Test
    void aTypeOfYourOwnCanBeAddedAndLogged() {
        TestUser user = Consents.consentedUser(api);
        MvcTestResult created = api.post(
                "/api/v1/measurement-types",
                user.accessToken(),
                Map.of(
                        "key",
                        "calf",
                        "label",
                        "Calf",
                        "unit",
                        "cm",
                        "valueKind",
                        "NUMBER",
                        "definition",
                        Map.of("what", "Widest part of the calf", "how", "", "timing", "", "equipment", "")));
        assertThat(created).hasStatus(HttpStatus.CREATED);
        // Its key is random, so the type's id doesn't show its name, and its words are encrypted
        // with the person's key (SPEC FR-KEY-01).
        String key = api.body(created).get("key").stringValue();
        assertThat(key).startsWith("m_").doesNotContain("calf");
        byte[] label = ownerJdbc()
                .queryForObject(
                        "select label from app.measurement_type where user_id = ? and key = ?",
                        byte[].class,
                        user.id(),
                        key);
        assertThat(label[0]).isIn((byte) 1, (byte) 2);

        assertThat(log(user, measurement(key, 41.5, null))).hasStatus(HttpStatus.CREATED);
    }

    // --- Helpers ---

    static Map<String, Object> food(String description, int kcal, String time) {
        Map<String, Object> entry = new java.util.HashMap<>(
                Map.of("kind", "FOOD", "occurredOn", DAY, "description", description, "food", Map.of("kcal", kcal)));
        if (time != null) {
            entry.put("time", time);
        }
        return entry;
    }

    static Map<String, Object> measurement(String key, double value, String unit) {
        Map<String, Object> m = new java.util.HashMap<>(Map.of("typeKey", key, "value", value));
        if (unit != null) {
            m.put("unit", unit);
        }
        return Map.of("kind", "MEASUREMENT", "occurredOn", DAY, "measurement", m);
    }

    @SafeVarargs
    final MvcTestResult log(TestUser user, Map<String, Object>... entries) {
        return api.post("/api/v1/entries", user.accessToken(), Map.of("entries", List.of(entries)));
    }

    private MvcTestResult postWithKey(TestUser user, Object body, String key) {
        return mvc.post()
                .uri("/api/v1/entries")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))
                .exchange();
    }

    private JsonNode entries(TestUser user) {
        return api.body(api.get("/api/v1/entries?from=" + DAY, user.accessToken()))
                .get("entries");
    }
}
