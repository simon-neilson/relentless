package app.relentless.sessions;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Energy and counting follow the category and type (FR-TRN-41): a session whose type burns no
 * energy adds nothing to the day's burn, one that isn't exercise is in Other activities, and
 * turning a switch works the day out again. Made-up names and figures.
 */
class SessionEnergyIntegrationTest extends IntegrationTest {

    // Well in the past, so the day has closed on its own.
    private static final LocalDate D1 = LocalDate.of(2026, 3, 2);

    private static final String WINDOW = "&window=range:" + D1 + ".." + D1 + "&aggregation=sum";

    @Test
    void aSessionThatBurnsNoEnergyLeavesTheBurnAndWorkoutsAloneAndCountsInItsOwnType() {
        TestUser user = Consents.consentedUser(api);
        api.get("/api/v1/session-categories", user.accessToken());
        UUID still = category(user, "glimmering", "Glimmering", false, false);
        type(user, still, "twinkle", "Twinkle", "twinkling");
        UUID moving = category(user, "shimmering", "Shimmering", true, false);
        type(user, moving, "glint", "Glint", "glinting");
        String existing = SessionCatalog.starter().existing();
        String existingWord = SessionCatalog.starter().types().stream()
                .filter(t -> t.key().equals(existing))
                .findFirst()
                .orElseThrow()
                .aliases()
                .getFirst();

        log(user, existingWord, 60, 300);
        log(user, "twinkling", 25, 150);
        log(user, "glinting", 20, 80);

        // The no-energy session's 150 kcal don't count; the other two's do.
        assertThat(stat(user, "activity.activeKcal")).isEqualTo(380);
        assertThat(stat(user, "energy.workouts")).isEqualTo(300);
        // Burning but not exercise: in Other activities, not a workout.
        assertThat(stat(user, "energy.other")).isEqualTo(80);
        assertThat(stat(user, "workouts.count")).isEqualTo(1);
        assertThat(stat(user, "gym.days")).isEqualTo(1);
        assertThat(stat(user, "activity.activeMinutes")).isEqualTo(60);
        // It still counts in its own category and type.
        assertThat(stat(user, "sessions.glimmering.twinkle.count")).isEqualTo(1);
        assertThat(stat(user, "sessions.glimmering.minutes")).isEqualTo(25);
        assertThat(stat(user, "sessions.shimmering.glint.count")).isEqualTo(1);

        // The day shows it with its category and no calories, in the neutral class.
        JsonNode twinkle = entry(user, "twinkling");
        assertThat(twinkle.get("activeKcal").isNull()).isTrue();
        assertThat(twinkle.get("session").get("category").stringValue()).isEqualTo("glimmering");
        assertThat(twinkle.get("session").get("type").stringValue()).isEqualTo("twinkle");
        assertThat(twinkle.get("session").get("burnsEnergy").booleanValue()).isFalse();
        assertThat(entry(user, existingWord).get("session").get("type").stringValue())
                .isEqualTo(existing);
        assertThat(entry(user, existingWord).get("session").get("burnsEnergy").booleanValue())
                .isTrue();
        JsonNode day = api.body(api.get("/api/v1/days/" + D1, user.accessToken()));
        assertThat(day.get("totals").get("activeKcal").intValue()).isEqualTo(380);

        // Turning its burn on, and the other's exercise on, works the day out again.
        ownerJdbc().update("update app.session_category set burns_energy = true where id = ?", still);
        ownerJdbc().update("update app.session_category set exercise = true where id = ?", moving);
        assertThat(stat(user, "activity.activeKcal")).isEqualTo(530);
        assertThat(stat(user, "energy.workouts")).isEqualTo(380);
        assertThat(stat(user, "energy.other")).isEqualTo(150);
        // Exercise now, so its minutes are active minutes, but it still counts only in its own category.
        assertThat(stat(user, "workouts.count")).isEqualTo(1);
        assertThat(stat(user, "gym.days")).isEqualTo(1);
        assertThat(stat(user, "activity.activeMinutes")).isEqualTo(80);
        assertThat(entry(user, "twinkling").get("activeKcal").intValue()).isEqualTo(150);
    }

    private void log(TestUser user, String word, int minutes, int kcal) {
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "ACTIVITY",
                                        "occurredOn",
                                        D1.toString(),
                                        "description",
                                        "A session",
                                        "activity",
                                        Map.of("type", word, "durationMin", minutes, "activeKcal", kcal))))))
                .hasStatus(HttpStatus.CREATED);
    }

    private JsonNode entry(TestUser user, String word) {
        JsonNode entries = api.body(api.get("/api/v1/entries?from=" + D1 + "&to=" + D1, user.accessToken()))
                .get("entries");
        for (JsonNode e : entries) {
            if (word.equals(e.get("activity").get("type").stringValue())) {
                return e.get("activity");
            }
        }
        throw new AssertionError("No " + word + " entry");
    }

    private double stat(TestUser user, String metric) {
        JsonNode value = api.body(api.get("/api/v1/stats?metric=" + metric + WINDOW, user.accessToken()))
                .get("value");
        return value.isNull() ? 0 : value.doubleValue();
    }

    private static UUID category(TestUser user, String key, String name, boolean burns, boolean exercise) {
        UUID id = UUID.randomUUID();
        ownerJdbc().update("""
                insert into app.session_category (id, user_id, key, name, burns_energy, exercise)
                values (?, ?, ?, decode('00', 'hex') || convert_to(?, 'UTF8'), ?, ?)
                """, id, user.id(), key, name, burns, exercise);
        return id;
    }

    private static void type(TestUser user, UUID category, String key, String name, String word) {
        ownerJdbc().update("""
                insert into app.session_type (id, user_id, category_id, key, name, aliases)
                values (?, ?, ?, ?, decode('00', 'hex') || convert_to(?, 'UTF8'), decode('00', 'hex') || convert_to(?, 'UTF8'))
                """, UUID.randomUUID(), user.id(), category, key, name, "[\"" + word + "\"]");
    }
}
