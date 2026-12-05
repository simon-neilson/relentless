package app.relentless.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * The admin console's lock and what it may show (SPEC §4.22: FR-ADM-01 to FR-ADM-03, FR-ADM-09,
 * FR-ADM-11, FR-ADM-12).
 */
class AdminIntegrationTest extends IntegrationTest {

    /** A period no other test writes to, so the figures are only this test's calls. */
    private static final String PERIOD = "from=2019-03-01&to=2019-03-28";

    private static final Pattern UUID_TEXT =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    /**
     * Every property an admin answer may carry (FR-ADM-02). Counts, tokens, durations, costs, dates
     * and labels only: adding a field means adding it here, on purpose.
     */
    private static final Set<String> ALLOWED_FIELDS = Set.of(
            "admin",
            "from",
            "to",
            "by",
            "then",
            "total",
            "people",
            "costPerPersonMonthAud",
            "groups",
            "key",
            "label",
            "figures",
            "calls",
            "inputTokens",
            "outputTokens",
            "cacheReadTokens",
            "cacheWriteTokens",
            "costAud",
            "costPerCallAud",
            "meanLatencyMs",
            "p95LatencyMs",
            "escalated",
            "refused",
            "estimatesReused",
            // Overview (FR-ADM-06).
            "activeInPeriod",
            "activeToday",
            "active7",
            "active28",
            "stickinessPercent",
            "retention",
            "eligible",
            "activeWeek4",
            "goalCheckWeek4",
            "ai",
            // The demo accounts' AI, apart (FR-ADM-14).
            "demo",
            "monthToDateAud",
            "projectedMonthAud",
            "costPerActivePersonMonthAud",
            "highestPersonMonthAud",
            "ceilingAud",
            "days",
            "day",
            "activePeople",
            "aiCostAud",
            // People (FR-ADM-07).
            "joinedOn",
            "lastActiveDay",
            "activeDays7",
            "activeDays28",
            "weeksActive",
            "goalChecks28",
            "clients",
            "aiMonthAud",
            "budgetAud",
            "aiPaused",
            // Their own AI: the provider's label and call counts, never a key, address or model (FR-OWN-09).
            "ownAi",
            // Engagement and retention (FR-ADM-08).
            "functions",
            "requests",
            "activeDaySharePercent",
            "previousRequests",
            "rows",
            "weeks",
            "week",
            "activeDays",
            "goalCheck",
            "fromSavedChanges",
            // The headline: goal checks on 3 or more days in week 4 (FR-ADM-18).
            "goalCheck3Week4",
            "goalCheckDays",
            // Problems, stripped of health data before they're kept (FR-ADM-15).
            "problems",
            "kind",
            "client",
            "build",
            "screen",
            "detail",
            "stack",
            "count",
            "firstAt",
            "lastAt",
            // Something's off notes (FR-ADM-16): the one place the console shows words, which the person
            // chose to send to the owner.
            "notes",
            "at",
            "words",
            // A note's screenshot, which the person saw and chose to send, is asked for by a random
            // reference that isn't the note's or the person's id (FR-ADM-16, D67).
            "screenshotRef",
            // Whether a report may be actioned without the owner's yes (FR-ADM-19): a flag, not who.
            "actionable",
            // First run (FR-ADM-17): durations and counts.
            "steps",
            "reached",
            "of",
            "medianMinutes",
            "beforeRecording",
            "consentMinutes",
            "deviceMinutes",
            "goalSetMinutes",
            "goalSeenMinutes",
            "loggedMinutes",
            "returnedDays",
            // App versions (FR-ADM-20): build numbers and when, never a person's.
            "apps",
            "platform",
            "latest",
            "floorBuild",
            "setBuild",
            "setAt",
            "minimumBuild");

    private final List<String> granted = new ArrayList<>();

    @AfterEach
    void revokeEveryGrant() {
        granted.forEach(email -> ownerJdbc().queryForObject("select app.revoke_admin(?)", String.class, email));
        granted.clear();
    }

    @Test
    void withoutTheRoleEveryAdminRouteIsNotThere() {
        TestUser user = api.registerUser();

        assertThat(api.body(api.get("/api/v1/me/access", user.accessToken()))
                        .get("admin")
                        .asBoolean())
                .isFalse();
        for (String route : adminGetPaths(user)) {
            String path = route.replace("{ref}", "any-ref");
            assertThat(api.get(path, user.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(api.get(path, null)).hasStatus(HttpStatus.UNAUTHORIZED);
        }
    }

    @Test
    void theOperatorGivesTheRoleAndTakingItAwayWorksAtOnce() {
        TestUser admin = api.registerUser();

        grant(admin);
        assertThat(api.body(api.get("/api/v1/me/access", admin.accessToken()))
                        .get("admin")
                        .asBoolean())
                .isTrue();
        assertThat(api.get("/api/v1/admin/ai", admin.accessToken())).hasStatus(HttpStatus.OK);

        // The same, unexpired access token is refused the moment the role goes.
        revoke(admin);
        assertThat(api.get("/api/v1/admin/ai", admin.accessToken())).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(ownerJdbc()
                        .queryForList(
                                "select action from app.audit_event where user_id = ? and actor = 'ADMIN' order by at",
                                String.class,
                                admin.id()))
                .containsSubsequence("ADMIN_GRANTED", "ADMIN_VIEWED", "ADMIN_REVOKED");
    }

    @Test
    void theDatabaseRefusesANonAdminEvenWithoutTheApisCheck() throws SQLException {
        TestUser user = api.registerUser();

        try (Connection app = DriverManager.getConnection(jdbcUrl(), "relentless_app", "relentless_app")) {
            app.setAutoCommit(false);
            try (PreparedStatement bind = app.prepareStatement("select set_config('app.user_id', ?, true)")) {
                bind.setString(1, user.id().toString());
                bind.execute();
            }
            try (Statement query = app.createStatement()) {
                assertThatThrownBy(() ->
                                query.executeQuery("select * from app.admin_ai_calls(now() - interval '1 day', now())"))
                        .isInstanceOf(SQLException.class)
                        .hasMessageContaining("Not an admin");
            }
            app.rollback();
        }
        try (Connection app = DriverManager.getConnection(jdbcUrl(), "relentless_app", "relentless_app");
                Statement query = app.createStatement()) {
            assertThatThrownBy(() -> query.executeQuery("select app.grant_admin('anyone@example.com')"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("permission denied");
        }
    }

    @Test
    void aiUseIsGroupedAndSplitByLabelWithNothingThatSaysWho() {
        TestUser admin = api.registerUser();
        TestUser member = api.registerUser();
        grant(admin);
        long memberNo =
                ownerJdbc().queryForObject("select member_no from app.app_user where id = ?", Long.class, member.id());

        call(admin, "assistant", "claude-haiku-5-5", "0.010000", 400, false, null, "2019-03-02T01:00:00Z");
        call(admin, "nutritionist", "claude-opus-5-5", "0.100000", 2000, false, null, "2019-03-02T02:00:00Z");
        call(member, "assistant", "claude-haiku-5-5", "0.020000", 600, true, null, "2019-03-10T03:00:00Z");
        call(member, "assistant", "claude-sonnet-5-5", "0.030000", 900, false, "refusal", "2019-03-10T04:00:00Z");
        // On the member's own AI: counted apart, never in the costs (FR-OWN-09).
        call(member, "assistant", "own:made-up/made-up-large", "0", 700, false, null, "2019-03-10T05:00:00Z");
        // Outside the period: the day after it ends, in the admin's timezone (Sydney, UTC+11).
        call(member, "ask", "claude-opus-5-5", "5.000000", 100, false, null, "2019-03-28T13:30:00Z");

        JsonNode body = api.body(api.get("/api/v1/admin/ai?" + PERIOD + "&by=agent&then=person", admin.accessToken()));

        assertThat(body.get("total").get("calls").asLong()).isEqualTo(4);
        assertThat(body.get("total").get("costAud").decimalValue()).isEqualByComparingTo("0.16");
        assertThat(body.get("total").get("escalated").asLong()).isEqualTo(1);
        assertThat(body.get("total").get("refused").asLong()).isEqualTo(1);
        assertThat(body.get("total").get("p95LatencyMs").asLong()).isEqualTo(2000);
        assertThat(body.get("people").asInt()).isEqualTo(2);

        JsonNode groups = body.get("groups");
        assertThat(groups.get(0).get("key").stringValue()).isEqualTo("nutritionist");
        JsonNode assistant = groups.get(1);
        assertThat(assistant.get("key").stringValue()).isEqualTo("assistant");
        assertThat(assistant.get("figures").get("calls").asLong()).isEqualTo(3);
        List<String> labels = new ArrayList<>();
        assistant.get("groups").forEach(g -> labels.add(g.get("label").stringValue()));
        assertThat(labels).containsExactly("Member " + memberNo, "You");

        JsonNode byFunction = api.body(api.get("/api/v1/admin/ai?" + PERIOD + "&by=function", admin.accessToken()));
        assertThat(byFunction.get("groups")).hasSize(1);
        assertThat(byFunction.get("groups").get(0).get("label").stringValue()).isEqualTo("Log");
        assertThat(byFunction.get("groups").get(0).get("figures").get("calls").asLong())
                .isEqualTo(4);

        JsonNode own = body.get("ownAi");
        assertThat(own).hasSize(1);
        assertThat(own.get(0).get("key").stringValue()).isEqualTo("made-up");
        assertThat(own.get(0).get("people").asInt()).isEqualTo(1);
        assertThat(own.get(0).get("calls").asLong()).isEqualTo(1);
        assertThat(own.get(0).get("inputTokens").asLong()).isEqualTo(100);

        String text = body.toString();
        assertThat(text).doesNotContain("made-up-large");
        assertThat(UUID_TEXT.matcher(text).find()).as("no ids").isFalse();
        assertThat(text).doesNotContain(admin.email()).doesNotContain(member.email());
        assertThat(fieldNames(body)).isSubsetOf(ALLOWED_FIELDS);
    }

    @Test
    void everyAdminSchemaHoldsOnlyAllowedFields() {
        TestUser user = api.registerUser();
        JsonNode schemas = api.body(api.get("/v3/api-docs", user.accessToken()))
                .get("components")
                .get("schemas");
        Set<String> fields = new TreeSet<>();
        for (String name : schemas.propertyNames()) {
            // Demo profiles hold made-up people only (FR-ADM-14), so their names aren't a person's.
            if (name.startsWith("Admin") && !name.startsWith("AdminDemo")) {
                JsonNode properties = schemas.get(name).get("properties");
                if (properties != null) {
                    fields.addAll(properties.propertyNames());
                }
            }
        }
        assertThat(fields).isNotEmpty().isSubsetOf(ALLOWED_FIELDS);
    }

    private List<String> adminGetPaths(TestUser user) {
        JsonNode paths = api.body(api.get("/v3/api-docs", user.accessToken())).get("paths");
        List<String> admin = new ArrayList<>();
        for (String path : paths.propertyNames()) {
            if (path.startsWith("/api/v1/admin/demo-profiles/") || path.startsWith("/api/v1/admin/app-versions/")) {
                // The console changes only demo profiles (FR-ADM-14) and apps' minimum builds (FR-ADM-20).
                continue;
            }
            if (path.startsWith("/api/v1/admin")) {
                assertThat(paths.get(path).has("get"))
                        .as(path + " is read-only")
                        .isTrue();
                assertThat(paths.get(path).propertyNames())
                        .as(path + " is read-only")
                        .containsOnly("get");
                admin.add(path);
            }
        }
        assertThat(admin).isNotEmpty();
        return admin;
    }

    private void grant(TestUser user) {
        ownerJdbc().queryForObject("select app.grant_admin(?)", String.class, user.email());
        granted.add(user.email());
    }

    private void revoke(TestUser user) {
        ownerJdbc().queryForObject("select app.revoke_admin(?)", String.class, user.email());
        granted.remove(user.email());
    }

    private static void call(
            TestUser user,
            String task,
            String model,
            String costAud,
            long latencyMs,
            boolean escalated,
            String stopReason,
            String at) {
        ownerJdbc()
                .update(
                        "insert into app.usage_ledger (id, user_id, task, function, model, input_tokens, output_tokens,"
                                + " cache_read_tokens, cache_write_tokens, est_cost_aud, latency_ms, escalated,"
                                + " estimates_reused, stop_reason, at)"
                                + " values (?, ?, ?, ?, ?, 100, 20, 0, 0, ?, ?, ?, 0, ?, ?)",
                        UUID.randomUUID(),
                        user.id(),
                        task,
                        task.equals("ask") ? "coach" : "log",
                        model,
                        new BigDecimal(costAud),
                        latencyMs,
                        escalated,
                        stopReason,
                        Timestamp.from(Instant.parse(at)));
    }

    private static Set<String> fieldNames(JsonNode node) {
        Set<String> names = new TreeSet<>();
        collect(node, names);
        return names;
    }

    private static void collect(JsonNode node, Set<String> names) {
        if (node.isObject()) {
            for (Iterator<Map.Entry<String, JsonNode>> it = node.properties().iterator(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> e = it.next();
                names.add(e.getKey());
                collect(e.getValue(), names);
            }
        } else if (node.isArray()) {
            node.forEach(child -> collect(child, names));
        }
    }
}
