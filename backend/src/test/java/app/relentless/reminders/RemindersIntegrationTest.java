package app.relentless.reminders;

import static app.relentless.context.support.ContextFixtures.sectionId;
import static app.relentless.context.support.ContextFixtures.write;
import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiTool;
import app.relentless.ai.ToolCall;
import app.relentless.ai.ToolResult;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** Reminders of your own and quiet hours (FR-NOT-03, FR-NOT-04). Made-up names and times. */
class RemindersIntegrationTest extends IntegrationTest {

    @Autowired
    @Qualifier("addReminderAiTool")
    private AiTool addReminder;

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void remindersAreSavedChangedAndRemoved() {
        TestUser user = consentedUser(api);
        JsonNode empty = get(user);
        assertThat(empty.get("reminders")).isEmpty();
        assertThat(empty.get("quietHours")).isEmpty();
        assertThat(empty.get("maxCustom").intValue()).isEqualTo(8);

        MvcTestResult created = api.post(
                "/api/v1/reminders", user.accessToken(), reminder("Eye exercises", weekdays(), 1080, null, null));
        assertThat(created).hasStatus(HttpStatus.CREATED);
        JsonNode eyes = api.body(created);
        assertThat(eyes.get("name").stringValue()).isEqualTo("Eye exercises");
        assertThat(strings(eyes.get("days"))).containsExactly("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY");
        assertThat(eyes.get("minuteOfDay").intValue()).isEqualTo(1080);
        assertThat(eyes.get("tie").isNull()).isTrue();
        String id = eyes.get("id").stringValue();
        // Its name is encrypted with the person's key; when it's due isn't (SPEC FR-KEY-01).
        byte[] name =
                ownerJdbc().queryForObject("select name from app.custom_reminder where id = ?::uuid", byte[].class, id);
        assertThat(name[0]).isIn((byte) 1, (byte) 2);
        assertThat(new String(name, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("Eye");

        MvcTestResult changed = api.put(
                "/api/v1/reminders/" + id,
                user.accessToken(),
                reminder("Eye exercises", List.of("SATURDAY", "SUNDAY"), 600, null, null));
        assertThat(changed).hasStatusOk();
        assertThat(strings(api.body(changed).get("days"))).containsExactly("SATURDAY", "SUNDAY");

        api.post("/api/v1/reminders", user.accessToken(), reminder("Read", weekdays(), 1200, null, null));
        assertThat(get(user).get("reminders").findValuesAsString("name")).containsExactly("Eye exercises", "Read");

        assertThat(api.delete("/api/v1/reminders/" + id, user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(user).get("reminders").findValuesAsString("name")).containsExactly("Read");

        // Another person can't change it.
        TestUser other = consentedUser(api);
        String read = get(user).get("reminders").get(0).get("id").stringValue();
        assertThat(api.put(
                        "/api/v1/reminders/" + read,
                        other.accessToken(),
                        reminder("Mine now", weekdays(), 60, null, null)))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(other).get("reminders")).isEmpty();
    }

    @Test
    void thereAreAtMostEight() {
        TestUser user = consentedUser(api);
        for (int i = 0; i < 8; i++) {
            assertThat(api.post(
                            "/api/v1/reminders",
                            user.accessToken(),
                            reminder("Reminder " + i, weekdays(), 600 + i, null, null)))
                    .hasStatus(HttpStatus.CREATED);
        }
        assertThat(api.post("/api/v1/reminders", user.accessToken(), reminder("Ninth", weekdays(), 700, null, null)))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void aBadReminderIsRefused() {
        TestUser user = consentedUser(api);
        assertThat(api.post("/api/v1/reminders", user.accessToken(), reminder(" ", weekdays(), 600, null, null)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post("/api/v1/reminders", user.accessToken(), reminder("No days", List.of(), 600, null, null)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post("/api/v1/reminders", user.accessToken(), reminder("Late", weekdays(), 1440, null, null)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post(
                        "/api/v1/reminders",
                        user.accessToken(),
                        reminder(
                                "Ghost",
                                weekdays(),
                                600,
                                "HABIT",
                                UUID.randomUUID().toString())))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aHabitsReminderIsDoneOnceItsTicked() {
        TestUser user = consentedUser(api);
        write(api, user, "goals_phases", "Stretch every day. Eat 150 g protein.");
        UUID goals = sectionId(api, user, "goals_phases");
        String stretch = target(user, goals, "Stretch every day", "habit.stretch");
        String protein = target(user, goals, "Protein", "protein_g");
        String today = today();

        // Only a habit can be a habit's reminder.
        assertThat(api.post(
                        "/api/v1/reminders?date=" + today,
                        user.accessToken(),
                        reminder("Protein", weekdays(), 600, "HABIT", protein)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        MvcTestResult created = api.post(
                "/api/v1/reminders?date=" + today,
                user.accessToken(),
                reminder("Stretch", everyDay(), 420, "HABIT", stretch));
        assertThat(created).hasStatus(HttpStatus.CREATED);
        JsonNode reminder = api.body(created);
        assertThat(reminder.get("tieName").stringValue()).isEqualTo("Stretch every day");
        assertThat(reminder.get("doneOnDate").booleanValue()).isFalse();

        api.put("/api/v1/goals/" + stretch + "/ticks/" + today, user.accessToken(), Map.of());
        JsonNode after = get(user, today).get("reminders").get(0);
        assertThat(after.get("doneOnDate").booleanValue()).isTrue();
    }

    @Test
    void quietHoursAreReplacedAsAWhole() {
        TestUser user = consentedUser(api);
        MvcTestResult saved = api.put(
                "/api/v1/reminders/quiet-hours",
                user.accessToken(),
                Map.of(
                        "periods",
                        List.of(
                                Map.of("days", weekdays(), "startMinute", 540, "endMinute", 1020),
                                Map.of("days", everyDay(), "startMinute", 1320, "endMinute", 420))));
        assertThat(saved).hasStatusOk();
        JsonNode periods = api.body(saved).get("periods");
        assertThat(periods).hasSize(2);
        assertThat(periods.get(1).get("startMinute").intValue()).isEqualTo(1320);
        assertThat(periods.get(1).get("endMinute").intValue()).isEqualTo(420);

        api.put(
                "/api/v1/reminders/quiet-hours",
                user.accessToken(),
                Map.of("periods", List.of(Map.of("days", List.of("SUNDAY"), "startMinute", 0, "endMinute", 600))));
        JsonNode quiet = get(user).get("quietHours");
        assertThat(quiet).hasSize(1);
        assertThat(strings(quiet.get(0).get("days"))).containsExactly("SUNDAY");

        // It has to end at another time from when it starts.
        assertThat(api.put(
                        "/api/v1/reminders/quiet-hours",
                        user.accessToken(),
                        Map.of("periods", List.of(Map.of("days", weekdays(), "startMinute", 600, "endMinute", 600)))))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void askingForAReminderAddsItOnceConfirmed() {
        TestUser user = consentedUser(api);
        write(api, user, "goals_phases", "Do eye exercises every day.");
        target(user, sectionId(api, user, "goals_phases"), "Eye exercises", "habit.eye_exercises");
        Map<String, Object> input = new HashMap<>();
        input.put("name", "Eye exercises");
        input.put("days", weekdays());
        input.put("time", "18:00");
        input.put("tie", "habit");
        input.put("tieName", "eye exercises");

        ToolResult asked = run(user, input, false);
        assertThat(asked.error()).isFalse();
        assertThat(asked.pause().prompt())
                .isEqualTo("Add a reminder: Eye exercises, weekdays at 6:00 pm, opening Eye exercises?");
        assertThat(get(user).get("reminders")).isEmpty();

        ToolResult added = run(user, input, true);
        assertThat(added.error()).isFalse();
        JsonNode saved = get(user).get("reminders").get(0);
        assertThat(saved.get("minuteOfDay").intValue()).isEqualTo(1080);
        assertThat(saved.get("tie").stringValue()).isEqualTo("HABIT");
        assertThat(saved.get("tieName").stringValue()).isEqualTo("Eye exercises");
    }

    @Test
    void daysReadAsPeopleSayThem() {
        assertThat(RemindersAiTools.when(EnumSet.allOf(DayOfWeek.class))).isEqualTo("every day");
        assertThat(RemindersAiTools.when(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)))
                .isEqualTo("weekdays");
        assertThat(RemindersAiTools.when(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)))
                .isEqualTo("Mon, Wed and Fri");
        assertThat(RemindersAiTools.when(EnumSet.of(DayOfWeek.TUESDAY))).isEqualTo("Tuesdays");
    }

    private ToolResult run(TestUser user, Map<String, Object> input, boolean confirmed) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(user.id());
            return addReminder.run(new ToolCall(
                    user.id(),
                    UUID.randomUUID(),
                    "assistant",
                    "toolu_test",
                    json.valueToTree(input),
                    LocalDate.now(ZoneId.of(TestApi.TIMEZONE)),
                    ZoneId.of(TestApi.TIMEZONE),
                    null,
                    confirmed));
        });
    }

    private JsonNode get(TestUser user) {
        return get(user, today());
    }

    private JsonNode get(TestUser user, String date) {
        MvcTestResult result = api.get("/api/v1/reminders?date=" + date, user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private String target(TestUser user, UUID sectionId, String name, String metric) {
        MvcTestResult result = api.post(
                "/api/v1/context/sections/" + sectionId + "/targets",
                user.accessToken(),
                Map.of(
                        "name",
                        name,
                        "metric",
                        metric,
                        "comparator",
                        "AT_LEAST",
                        "value",
                        1,
                        "unit",
                        "days",
                        "cadence",
                        "DAILY"));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("id").stringValue();
    }

    private static Map<String, Object> reminder(String name, List<String> days, int minute, String tie, String tieId) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("days", days);
        body.put("minuteOfDay", minute);
        body.put("tie", tie);
        body.put("tieId", tieId);
        return body;
    }

    private static List<String> weekdays() {
        return List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY");
    }

    private static List<String> everyDay() {
        return List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY");
    }

    private static List<String> strings(JsonNode array) {
        return array.valueStream().map(JsonNode::stringValue).toList();
    }

    private static String today() {
        // The log day, as the server works it out: before the day's cut-off hour it's still yesterday.
        return app.relentless.engine.DayRules.today(java.time.Instant.now(), ZoneId.of(TestApi.TIMEZONE), 3)
                .toString();
    }
}
