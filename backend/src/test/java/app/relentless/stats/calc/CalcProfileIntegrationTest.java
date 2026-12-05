package app.relentless.stats.calc;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.stats.FakeEntries;
import app.relentless.stats.FakeEntriesConfig;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Advanced → Calculations: settings, preview and parameter sets (FR-ENG-01, FR-ENG-02, FR-ENG-04). */
@Import(FakeEntriesConfig.class)
class CalcProfileIntegrationTest extends IntegrationTest {

    @Autowired
    private FakeEntries entries;

    @Test
    void everyEngineSettingIsListedWithItsDescription() {
        TestUser user = api.registerUser();

        JsonNode response = get(user, "/api/v1/calc-profiles");

        assertThat(response.get("settings")).hasSize(28);
        for (JsonNode setting : response.get("settings")) {
            assertThat(setting.get("description").stringValue())
                    .as(setting.get("key").stringValue())
                    .isNotBlank();
        }
        assertThat(response.get("current").get("hash").stringValue())
                .isEqualTo(response.get("defaults").get("hash").stringValue());
        assertThat(response.get("defaults").get("active").booleanValue()).isTrue();
        assertThat(response.get("history")).isEmpty();
    }

    @Test
    void everySetInEffectIsRecordedAndCanBeBroughtBack() {
        TestUser user = api.registerUser();
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.windowDays", 28));
        String first =
                get(user, "/api/v1/calc-profiles").get("current").get("hash").stringValue();

        JsonNode saved = api.body(api.post(
                "/api/v1/calc-profiles",
                user.accessToken(),
                Map.of("changes", Map.of("bmr.smoothingBeta", 0.3), "label", "Faster")));
        assertThat(saved.get("label").stringValue()).isEqualTo("Faster");
        assertThat(saved.get("active").booleanValue()).isTrue();
        assertThat(saved.get("params").get("bmr.smoothingBeta").doubleValue()).isEqualTo(0.3);
        assertThat(saved.get("params").get("bmr.windowDays").intValue()).isEqualTo(28);

        JsonNode history = get(user, "/api/v1/calc-profiles").get("history");
        assertThat(history).hasSize(2);
        assertThat(history.get(0).get("label").stringValue()).isEqualTo("Faster");
        JsonNode earlier = history.get(1);
        assertThat(earlier.get("hash").stringValue()).isEqualTo(first);

        JsonNode applied = api.body(api.post(
                "/api/v1/calc-profiles/" + earlier.get("id").stringValue() + "/apply", user.accessToken(), Map.of()));
        assertThat(applied.get("hash").stringValue()).isEqualTo(first);
        JsonNode beta = setting(user, "bmr.smoothingBeta");
        assertThat(beta.get("overridden").booleanValue()).isFalse();
        assertThat(setting(user, "bmr.windowDays").get("value").intValue()).isEqualTo(28);
        // Results name the set they used.
        assertThat(get(user, "/api/v1/stats/days/2026-08-08").get("paramsHash").stringValue())
                .isEqualTo(first);
    }

    @Test
    void thePreviewShowsOldAndNewSideBySideWithoutSaving() {
        TestUser user = api.registerUser();
        entries.loadSheetFixture(user.id());
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.startKcal", 2200));

        // Letting days that say something far from the figure count in full drags the estimate down:
        // the fixture's last weeks are sparsely logged.
        JsonNode preview = api.body(api.post(
                "/api/v1/calc-profiles/preview",
                user.accessToken(),
                Map.of("changes", Map.of("bmr.holdToBand", false), "window", "range:2026-06-01..2026-08-08")));

        JsonNode current = preview.get("current");
        JsonNode proposed = preview.get("proposed");
        assertThat(current.get("days")).hasSize(proposed.get("days").size());
        assertThat(proposed.get("paramsHash").stringValue())
                .isNotEqualTo(current.get("paramsHash").stringValue());
        assertThat(proposed.get("params").get("bmr.holdToBand").booleanValue()).isFalse();
        double oldBmr = current.get("summary").get("bmr").doubleValue();
        double newBmr = proposed.get("summary").get("bmr").doubleValue();
        assertThat(newBmr).isLessThan(oldBmr - 100);
        assertThat(setting(user, "bmr.holdToBand").get("overridden").booleanValue())
                .isFalse();
        assertThat(get(user, "/api/v1/calc-profiles").get("history")).hasSize(1); // only the startKcal change
    }

    @Test
    void aFigurePreviewRedoesItsWorkingAndSaysWhatMoves() {
        TestUser user = api.registerUser();
        entries.loadSheetFixture(user.id());
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.startKcal", 2200, "bmr.windowDays", 7));

        JsonNode preview = api.body(api.post(
                "/api/v1/calc-profiles/preview",
                user.accessToken(),
                Map.of(
                        "changes", Map.of("bmr.windowDays", 21),
                        "window", "range:2026-07-12..2026-08-08",
                        "figure", "bmr.estimate",
                        "date", "2026-08-08")));

        JsonNode figure = preview.get("figure");
        assertThat(figure.get("figure").stringValue()).isEqualTo("bmr.estimate");
        assertThat(figure.get("date").stringValue()).isEqualTo("2026-08-08");
        assertThat(figure.get("workingNow").get("value").doubleValue())
                .isCloseTo(figure.get("now").doubleValue(), org.assertj.core.data.Offset.offset(1.0));
        assertThat(figure.get("workingProposed").get("value").doubleValue())
                .isCloseTo(figure.get("proposed").doubleValue(), org.assertj.core.data.Offset.offset(1.0));
        // Each sheet is the whole answer for its own setting: the figure, why, and what to do.
        assertThat(figure.get("workingProposed").get("bmr").get("why")).hasSize(2);
        assertThat(figure.get("workingProposed").get("bmr").get("next").stringValue())
                .isNotBlank();
        // The preview skips the look-back reruns.
        assertThat(figure.get("workingNow").get("bmr").get("lookBack")).isEmpty();
        assertThat(figure.get("days")).isNotEmpty().hasSizeLessThanOrEqualTo(28);
        assertThat(figure.get("moves").findValuesAsString("key"))
                .containsExactly("average", "swing", "flagged", "balance", "onBudget");
        assertThat(setting(user, "bmr.windowDays").get("value").intValue()).isEqualTo(7);
        // Without a figure, none comes back.
        JsonNode plain = api.body(api.post(
                "/api/v1/calc-profiles/preview", user.accessToken(), Map.of("changes", Map.of("bmr.windowDays", 21))));
        assertThat(plain.get("figure").isNull()).isTrue();
    }

    @Test
    void aNullInThePreviewTriesTheDefault() {
        TestUser user = api.registerUser();
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.windowDays", 14));
        Map<String, Object> changes = new HashMap<>();
        changes.put("bmr.windowDays", null);

        JsonNode preview =
                api.body(api.post("/api/v1/calc-profiles/preview", user.accessToken(), Map.of("changes", changes)));

        assertThat(preview.get("proposed").get("params").get("bmr.windowDays").intValue())
                .isEqualTo(28);
    }

    @Test
    void invalidSettingsAreRefusedAndNameEachOne() {
        TestUser user = api.registerUser();

        var result = api.post(
                "/api/v1/calc-profiles",
                user.accessToken(),
                Map.of("changes", Map.of("voice.pauseMs", 500, "bmr.windowDays", 2, "trend.method", "median")));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.body(result).get("errors").findValuesAsString("field"))
                .containsExactlyInAnyOrder("voice.pauseMs", "bmr.windowDays", "trend.method");
        assertThat(api.post(
                        "/api/v1/calc-profiles/preview",
                        user.accessToken(),
                        Map.of("changes", Map.of("bmr.bandLow", 5))))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void anotherUsersSetCantBeApplied() {
        TestUser owner = api.registerUser();
        api.patch("/api/v1/settings", owner.accessToken(), Map.of("bmr.windowDays", 28));
        String id = get(owner, "/api/v1/calc-profiles")
                .get("history")
                .get(0)
                .get("id")
                .stringValue();
        TestUser other = api.registerUser();

        assertThat(api.post("/api/v1/calc-profiles/" + id + "/apply", other.accessToken(), Map.of()))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    private JsonNode setting(TestUser user, String key) {
        for (JsonNode setting : get(user, "/api/v1/settings").get("settings")) {
            if (setting.get("key").stringValue().equals(key)) {
                return setting;
            }
        }
        throw new AssertionError(key);
    }

    private JsonNode get(TestUser user, String path) {
        return api.body(api.get(path, user.accessToken()));
    }
}
