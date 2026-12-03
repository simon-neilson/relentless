package app.relentless.stats.working;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiTestConfig;
import app.relentless.ai.RecordedClaude;
import app.relentless.stats.FakeEntries;
import app.relentless.stats.FakeEntriesConfig;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Coach suggestions on a Show the working sheet (FR-TRD-10). */
@Import({AiTestConfig.class, FakeEntriesConfig.class})
class WorkingSuggestionsIntegrationTest extends IntegrationTest {

    private static final String SUGGESTIONS = "/api/v1/stats/working/suggestions?figure=bmr.estimate&date=2026-08-08";

    @Autowired
    private RecordedClaude claude;

    @Autowired
    private AiTestConfig.StubBudget budget;

    @Autowired
    private FakeEntries entries;

    @AfterEach
    void reset() {
        claude.reset();
        budget.paused.clear();
    }

    @Test
    void onlyAllowedChangesAreShownEachWithWhatItDoesAndTheyreKept() {
        TestUser user = user("windowed");
        claude.enqueue("working/suggestions");

        JsonNode first = get(user, SUGGESTIONS);

        assertThat(first.get("status").stringValue()).isEqualTo("READY");
        JsonNode suggestions = first.get("suggestions");
        // Out of range, not a setting the figure uses, and no change are all dropped.
        assertThat(suggestions.findValuesAsString("key")).containsExactly("bmr.windowDays", "bmr.smoothingBeta");
        JsonNode lookBack = suggestions.get(0);
        assertThat(lookBack.get("name").stringValue()).isEqualTo("Days it looks back");
        assertThat(lookBack.get("value").intValue()).isEqualTo(21);
        assertThat(lookBack.get("current").intValue()).isEqualTo(7);
        assertThat(lookBack.get("figureWith").isNumber()).isTrue();
        assertThat(first.get("notes")).hasSize(1);
        // The prompt has the card, the ranges and the working; the task's own settings are used.
        String sent = claude.requests().get(0).messages().get(0).content().toString();
        assertThat(sent)
                .contains("<calculation_card", "Can't tell:", "bmr.windowDays (Days it looks back): now 7")
                // The card and the settings are the chosen method's own.
                .contains("worked out by the earlier method", "bmr.smoothingBeta (How fast it moves each day)")
                .doesNotContain("bmr.weighInSwingPct");
        assertThat(claude.requests().get(0).model().asString()).isEqualTo("claude-opus-5-5");
        // Nothing has changed, so opening the card again doesn't write them again.
        assertThat(get(user, SUGGESTIONS).get("suggestions")).hasSize(2);
        assertThat(claude.requests()).hasSize(1);
        // Nothing was applied.
        assertThat(setting(user, "bmr.windowDays")).isEqualTo(7);
    }

    @Test
    void aSettingTheMethodInUseDoesntReadIsNeverSuggested() {
        TestUser user = user("evidence");
        claude.enqueue("working/suggestions");

        JsonNode first = get(user, SUGGESTIONS);

        // The default method works out how far the figure moves from the data itself, so how fast it
        // moves each day isn't its to change: that suggestion is dropped with the rest.
        assertThat(first.get("suggestions").findValuesAsString("key")).containsExactly("bmr.windowDays");
        String sent = claude.requests().get(0).messages().get(0).content().toString();
        assertThat(sent)
                .contains("how your weight changed between your weigh-ins")
                .contains("Your smoothed weight, a slow average that can sit behind your weigh-ins")
                .contains("bmr.weighInSwingPct (How much a weigh-in swings from day to day)")
                .doesNotContain("bmr.smoothingBeta", "bmr.minCoverage", "bmr.weightReconstructed");
    }

    @Test
    void notNowHidesASuggestionUntilTheSettingsChange() {
        TestUser user = user("windowed");
        claude.enqueue("working/suggestions");
        get(user, SUGGESTIONS);

        assertThat(api.post(
                        "/api/v1/stats/working/suggestions/dismiss",
                        user.accessToken(),
                        Map.of("figure", "bmr.estimate", "key", "bmr.windowDays", "value", 21)))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(user, SUGGESTIONS).get("suggestions").findValuesAsString("key"))
                .containsExactly("bmr.smoothingBeta");

        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.kcalPerKg", 7500));
        claude.enqueue("working/nothing_to_suggest");
        JsonNode again = get(user, SUGGESTIONS);
        assertThat(again.get("suggestions")).isEmpty();
        assertThat(again.get("settingsLookRight").stringValue()).contains("look right");
        assertThat(claude.requests()).hasSize(2);
    }

    @Test
    void withoutConsentOrBudgetNothingIsWritten() {
        TestUser noConsent = api.registerUser();
        assertThat(get(noConsent, SUGGESTIONS).get("status").stringValue()).isEqualTo("OFF");

        TestUser paused = user("evidence");
        budget.paused.add(paused.id());
        assertThat(get(paused, SUGGESTIONS).get("status").stringValue()).isEqualTo("PAUSED");

        TestUser off = user("evidence");
        api.patch("/api/v1/ai/tasks/working_suggest", off.accessToken(), Map.of("enabled", false));
        assertThat(get(off, SUGGESTIONS).get("status").stringValue()).isEqualTo("OFF");
        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void anAggregateHasNoSuggestions() {
        TestUser user = user("evidence");
        assertThat(api.get("/api/v1/stats/working/suggestions?figure=aggregate", user.accessToken()))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    /** A user with the sheet-shaped fixture, on one resting burn method: each has its own card and settings. */
    private TestUser user(String method) {
        TestUser user = Consents.consentedUser(api);
        entries.loadSheetFixture(user.id());
        api.patch(
                "/api/v1/settings",
                user.accessToken(),
                Map.of("bmr.startKcal", 2200, "bmr.windowDays", 7, "bmr.method", method));
        return user;
    }

    private int setting(TestUser user, String key) {
        for (JsonNode s : get(user, "/api/v1/settings").get("settings")) {
            if (s.get("key").stringValue().equals(key)) {
                return s.get("value").intValue();
            }
        }
        throw new AssertionError("No setting " + key);
    }

    private JsonNode get(TestUser user, String path) {
        return api.body(api.get(path, user.accessToken()));
    }
}
