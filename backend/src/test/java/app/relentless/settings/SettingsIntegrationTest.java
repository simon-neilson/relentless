package app.relentless.settings;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** GET and PATCH /api/v1/settings (FR-SET-01, FR-SET-02). */
class SettingsIntegrationTest extends IntegrationTest {

    @Test
    void everySettingStartsAtItsDefault() {
        TestUser user = api.registerUser();

        JsonNode response = api.body(api.get("/api/v1/settings", user.accessToken()));

        assertThat(response.get("version").intValue()).isEqualTo(10);
        JsonNode cutoff = setting(response, "day.cutoffHour");
        assertThat(cutoff.get("value").intValue()).isEqualTo(3);
        assertThat(cutoff.get("defaultValue").intValue()).isEqualTo(3);
        assertThat(cutoff.get("overridden").booleanValue()).isFalse();
        assertThat(cutoff.get("type").stringValue()).isEqualTo("INTEGER");
        assertThat(setting(response, "bmr.startKcal").get("value").isNull()).isTrue();
    }

    @Test
    void patchOverridesAndNullResets() {
        TestUser user = api.registerUser();

        JsonNode changed = api.body(api.patch(
                "/api/v1/settings",
                user.accessToken(),
                Map.of("day.cutoffHour", 4, "trend.method", "rollingMean", "bmr.startKcal", 2200)));

        assertThat(setting(changed, "day.cutoffHour").get("value").intValue()).isEqualTo(4);
        assertThat(setting(changed, "day.cutoffHour").get("overridden").booleanValue())
                .isTrue();
        assertThat(setting(changed, "trend.method").get("value").stringValue()).isEqualTo("rollingMean");
        assertThat(setting(changed, "bmr.startKcal").get("value").intValue()).isEqualTo(2200);

        Map<String, Object> reset = new HashMap<>();
        reset.put("day.cutoffHour", null);
        reset.put("bmr.startKcal", null);
        JsonNode afterReset = api.body(api.patch("/api/v1/settings", user.accessToken(), reset));

        assertThat(setting(afterReset, "day.cutoffHour").get("value").intValue())
                .isEqualTo(3);
        assertThat(setting(afterReset, "day.cutoffHour").get("overridden").booleanValue())
                .isFalse();
        assertThat(setting(afterReset, "bmr.startKcal").get("value").isNull()).isTrue();
        assertThat(setting(afterReset, "trend.method").get("value").stringValue())
                .isEqualTo("rollingMean");
    }

    @Test
    void anInvalidChangeAppliesNothing() {
        TestUser user = api.registerUser();

        MvcTestResult result = api.patch(
                "/api/v1/settings",
                user.accessToken(),
                Map.of("undo.seconds", 20, "day.cutoffHour", 30, "no.such.setting", true, "voice.autoSend", "yes"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.body(result).get("errors").findValuesAsString("field"))
                .containsExactlyInAnyOrder("day.cutoffHour", "no.such.setting", "voice.autoSend");
        JsonNode settings = api.body(api.get("/api/v1/settings", user.accessToken()));
        assertThat(setting(settings, "undo.seconds").get("overridden").booleanValue())
                .isFalse();
    }

    @Test
    void remindersAreOnWithTimesAndNoLockScreenDetails() {
        TestUser user = api.registerUser();

        JsonNode defaults = api.body(api.get("/api/v1/settings", user.accessToken()));

        assertThat(setting(defaults, "reminders.morning.enabled").get("value").booleanValue())
                .isTrue();
        assertThat(setting(defaults, "reminders.morning.minuteOfDay")
                        .get("value")
                        .intValue())
                .isEqualTo(420);
        assertThat(setting(defaults, "reminders.evening.minuteOfDay")
                        .get("value")
                        .intValue())
                .isEqualTo(1230);
        assertThat(setting(defaults, "reminders.measurements.minuteOfDay")
                        .get("value")
                        .intValue())
                .isEqualTo(435);
        assertThat(setting(defaults, "reminders.unlogged.enabled").get("value").booleanValue())
                .isTrue();
        assertThat(setting(defaults, "reminders.lockScreenDetails").get("value").booleanValue())
                .isFalse();

        MvcTestResult tooLate =
                api.patch("/api/v1/settings", user.accessToken(), Map.of("reminders.evening.minuteOfDay", 1440));
        assertThat(tooLate).hasStatus(HttpStatus.BAD_REQUEST);

        JsonNode changed = api.body(api.patch(
                "/api/v1/settings",
                user.accessToken(),
                Map.of("reminders.morning.minuteOfDay", 390, "reminders.evening.enabled", false)));
        assertThat(setting(changed, "reminders.morning.minuteOfDay")
                        .get("value")
                        .intValue())
                .isEqualTo(390);
        assertThat(setting(changed, "reminders.evening.enabled").get("value").booleanValue())
                .isFalse();
    }

    private static JsonNode setting(JsonNode response, String key) {
        for (JsonNode setting : response.get("settings")) {
            if (setting.get("key").stringValue().equals(key)) {
                return setting;
            }
        }
        throw new AssertionError("No setting " + key);
    }
}
