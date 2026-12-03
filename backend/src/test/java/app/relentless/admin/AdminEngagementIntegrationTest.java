package app.relentless.admin;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import app.relentless.support.WaitingValues;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Who uses the app and how, across accounts (FR-ADM-05 to FR-ADM-08): active days, goal checks,
 * retention by week since joining, and days filled from saved changes before counting began.
 */
class AdminEngagementIntegrationTest extends IntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Australia/Sydney");
    private static final Pattern UUID_TEXT =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private TestUser admin;
    private TestUser member;
    private String memberKey;
    private LocalDate joined;

    @BeforeEach
    void anAdminAndAMemberWhoJoinedFiveWeeksAgo() {
        admin = api.registerUser();
        member = api.registerUser();
        ownerJdbc().queryForObject("select app.grant_admin(?)", String.class, admin.email());
        memberKey = "member-"
                + ownerJdbc()
                        .queryForObject("select member_no from app.app_user where id = ?", Long.class, member.id());

        LocalDate today = LocalDate.now(ZONE);
        joined = today.minusDays(35);
        ownerJdbc()
                .update(
                        "update app.app_user set created_at = ? where id = ?",
                        Timestamp.from(joined.atTime(9, 0).atZone(ZONE).toInstant()),
                        member.id());
        goal(member, joined);
        // Week 1, before use was counted: something saved, nothing counted.
        changeset(member, joined.plusDays(2));
        // Week 4 (days 21 to 27): saw their goals one day, logged the next.
        use(member, joined.plusDays(22), "goals", "android", true, 3);
        use(member, joined.plusDays(23), "log", "web", true, 5);
        // A background sync in week 5 doesn't make the day active.
        use(member, joined.plusDays(30), "device_data", "android", false, 9);
    }

    @AfterEach
    void revoke() {
        ownerJdbc().queryForObject("select app.revoke_admin(?)", String.class, admin.email());
    }

    @Test
    void peopleShowActiveDaysGoalChecksAndClientsByLabel() {
        JsonNode person = row(
                api.body(api.get("/api/v1/admin/people", admin.accessToken())).get("people"));

        assertThat(person.get("label").stringValue()).startsWith("Member ");
        assertThat(person.get("joinedOn").stringValue()).isEqualTo(joined.toString());
        assertThat(person.get("lastActiveDay").stringValue())
                .isEqualTo(joined.plusDays(23).toString());
        assertThat(person.get("activeDays28").asInt()).isEqualTo(2);
        assertThat(person.get("goalChecks28").asInt()).isEqualTo(1);
        assertThat(texts(person.get("clients"))).contains("android", "web");
        assertThat(person.get("aiPaused").asBoolean()).isFalse();
    }

    @Test
    void retentionIsWeekByWeekFromJoiningWithWeekFourCounted() {
        JsonNode rows = api.body(api.get("/api/v1/admin/retention", admin.accessToken()))
                .get("rows");
        JsonNode weeks = row(rows).get("weeks");

        assertThat(weeks).hasSize(6);
        assertThat(weeks.get(0).get("activeDays").asInt()).isEqualTo(1);
        assertThat(weeks.get(0).get("fromSavedChanges").asBoolean()).isTrue();
        assertThat(weeks.get(3).get("activeDays").asInt()).isEqualTo(2);
        assertThat(weeks.get(3).get("goalCheck").asBoolean()).isTrue();
        assertThat(weeks.get(4).get("activeDays").asInt()).isZero();

        JsonNode overview = api.body(api.get("/api/v1/admin/overview", admin.accessToken()));
        assertThat(overview.get("retention").get("eligible").asInt()).isPositive();
        assertThat(overview.get("retention").get("goalCheckWeek4").asInt()).isPositive();
        assertThat(overview.get("days")).hasSize(28);
    }

    @Test
    void engagementSaysWhichFunctionsWereUsedAndNothingThatSaysWho() {
        String period = "from=" + joined.plusDays(21) + "&to=" + joined.plusDays(27);
        JsonNode body = api.body(api.get("/api/v1/admin/engagement?" + period, admin.accessToken()));

        JsonNode goals = null;
        for (JsonNode f : body.get("functions")) {
            if (f.get("key").stringValue().equals("goals")) {
                goals = f;
            }
        }
        assertThat(goals).isNotNull();
        assertThat(goals.get("label").stringValue()).isEqualTo("Goals");
        assertThat(goals.get("requests").asLong()).isGreaterThanOrEqualTo(3);
        assertThat(goals.get("people").asInt()).isPositive();

        for (String path : List.of(
                "/api/v1/admin/overview",
                "/api/v1/admin/people",
                "/api/v1/admin/retention",
                "/api/v1/admin/engagement?" + period)) {
            String text = api.text(api.get(path, admin.accessToken()));
            assertThat(UUID_TEXT.matcher(text).find()).as(path + " has no ids").isFalse();
            assertThat(text).as(path).doesNotContain(member.email()).doesNotContain(admin.email());
        }
    }

    private JsonNode row(JsonNode rows) {
        for (JsonNode row : rows) {
            if (row.get("key").stringValue().equals(memberKey)) {
                return row;
            }
        }
        throw new AssertionError("No row for " + memberKey);
    }

    private static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.stringValue()));
        return out;
    }

    private static void use(TestUser user, LocalDate day, String function, String client, boolean active, int n) {
        ownerJdbc()
                .update(
                        "insert into app.usage_day (user_id, day, function, client, active, requests)"
                                + " values (?, ?, ?, ?, ?, ?)",
                        user.id(),
                        Date.valueOf(day),
                        function,
                        client,
                        active,
                        n);
    }

    private static void changeset(TestUser user, LocalDate day) {
        ownerJdbc()
                .update(
                        "insert into app.changeset (id, user_id, origin, description, created_at)"
                                + " values (?, ?, 'FORM', ?, ?)",
                        UUID.randomUUID(),
                        user.id(),
                        WaitingValues.of("Made-up change"),
                        Timestamp.from(day.atTime(12, 0).atZone(ZONE).toInstant()));
    }

    private static void goal(TestUser user, LocalDate since) {
        UUID section = UUID.randomUUID();
        Timestamp at = Timestamp.from(since.atTime(10, 0).atZone(ZONE).toInstant());
        ownerJdbc()
                .update(
                        "insert into app.context_section (id, user_id, type, title, created_at)"
                                + " values (?, ?, 'goals_and_phases', ?, ?)",
                        section,
                        user.id(),
                        WaitingValues.of("Goals"),
                        at);
        ownerJdbc()
                .update(
                        "insert into app.derived_target (id, user_id, section_id, name, metric, comparator,"
                                + " value, cadence, status, origin, source_version, version, created_at)"
                                + " values (?, ?, ?, ?, ?, 'AT_LEAST', ?, 'DAILY', 'CONFIRMED', 'USER', 1, 1, ?)",
                        UUID.randomUUID(),
                        user.id(),
                        section,
                        WaitingValues.of("A made-up goal"),
                        WaitingValues.of("steps"),
                        WaitingValues.of(1000),
                        at);
    }
}
