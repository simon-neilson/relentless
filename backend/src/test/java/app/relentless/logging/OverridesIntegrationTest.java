package app.relentless.logging;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.history.ChangeOrigin;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Overrides survive re-syncs and give the effective value (FR-HIST-04, SPEC §5.7). */
class OverridesIntegrationTest extends IntegrationTest {

    private static final String DAY = "2026-11-18";

    @Autowired
    private EntryService entries;

    @Test
    void theDeviceTotalReplacesLoggedStepsAndOverridesTopItUp() {
        TestUser user = Consents.consentedUser(api);
        String device = syncSteps(user, 6000, "hc-steps-1");
        logSteps(user, 2000);
        assertThat(steps(user).get("value").intValue()).isEqualTo(6000);
        assertThat(steps(user).get("logged").intValue()).isEqualTo(2000);

        JsonNode added = api.body(api.post(
                "/api/v1/overrides",
                user.accessToken(),
                Map.of(
                        "date",
                        DAY,
                        "metric",
                        "STEPS",
                        "mode",
                        "ADD",
                        "value",
                        4000,
                        "reason",
                        "The watch was in the golf bag")));
        assertThat(steps(user).get("value").intValue()).isEqualTo(10000);
        assertThat(steps(user).get("overridden").booleanValue()).isTrue();

        // A re-sync replaces the device record; the override still applies.
        entries.delete(user.id(), List.of(java.util.UUID.fromString(device)), ChangeMeta.of(ChangeOrigin.SYNC));
        syncSteps(user, 6500, "hc-steps-2");
        assertThat(steps(user).get("value").intValue()).isEqualTo(10500);

        // Undoing the override brings the device value back.
        api.post("/api/v1/changesets/" + added.get("changesetId").stringValue() + "/undo", user.accessToken(), null);
        assertThat(steps(user).get("value").intValue()).isEqualTo(6500);
        assertThat(steps(user).get("overridden").booleanValue()).isFalse();
    }

    @Test
    void aReplacementWinsAndRemovingItBringsBackTheDeviceValue() {
        TestUser user = Consents.consentedUser(api);
        syncSteps(user, 6000, "hc-steps-3");
        JsonNode replaced = api.body(api.post(
                "/api/v1/overrides",
                user.accessToken(),
                Map.of(
                        "date",
                        DAY,
                        "metric",
                        "STEPS",
                        "mode",
                        "REPLACE",
                        "value",
                        12000,
                        "reason",
                        "Steps were 12,000, not 6,000")));
        assertThat(steps(user).get("value").intValue()).isEqualTo(12000);
        assertThat(api.body(api.get("/api/v1/overrides?from=" + DAY + "&to=" + DAY, user.accessToken()))
                        .get("overrides"))
                .hasSize(1);

        String id = replaced.get("override").get("id").stringValue();
        assertThat(api.delete("/api/v1/overrides/" + id, user.accessToken(), null))
                .hasStatusOk();
        assertThat(steps(user).get("value").intValue()).isEqualTo(6000);
    }

    @Test
    void aBadReadingCanBeExcluded() {
        TestUser user = Consents.consentedUser(api);
        JsonNode bp = api.body(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "MEASUREMENT",
                                        "occurredOn",
                                        DAY,
                                        "measurement",
                                        Map.of("typeKey", "blood_pressure", "value", 165, "value2", 95))))))
                .get("entries")
                .get(0);

        assertThat(api.post(
                        "/api/v1/overrides",
                        user.accessToken(),
                        Map.of(
                                "date",
                                DAY,
                                "metric",
                                "MEASUREMENT",
                                "mode",
                                "EXCLUDE",
                                "reason",
                                "Taken mid-workout",
                                "targetEntryId",
                                bp.get("id").stringValue())))
                .hasStatus(HttpStatus.CREATED);

        JsonNode reading = api.body(api.get("/api/v1/entries/" + bp.get("id").stringValue(), user.accessToken()));
        assertThat(reading.get("excluded").booleanValue()).isTrue();
        assertThat(api.post(
                        "/api/v1/overrides",
                        user.accessToken(),
                        Map.of("date", DAY, "metric", "MEASUREMENT", "mode", "EXCLUDE", "reason", "No target")))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post(
                        "/api/v1/overrides",
                        user.accessToken(),
                        Map.of("date", DAY, "metric", "STEPS", "mode", "ADD", "reason", "No value")))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void activeCaloriesFollowTheChosenSource() {
        TestUser user = Consents.consentedUser(api);
        entries.log(
                user.id(),
                new EntriesApi.LogRequest(List.of(activity(null, new BigDecimal("400"))), null),
                new ChangeMeta(ChangeOrigin.SYNC, null, "hc-kcal", null, "Samsung Health", "Galaxy Watch"));
        api.post(
                "/api/v1/entries",
                user.accessToken(),
                Map.of(
                        "entries",
                        List.of(Map.of(
                                "kind",
                                "ACTIVITY",
                                "occurredOn",
                                DAY,
                                "description",
                                "Golf",
                                "activity",
                                Map.of("type", "golf", "activeKcal", 900)))));

        // Added, the default, shows the larger of the device's and what was logged here, not both.
        assertThat(day(user).get("activeKcal").get("value").intValue()).isEqualTo(900);

        api.patch("/api/v1/settings", user.accessToken(), Map.of("activity.activeKcalSource", "device"));
        assertThat(day(user).get("activeKcal").get("value").intValue()).isEqualTo(400);

        api.patch("/api/v1/settings", user.accessToken(), Map.of("activity.activeKcalSource", "logged"));
        assertThat(day(user).get("activeKcal").get("value").intValue()).isEqualTo(900);
        assertThat(day(user).get("activeKcal").get("device").intValue()).isEqualTo(400);
    }

    // --- Helpers ---

    private String syncSteps(TestUser user, int steps, String key) {
        return entries.log(
                        user.id(),
                        new EntriesApi.LogRequest(List.of(activity(steps, null)), null),
                        new ChangeMeta(ChangeOrigin.SYNC, null, key, null, "Samsung Health", "Galaxy Watch"))
                .entries()
                .getFirst()
                .id()
                .toString();
    }

    private void logSteps(TestUser user, int steps) {
        api.post(
                "/api/v1/entries",
                user.accessToken(),
                Map.of(
                        "entries",
                        List.of(Map.of(
                                "kind",
                                "ACTIVITY",
                                "occurredOn",
                                DAY,
                                "description",
                                "Walk",
                                "activity",
                                Map.of("type", "steps", "steps", steps)))));
    }

    private static EntriesApi.EntryInput activity(Integer steps, BigDecimal kcal) {
        return new EntriesApi.EntryInput(
                EntryKind.ACTIVITY,
                LocalDate.parse(DAY),
                null,
                "Daily total",
                null,
                null,
                null,
                null,
                new EntriesApi.ActivityFields("steps", null, steps, null, kcal, null),
                null);
    }

    private JsonNode day(TestUser user) {
        return api.body(api.get("/api/v1/effective?from=" + DAY + "&to=" + DAY, user.accessToken()))
                .get(0);
    }

    private JsonNode steps(TestUser user) {
        return day(user).get("steps");
    }
}
