package app.relentless.demo;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.Jwts;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * The demo accounts (SPEC FR-ACC-12, FR-ADM-14): a chooser anyone can open, made-up people with
 * history and live sources, one shared account per profile, what a demo can't do, and the admin's
 * Save as, Reset and Delete.
 */
class DemoAccountsIntegrationTest extends IntegrationTest {

    private static final ZoneId ZONE = ZoneId.of(TestApi.TIMEZONE);

    private final List<String> admins = new ArrayList<>();

    @AfterEach
    void revokeAdmins() {
        admins.forEach(email -> ownerJdbc().queryForObject("select app.revoke_admin(?)", String.class, email));
        admins.clear();
    }

    @Test
    void theChooserListsTheMadeUpPeopleWithoutSigningIn() {
        JsonNode chooser = api.body(api.get("/api/v1/auth/demo", null));

        assertThat(chooser.get("enabled").asBoolean()).isTrue();
        assertThat(chooser.get("profiles").size()).isGreaterThanOrEqualTo(4);
        chooser.get("profiles").forEach(p -> {
            assertThat(p.get("name").asString()).isNotBlank();
            assertThat(p.get("summary").asString()).isNotBlank();
        });
    }

    @Test
    void everyMadeUpPersonOpensWithHistoryGoalsAndConnectedSources() {
        for (JsonNode profile : profiles()) {
            String name = profile.get("name").asString();
            String access = signIn(profile).get("accessToken").asString();

            assertThat(Jwts.claims(access).get("demo").asBoolean()).as(name).isTrue();
            JsonNode me = api.body(api.get("/api/v1/me", access));
            assertThat(me.get("demo").asBoolean()).as(name).isTrue();

            LocalDate today = LocalDate.now(ZONE);
            JsonNode goals =
                    api.body(api.get("/api/v1/goals?date=" + today, access)).get("goals");
            assertThat(goals.size()).as(name + "'s goals").isGreaterThanOrEqualTo(3);

            JsonNode entries = api.body(api.get("/api/v1/entries?from=" + today.minusDays(28) + "&to=" + today, access))
                    .get("entries");
            JsonNode status = api.body(api.get("/api/v1/sync/status", access));
            List<String> connected = new ArrayList<>();
            status.get("types").forEach(type -> {
                if ("OK".equals(type.get("health").asString())) {
                    connected.add(type.get("key").asString());
                }
            });
            assertThat(entries.size() + connected.size())
                    .as(name + " has a month of history or live sources")
                    .isGreaterThan(20);
            JsonNode days = api.body(api.get("/api/v1/sync/daily?from=" + today.minusDays(7) + "&to=" + today, access))
                    .get("days");
            if (!connected.isEmpty()) {
                assertThat(connected).as(name).contains("steps");
                assertThat(days.size()).as(name + "'s week from the watch").isGreaterThanOrEqualTo(7);
            }
        }
    }

    @Test
    void everyoneWhoOpensAProfileSharesOneAccountAndWhatTheyChangeStays() {
        JsonNode profile = profiles().get(0);
        String first = signIn(profile).get("accessToken").asString();
        String second = signIn(profile).get("accessToken").asString();

        assertThat(Jwts.claims(second).get("sub").asString())
                .isEqualTo(Jwts.claims(first).get("sub").asString());
        assertThat(api.patch("/api/v1/me", first, Map.of("preferredName", "Demo tester")))
                .hasStatus(HttpStatus.OK);
        assertThat(api.body(api.get("/api/v1/me", second)).get("preferredName").asString())
                .isEqualTo("Demo tester");
    }

    @Test
    void aDemoRefusesWhatCouldLetRealDataInOrLockOthersOut() {
        String access = signIn(profiles().get(1)).get("accessToken").asString();

        assertThat(api.post("/api/v1/sync/health-connect", access, Map.of())).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.delete("/api/v1/me", access, null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.post("/api/v1/me/dataset/import", access, Map.of())).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.get("/api/v1/admin/demo-profiles", access)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void theDemoTrainerSeesTheDemoPeopleSharingWithThemAndCanMakeNoCode() {
        JsonNode trainer = profiles().stream()
                .filter(p -> p.get("name").asString().startsWith("Jordan"))
                .findFirst()
                .orElseThrow();
        String access = signIn(trainer).get("accessToken").asString();

        JsonNode manager = api.body(api.get("/api/v1/me/manager", access));
        assertThat(manager.get("title").asString()).isEqualTo("Personal trainer");
        assertThat(manager.get("termsAccepted").asBoolean()).isTrue();

        JsonNode people = api.body(api.get("/api/v1/people", access)).get("people");
        assertThat(people.size()).isEqualTo(2);
        JsonNode lifter = null;
        for (JsonNode person : people) {
            assertThat(person.get("endedAt").isNull()).isTrue();
            if (!person.get("lastSession").isNull()) {
                lifter = person;
            }
        }
        assertThat(lifter).as("someone shares their training").isNotNull();
        String shareId = lifter.get("shareId").asString();
        JsonNode sessions = api.body(api.get("/api/v1/people/" + shareId + "/sessions", access));
        assertThat(sessions.get("sessions").size()).isGreaterThan(0);

        assertThat(api.post("/api/v1/people/code", access, Map.of("categoryKeys", List.of("workout"))))
                .hasStatus(HttpStatus.FORBIDDEN);

        // Opening it again keeps the same shares, rather than adding more.
        signIn(trainer);
        assertThat(api.body(api.get("/api/v1/people", access)).get("people").size())
                .isEqualTo(2);
    }

    @Test
    void aDemoLeftForDaysMovesForwardAndItsSessionsGoWithIt() {
        JsonNode profile = profiles().get(2);
        UUID profileId = UUID.fromString(profile.get("id").asString());
        JsonNode tokens = signIn(profile);
        String oldUser =
                Jwts.claims(tokens.get("accessToken").asString()).get("sub").asString();

        // As if nobody had opened it for three days.
        ownerJdbc()
                .update(
                        "update app.demo_profile set live_fed_until = live_fed_until - interval '3 days',"
                                + " live_origin = live_origin - 3 where id = ?",
                        profileId);

        MvcTestResult refreshed = api.refresh(tokens.get("refreshToken").asString());
        assertThat(refreshed).hasStatus(HttpStatus.OK);
        String access = api.body(refreshed).get("accessToken").asString();
        String newUser = Jwts.claims(access).get("sub").asString();

        assertThat(newUser).isNotEqualTo(oldUser);
        assertThat(api.get("/api/v1/me", tokens.get("accessToken").asString())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", access)).hasStatus(HttpStatus.OK);
        assertThat(ownerJdbc()
                        .queryForObject("select count(*) from app.app_user where id = ?::uuid", Integer.class, oldUser))
                .isZero();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select live_user_id::text from app.demo_profile where id = ?",
                                String.class,
                                profileId))
                .isEqualTo(newUser);
    }

    @Test
    void anAdminSavesAProfileAsANewOneResetsItAndDeletesIt() {
        TestUser admin = admin();
        TestUser someone = api.registerUser();
        JsonNode source = profiles().get(0);
        String demo = signIn(source).get("accessToken").asString();
        api.patch("/api/v1/me", demo, Map.of("preferredName", "Before the copy"));

        MvcTestResult saved = api.post(
                "/api/v1/admin/demo-profiles/" + source.get("id").asString() + "/copy",
                admin.accessToken(),
                Map.of("name", "A saved demo", "summary", "Set up to show a feature"));
        assertThat(saved).hasStatus(HttpStatus.CREATED);
        JsonNode copy = api.body(saved);
        assertThat(copy.get("builtIn").asBoolean()).isFalse();
        assertThat(copy.get("opened").asBoolean()).isTrue();
        String copyId = copy.get("id").asString();
        assertThat(profiles()).anyMatch(p -> p.get("id").asString().equals(copyId));

        // The copy is its own account, starting as the source was.
        String copied = signIn(copy).get("accessToken").asString();
        assertThat(Jwts.claims(copied).get("sub").asString())
                .isNotEqualTo(Jwts.claims(demo).get("sub").asString());
        assertThat(api.body(api.get("/api/v1/me", copied)).get("preferredName").asString())
                .isEqualTo("Before the copy");

        // Reset puts it back as it was saved, and whoever's in it stays signed in.
        api.patch("/api/v1/me", copied, Map.of("preferredName", "Changed later"));
        assertThat(api.post("/api/v1/admin/demo-profiles/" + copyId + "/reset", admin.accessToken(), null))
                .hasStatus(HttpStatus.OK);
        String again = signIn(copy).get("accessToken").asString();
        assertThat(api.body(api.get("/api/v1/me", again)).get("preferredName").asString())
                .isEqualTo("Before the copy");

        // Only an admin can change them.
        assertThat(api.delete("/api/v1/admin/demo-profiles/" + copyId, someone.accessToken(), null))
                .hasStatus(HttpStatus.NOT_FOUND);

        assertThat(api.delete("/api/v1/admin/demo-profiles/" + copyId, admin.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(profiles()).noneMatch(p -> p.get("id").asString().equals(copyId));
        assertThat(api.post("/api/v1/auth/demo", null, Map.of("profileId", copyId, "timezone", TestApi.TIMEZONE)))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(ownerJdbc()
                        .queryForList(
                                "select resource_id from app.audit_event where user_id = ? and action = 'ADMIN_CHANGED_DEMO'",
                                String.class,
                                admin.id()))
                .contains(copyId);
    }

    @Test
    void theAdminConsoleLeavesDemoAccountsOutAndShowsTheirAiApart() {
        TestUser admin = admin();
        String demo = signIn(profiles().get(0)).get("accessToken").asString();
        UUID demoUser = UUID.fromString(Jwts.claims(demo).get("sub").asString());
        ownerJdbc()
                .update(
                        "insert into app.usage_ledger (id, user_id, task, function, model, input_tokens, output_tokens,"
                                + " cache_read_tokens, cache_write_tokens, est_cost_aud, latency_ms, escalated,"
                                + " estimates_reused, stop_reason, at)"
                                + " values (?, ?, 'ask', 'coach', 'test-model', 100, 20, 0, 0, 0.25, 900, false, 0,"
                                + " 'end_turn', now())",
                        UUID.randomUUID(),
                        demoUser);

        Integer real = ownerJdbc().queryForObject("select count(*) from app.app_user where not demo", Integer.class);
        assertThat(api.body(api.get("/api/v1/admin/people", admin.accessToken()))
                        .get("people")
                        .size())
                .isEqualTo(real);
        JsonNode ai = api.body(api.get("/api/v1/admin/ai", admin.accessToken()));
        assertThat(ai.get("demo").get("calls").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(ai.get("demo").get("costAud").decimalValue()).isGreaterThan(java.math.BigDecimal.ZERO);
    }

    private List<JsonNode> profiles() {
        List<JsonNode> out = new ArrayList<>();
        api.body(api.get("/api/v1/auth/demo", null)).get("profiles").forEach(out::add);
        return out;
    }

    private JsonNode signIn(JsonNode profile) {
        MvcTestResult result = api.post(
                "/api/v1/auth/demo",
                null,
                Map.of("profileId", profile.get("id").asString(), "timezone", TestApi.TIMEZONE));
        assertThat(result.getResponse().getStatus()).as(api.text(result)).isEqualTo(200);
        return api.body(result);
    }

    private TestUser admin() {
        TestUser admin = api.registerUser();
        ownerJdbc().queryForObject("select app.grant_admin(?)", String.class, admin.email());
        admins.add(admin.email());
        return admin;
    }
}
