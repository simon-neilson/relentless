package app.relentless.sharing;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.auth.FakeGoogleIdTokens;
import app.relentless.auth.InviteService;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import app.relentless.training.TrainedPerson;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Sharing with a manager (SPEC §4.26): the role, codes as invites, the person's consent, choice and
 * view log, and that a manager sees nothing outside a live share (FR-SHR-01 to FR-SHR-10).
 */
class SharingIntegrationTest extends IntegrationTest {

    @Autowired
    private InviteService invites;

    @Test
    void withoutTheRoleThePeopleRoutesAreNotThere() {
        TestUser user = api.registerUser();
        for (String path : List.of("/api/v1/people", "/api/v1/people/code", "/api/v1/me/manager")) {
            assertThat(api.get(path, user.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        }
        assertThat(api.post("/api/v1/people/code", user.accessToken(), codeAsk()))
                .hasStatus(HttpStatus.NOT_FOUND);
        JsonNode shares = api.body(api.get("/api/v1/me/shares", user.accessToken()));
        assertThat(shares.get("shares").size()).isZero();
        assertThat(shares.get("available").booleanValue()).isTrue();
    }

    @Test
    void aManagerInviteMakesAManagerAndTheTermsComeBeforeACode() {
        String code = invites.mint(Duration.ofDays(1), true).code();
        String email = TestApi.uniqueEmail();
        var result = api.signInWithGoogle(FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), email), code);
        assertThat(result).hasStatusOk();
        TestUser manager = TestUser.from(email, null, api.body(result));

        JsonNode profile = api.body(api.get("/api/v1/me/manager", manager.accessToken()));
        assertThat(profile.get("termsAccepted").booleanValue()).isFalse();
        assertThat(api.post("/api/v1/people/code", manager.accessToken(), codeAsk()))
                .hasStatus(HttpStatus.CONFLICT);

        accept(manager);
        assertThat(api.patch(
                        "/api/v1/me/manager",
                        manager.accessToken(),
                        Map.of("displayName", "Alex Rivera", "title", "Personal trainer")))
                .hasStatusOk();
        JsonNode made = api.body(api.post("/api/v1/people/code", manager.accessToken(), codeAsk()));
        assertThat(made.get("code").stringValue()).matches("[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}");
        // It's shown again, from the copy encrypted with the manager's key.
        assertThat(api.body(api.get("/api/v1/people/code", manager.accessToken()))
                        .get("code")
                        .stringValue())
                .isEqualTo(made.get("code").stringValue());
    }

    @Test
    void aPersonChoosesWhatToShareSeesWhenTheyLookedAndStopsAtOnce() {
        TestUser manager = manager("Alex Rivera");
        String code = code(manager);
        TrainedPerson person = TrainedPerson.withPushAt(api, Instant.now().minus(Duration.ofHours(2)));

        JsonNode preview =
                api.body(api.post("/api/v1/me/shares/preview", person.user.accessToken(), Map.of("code", code)));
        assertThat(preview.get("manager").get("displayName").stringValue()).isEqualTo("Alex Rivera");
        assertThat(preview.get("manager").get("title").stringValue()).isEqualTo("Personal trainer");
        String workout = null;
        List<String> others = new ArrayList<>();
        for (JsonNode choice : preview.get("categories")) {
            if (choice.get("asked").booleanValue()) {
                workout = choice.get("id").stringValue();
            } else {
                others.add(choice.get("key").stringValue());
            }
        }
        assertThat(workout).isNotNull();
        // Money is never offered (FR-SHR-05).
        assertThat(others).doesNotContain("finance");
        assertThat(preview.get("existingShareId").isNull()).isTrue();
        // Nothing is shared yet, and the manager sees no one.
        assertThat(api.body(api.get("/api/v1/people", manager.accessToken()))
                        .get("people")
                        .size())
                .isZero();

        JsonNode share = api.body(api.post(
                "/api/v1/me/shares",
                person.user.accessToken(),
                Map.of("code", code, "categoryIds", List.of(workout), "body", false)));
        String shareId = share.get("id").stringValue();
        assertThat(share.get("categories").get(0).get("id").stringValue()).isEqualTo(workout);
        assertThat(share.get("lastViewedAt").isNull()).isTrue();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.consent where share_id = ?::uuid and kind = 'SHARE'"
                                        + " and withdrawn_at is null",
                                Integer.class,
                                shareId))
                .isEqualTo(1);

        JsonNode people = api.body(api.get("/api/v1/people", manager.accessToken()));
        JsonNode row = people.get("people").get(0);
        assertThat(row.get("shareId").stringValue()).isEqualTo(shareId);
        assertThat(row.get("lastSession").get("name").stringValue()).isEqualTo("Push");
        assertThat(row.get("sessionsThisWeek").intValue()).isGreaterThanOrEqualTo(0);
        assertThat(row.get("shares").get(0).stringValue()).isEqualTo("Workout");
        assertThat(row.get("newSinceLook").booleanValue()).isTrue();

        // A second share with the same manager is refused; changing what they see is the way.
        assertThat(api.post(
                        "/api/v1/me/shares",
                        person.user.accessToken(),
                        Map.of("code", code, "categoryIds", List.of(workout), "body", true)))
                .hasStatus(HttpStatus.CONFLICT);
        JsonNode changed = api.body(api.patch(
                "/api/v1/me/shares/" + shareId,
                person.user.accessToken(),
                Map.of("categoryIds", List.of(workout), "body", true)));
        assertThat(changed.get("body").booleanValue()).isTrue();

        // Someone else can't change or stop it, nor see its looks.
        TestUser stranger = api.registerUser();
        assertThat(api.patch(
                        "/api/v1/me/shares/" + shareId,
                        stranger.accessToken(),
                        Map.of("categoryIds", List.of(), "body", true)))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.get("/api/v1/me/shares/" + shareId + "/views", stranger.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
        TestUser otherManager = manager("Sam Other");
        assertThat(api.delete("/api/v1/people/" + shareId, otherManager.accessToken(), null))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.body(api.get("/api/v1/people", otherManager.accessToken()))
                        .get("people")
                        .size())
                .isZero();

        // Stopping works on the manager's next request.
        assertThat(api.delete("/api/v1/me/shares/" + shareId, person.user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        JsonNode after = api.body(api.get("/api/v1/people", manager.accessToken()))
                .get("people")
                .get(0);
        assertThat(after.get("endedAt").isNull()).isFalse();
        assertThat(after.get("lastSession").isNull()).isTrue();
        assertThat(after.get("shares").size()).isZero();
        assertThat(api.body(api.get("/api/v1/me/shares", person.user.accessToken()))
                        .get("shares")
                        .size())
                .isZero();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.consent where share_id = ?::uuid and withdrawn_at is null",
                                Integer.class,
                                shareId))
                .isZero();
    }

    @Test
    void aCodeLetsSomeoneNewJoinAndCountsThemButNotTheirName() {
        TestUser manager = manager("Alex Rivera");
        String code = code(manager);
        String email = TestApi.uniqueEmail();
        var result = api.signInWithGoogle(FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), email), code);
        assertThat(result).hasStatusOk();

        JsonNode people = api.body(api.get("/api/v1/people", manager.accessToken()));
        assertThat(people.get("joined").longValue()).isEqualTo(1);
        assertThat(people.get("people").size()).isZero();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select signups from app.manager_code where manager_id = ?",
                                Integer.class,
                                manager.id()))
                .isEqualTo(1);

        // Within the allowance only: at 1, the code lets no one else in.
        ownerJdbc().update("update app.manager set signup_allowance = 1 where user_id = ?", manager.id());
        var refused =
                api.signInWithGoogle(FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), TestApi.uniqueEmail()), code);
        assertThat(refused).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aWrongCodeOrYourOwnIsRefused() {
        TestUser manager = manager("Alex Rivera");
        String code = code(manager);
        TestUser person = api.registerUser();
        assertThat(api.post("/api/v1/me/shares/preview", person.accessToken(), Map.of("code", "AAAA-BBBB-CCCC")))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.post("/api/v1/me/shares/preview", manager.accessToken(), Map.of("code", code)))
                .hasStatus(HttpStatus.CONFLICT);
        // A new code voids the old one for anyone who hasn't used it.
        api.body(api.post("/api/v1/people/code", manager.accessToken(), codeAsk()));
        assertThat(api.post("/api/v1/me/shares/preview", person.accessToken(), Map.of("code", code)))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void takingTheRoleAwayEndsEveryShare() {
        TestUser manager = manager("Alex Rivera");
        String code = code(manager);
        TrainedPerson person = TrainedPerson.withPushAt(api, Instant.now().minus(Duration.ofHours(3)));
        String workout = askedCategory(person.user, code);
        api.body(api.post(
                "/api/v1/me/shares",
                person.user.accessToken(),
                Map.of("code", code, "categoryIds", List.of(workout), "body", false)));

        ownerJdbc().queryForObject("select app.revoke_manager(?)", String.class, manager.email());
        assertThat(api.get("/api/v1/people", manager.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.body(api.get("/api/v1/me/shares", person.user.accessToken()))
                        .get("shares")
                        .size())
                .isZero();
    }

    /**
     * Every field a manager's answers may carry (FR-SHR-05, FR-SHR-07). Adding one means adding it
     * here, on purpose, and checking it's on the spec's list: never calories, heart rate, sleep, food,
     * money, context, conversations or a goal's why.
     */
    static final Set<String> MANAGER_FIELDS = Set.of(
            "people",
            "code",
            "joined",
            "categories",
            "categoryKeys",
            "body",
            "key",
            "name",
            "shareId",
            "since",
            "shares",
            "privateAccount",
            "endedAt",
            "lastViewedAt",
            "lastSession",
            "sessionsThisWeek",
            "weeklyTarget",
            "recordsThisWeek",
            "newSinceLook",
            "day",
            "startedAt");

    @Test
    void everyManagerSchemaHoldsOnlyAllowedFields() {
        TestUser user = api.registerUser();
        JsonNode schemas = api.body(api.get("/v3/api-docs", user.accessToken()))
                .get("components")
                .get("schemas");
        Set<String> fields = new TreeSet<>();
        for (String name : schemas.propertyNames()) {
            if (name.startsWith("People") || name.startsWith("Person")) {
                JsonNode properties = schemas.get(name).get("properties");
                if (properties != null) {
                    fields.addAll(properties.propertyNames());
                }
            }
        }
        assertThat(fields).isNotEmpty().isSubsetOf(MANAGER_FIELDS);
        // And every People route answers with one of them.
        JsonNode paths = api.body(api.get("/v3/api-docs", user.accessToken())).get("paths");
        for (String path : paths.propertyNames()) {
            if (path.startsWith("/api/v1/people") && paths.get(path).has("get")) {
                String ref = paths.get(path)
                        .get("get")
                        .get("responses")
                        .get("200")
                        .get("content")
                        .get("application/json")
                        .get("schema")
                        .get("$ref")
                        .stringValue();
                String schema = ref.substring(ref.lastIndexOf('/') + 1);
                assertThat(schema).as(path).matches("(People|Person).*");
            }
        }
    }

    private String askedCategory(TestUser person, String code) {
        JsonNode preview = api.body(api.post("/api/v1/me/shares/preview", person.accessToken(), Map.of("code", code)));
        for (JsonNode choice : preview.get("categories")) {
            if (choice.get("asked").booleanValue()) {
                return choice.get("id").stringValue();
            }
        }
        throw new AssertionError("No category asked for");
    }

    private TestUser manager(String name) {
        TestUser user = api.registerUser();
        ownerJdbc()
                .queryForObject(
                        "select app.grant_manager(?, ?, ?)", String.class, user.email(), name, "Personal trainer");
        accept(user);
        return user;
    }

    private void accept(TestUser manager) {
        assertThat(api.post("/api/v1/me/manager/terms", manager.accessToken(), Map.of("version", 1)))
                .hasStatusOk();
    }

    private String code(TestUser manager) {
        return api.body(api.post("/api/v1/people/code", manager.accessToken(), codeAsk()))
                .get("code")
                .stringValue();
    }

    private static Map<String, Object> codeAsk() {
        return Map.of("categoryKeys", List.of("workout"), "body", false);
    }
}
