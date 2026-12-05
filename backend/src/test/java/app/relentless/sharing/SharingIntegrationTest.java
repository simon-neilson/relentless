package app.relentless.sharing;

import static app.relentless.context.support.ContextFixtures.sectionId;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.auth.FakeGoogleIdTokens;
import app.relentless.auth.InviteService;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import app.relentless.training.TrainedPerson;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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

    @Test
    void aManagerReadsThePersonsSharedTrainingAndEachLookIsLogged() {
        TestUser manager = manager("Alex Rivera");
        String code = code(manager);
        TrainedPerson person = TrainedPerson.withPushAt(api, Instant.now().minus(Duration.ofHours(2)));
        String workout = askedCategory(person.user, code);
        String shareId = api.body(api.post(
                        "/api/v1/me/shares",
                        person.user.accessToken(),
                        Map.of("code", code, "categoryIds", List.of(workout), "body", false)))
                .get("id")
                .stringValue();
        String base = "/api/v1/people/" + shareId;
        // A goal that counts shared sessions comes with them; one on food doesn't (FR-SHR-05).
        goal(person.user, "Train 4 times a week", "training_sessions", 4, "sessions", "WEEKLY");
        goal(person.user, "Protein", "protein_g", 150, "g", "DAILY");
        goal(person.user, "Weight", "weight_kg", 80, "kg", "DAILY");

        JsonNode overview = api.body(api.get(base + "/overview", manager.accessToken()));
        assertThat(overview.findValuesAsString("name"))
                .contains("Train 4 times a week")
                .doesNotContain("Protein", "Weight");
        assertThat(overview.get("weeklyTarget").intValue()).isEqualTo(4);
        assertThat(api.body(api.get("/api/v1/people", manager.accessToken()))
                        .get("people")
                        .get(0)
                        .get("weeklyTarget")
                        .intValue())
                .isEqualTo(4);
        assertThat(overview.get("person").get("shares").get(0).stringValue()).isEqualTo("Workout");
        assertThat(overview.get("person").get("body").booleanValue()).isFalse();
        assertThat(overview.get("weeks").size()).isEqualTo(8);
        assertThat(overview.get("weeks").get(7).get("sessions").intValue()).isBetween(0, 1);

        JsonNode sessions = api.body(api.get(base + "/sessions", manager.accessToken()));
        assertThat(sessions.get("sessions").size()).isEqualTo(1);
        JsonNode line = sessions.get("sessions").get(0);
        assertThat(line.get("id").stringValue()).isEqualTo(person.sessionId);
        assertThat(line.get("name").stringValue()).isEqualTo("Push");
        assertThat(line.get("volume").decimalValue()).isEqualByComparingTo("5235.4");

        JsonNode session = api.body(api.get(base + "/sessions/" + person.sessionId, manager.accessToken()));
        assertThat(session.get("exercises").size()).isEqualTo(5);
        assertThat(session.get("exercises")
                        .get(0)
                        .get("sets")
                        .get(0)
                        .get("reps")
                        .intValue())
                .isEqualTo(5);
        // Nothing of the person's own: no calories, notes, effort or bodyweight (FR-SHR-05).
        assertThat(session.toString())
                .doesNotContainIgnoringCase("kcal")
                .doesNotContain("notes")
                .doesNotContain("rpe")
                .doesNotContain("bodyweightUsed");

        JsonNode exercises = api.body(api.get(base + "/exercises", manager.accessToken()));
        assertThat(exercises.get("exercises").size()).isEqualTo(5);
        String exerciseId = exercises.get("exercises").get(0).get("exerciseId").stringValue();
        JsonNode exercise = api.body(api.get(base + "/exercises/" + exerciseId, manager.accessToken()));
        assertThat(exercise.get("history").size()).isEqualTo(1);
        assertThat(exercise.get("records").isNull()).isFalse();

        var plan = api.get(base + "/plan", manager.accessToken());
        assertThat(plan).hasStatusOk();
        assertThat(api.body(plan).get("sessions").size()).isGreaterThan(0);
        // Body measurements aren't shared, so there's no Body.
        assertThat(api.get(base + "/body", manager.accessToken())).hasStatus(HttpStatus.NOT_FOUND);

        // Each look is in the person's view log.
        Set<String> pages = new TreeSet<>();
        for (JsonNode look : api.body(api.get("/api/v1/me/shares/" + shareId + "/views", person.user.accessToken()))
                .get("looks")) {
            pages.add(look.get("page").stringValue());
        }
        assertThat(pages).contains("overview", "sessions", "session", "exercises", "exercise");

        // Sharing body measurements opens Body; sharing no category closes the training.
        api.body(api.patch(
                "/api/v1/me/shares/" + shareId,
                person.user.accessToken(),
                Map.of("categoryIds", List.of(), "body", true)));
        assertThat(api.get(base + "/body", manager.accessToken())).hasStatusOk();
        assertThat(api.body(api.get(base + "/overview", manager.accessToken()))
                        .get("goals")
                        .findValuesAsString("name"))
                .containsExactly("Weight");
        assertThat(api.get(base + "/sessions/" + person.sessionId, manager.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.get(base + "/exercises/" + exerciseId, manager.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.body(api.get(base + "/sessions", manager.accessToken()))
                        .get("sessions")
                        .size())
                .isZero();
    }

    @Test
    void aManagerOnlyAccountAndTheirOwnLabelsForPeople() {
        TestUser manager = manager("Alex Rivera");
        assertThat(api.body(api.get("/api/v1/me/manager", manager.accessToken()))
                        .get("managerOnly")
                        .booleanValue())
                .isFalse();
        // "I'm here for the people I look after", then "Use Relentless for yourself" (FR-SHR-01).
        JsonNode only =
                api.body(api.put("/api/v1/me/manager/only", manager.accessToken(), Map.of("managerOnly", true)));
        assertThat(only.get("managerOnly").booleanValue()).isTrue();
        assertThat(api.body(api.put("/api/v1/me/manager/only", manager.accessToken(), Map.of("managerOnly", false)))
                        .get("managerOnly")
                        .booleanValue())
                .isFalse();
        TestUser someone = api.registerUser();
        assertThat(api.put("/api/v1/me/manager/only", someone.accessToken(), Map.of("managerOnly", true)))
                .hasStatus(HttpStatus.NOT_FOUND);

        String code = code(manager);
        TrainedPerson person = TrainedPerson.withPushAt(api, Instant.now().minus(Duration.ofHours(2)));
        String shareId = api.body(api.post(
                        "/api/v1/me/shares",
                        person.user.accessToken(),
                        Map.of("code", code, "categoryIds", List.of(askedCategory(person.user, code)), "body", false)))
                .get("id")
                .stringValue();
        String path = "/api/v1/people/" + shareId;
        assertThat(api.patch(path, manager.accessToken(), Map.of("label", "  Tuesday 6am  ")))
                .hasStatus(HttpStatus.NO_CONTENT);
        JsonNode listed = api.body(api.get("/api/v1/people", manager.accessToken()))
                .get("people")
                .get(0);
        assertThat(listed.get("label").stringValue()).isEqualTo("Tuesday 6am");
        // Kept encrypted with the manager's key, and never shown to the person.
        assertThat(ownerJdbc().queryForObject("select label from app.share where id = ?::uuid", String.class, shareId))
                .doesNotContain("Tuesday");
        assertThat(api.body(api.get("/api/v1/me/shares", person.user.accessToken()))
                        .toString())
                .doesNotContain("Tuesday");
        // Only the person's manager can label them, and blank clears it.
        assertThat(api.patch(path, someone.accessToken(), Map.of("label", "x"))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.patch(path, manager.accessToken(), Map.of("label", " "))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(api.body(api.get("/api/v1/people", manager.accessToken()))
                        .get("people")
                        .get(0)
                        .get("label")
                        .isNull())
                .isTrue();
    }

    @Test
    void aManagerSeesPoundsWhereThePersonLogsPounds() {
        TestUser manager = manager("Alex Rivera");
        String code = code(manager);
        TrainedPerson person = TrainedPerson.withPushAt(api, Instant.now().minus(Duration.ofHours(2)));
        String shareId = api.body(api.post(
                        "/api/v1/me/shares",
                        person.user.accessToken(),
                        Map.of("code", code, "categoryIds", List.of(askedCategory(person.user, code)), "body", false)))
                .get("id")
                .stringValue();
        String base = "/api/v1/people/" + shareId;
        assertThat(api.body(api.get(base + "/overview", manager.accessToken()))
                        .get("weightUnit")
                        .stringValue())
                .isEqualTo("KG");

        assertThat(api.patch("/api/v1/me", person.user.accessToken(), Map.of("gymWeightUnit", "LB")))
                .hasStatusOk();
        // Figures in the person's unit; the sets they typed in kg stay in kg (FR-TRN-49).
        assertThat(api.body(api.get(base + "/overview", manager.accessToken()))
                        .get("weightUnit")
                        .stringValue())
                .isEqualTo("LB");
        assertThat(api.body(api.get(base + "/sessions", manager.accessToken()))
                        .get("weightUnit")
                        .stringValue())
                .isEqualTo("LB");
        JsonNode exercise = api.body(api.get(base + "/sessions/" + person.sessionId, manager.accessToken()))
                .get("exercises")
                .get(0);
        assertThat(exercise.get("weightUnit").stringValue()).isEqualTo("LB");
        JsonNode set = exercise.get("sets").get(0);
        assertThat(set.get("enteredUnit").stringValue()).isEqualTo("KG");
        assertThat(set.get("enteredAmount").decimalValue())
                .isEqualByComparingTo(set.get("loadEntered").decimalValue());
        assertThat(api.body(api.get(base + "/exercises", manager.accessToken()))
                        .get("exercises")
                        .get(0)
                        .get("weightUnit")
                        .stringValue())
                .isEqualTo("LB");
    }

    @Test
    void bodyweightStaysPrivateUnlessBodyMeasurementsAreShared() {
        TestUser manager = manager("Alex Rivera");
        String code = code(manager);
        TrainedPerson person =
                TrainedPerson.withAssistedPullUpsAt(api, Instant.now().minus(Duration.ofHours(2)));
        String workout = askedCategory(person.user, code);
        String shareId = api.body(api.post(
                        "/api/v1/me/shares",
                        person.user.accessToken(),
                        Map.of("code", code, "categoryIds", List.of(workout), "body", false)))
                .get("id")
                .stringValue();
        String base = "/api/v1/people/" + shareId;

        JsonNode session = api.body(api.get(base + "/sessions/" + person.sessionId, manager.accessToken()));
        JsonNode first = session.get("exercises").get(0);
        JsonNode pullUps = session.get("exercises").get(1);
        assertThat(first.get("bodyweightLeftOut").booleanValue()).isFalse();
        assertThat(pullUps.get("bodyweightLeftOut").booleanValue()).isTrue();
        assertThat(pullUps.get("volume").isNull()).isTrue();
        JsonNode set = pullUps.get("sets").get(0);
        assertThat(set.get("loadEntered").decimalValue()).isEqualByComparingTo("30");
        assertThat(set.get("reps").intValue()).isEqualTo(8);
        assertThat(set.get("loadCounted").isNull()).isTrue();
        // The session's volume is the rest's alone, and says so.
        assertThat(session.get("session").get("bodyweightLeftOut").booleanValue())
                .isTrue();
        assertThat(session.get("session").get("volume").decimalValue())
                .isEqualByComparingTo(first.get("volume").decimalValue());
        JsonNode line = api.body(api.get(base + "/sessions", manager.accessToken()))
                .get("sessions")
                .get(0);
        assertThat(line.get("bodyweightLeftOut").booleanValue()).isTrue();
        assertThat(line.get("volume").decimalValue())
                .isEqualByComparingTo(first.get("volume").decimalValue());
        for (JsonNode e :
                api.body(api.get(base + "/exercises", manager.accessToken())).get("exercises")) {
            if (e.get("bodyweightLeftOut").booleanValue()) {
                assertThat(e.get("heaviestLoad").isNull()).isTrue();
                assertThat(e.get("lastBest").get("loadCounted").isNull()).isTrue();
            }
        }
        // No record that counts bodyweight: the pull-ups' own, or the session's volume.
        for (JsonNode r : session.get("records")) {
            assertThat(r.get("exerciseId").isNull()).isFalse();
            assertThat(r.get("exerciseId").stringValue())
                    .isNotEqualTo(pullUps.get("exerciseId").stringValue());
        }

        // With body measurements shared, the counted load shows.
        api.body(api.patch(
                "/api/v1/me/shares/" + shareId,
                person.user.accessToken(),
                Map.of("categoryIds", List.of(workout), "body", true)));
        JsonNode shown = api.body(api.get(base + "/sessions/" + person.sessionId, manager.accessToken()));
        assertThat(shown.get("exercises")
                        .get(1)
                        .get("sets")
                        .get(0)
                        .get("loadCounted")
                        .decimalValue())
                .isEqualByComparingTo("70");
        assertThat(shown.get("session").get("bodyweightLeftOut").booleanValue()).isFalse();
    }

    /**
     * The share holds for the whole of every manager read (FR-SHR-07, D74): nothing a page calls may
     * bind the transaction to the person's whole data. Binding away from a share is refused, and a
     * read that ends without its share fails, so each page answering at all, with goals, trends and
     * body measurements in it, shows its share held throughout.
     */
    @Test
    void everyManagerPageReadsUnderItsShareFromStartToEnd() {
        TestUser manager = manager("Alex Rivera");
        String code = code(manager);
        TrainedPerson person = TrainedPerson.withPushAt(api, Instant.now().minus(Duration.ofHours(2)));
        String shareId = api.body(api.post(
                        "/api/v1/me/shares",
                        person.user.accessToken(),
                        Map.of("code", code, "categoryIds", List.of(askedCategory(person.user, code)), "body", true)))
                .get("id")
                .stringValue();
        measure(person.user, 3, "weight", 82.5);
        measure(person.user, 1, "weight", 82.1);
        measure(person.user, 1, "waist", 90.0);
        goal(person.user, "Train 4 times a week", "training_sessions", 4, "sessions", "WEEKLY");
        goal(person.user, "Weight", "weight_kg", 80, "kg", "DAILY");
        goal(person.user, "Protein", "protein_g", 150, "g", "DAILY");
        String base = "/api/v1/people/" + shareId;

        JsonNode overview = api.body(api.get(base + "/overview", manager.accessToken()));
        assertThat(overview.get("goals").findValuesAsString("name"))
                .contains("Train 4 times a week", "Weight")
                .doesNotContain("Protein");
        JsonNode body = api.body(api.get(base + "/body?days=30", manager.accessToken()));
        assertThat(body.get("weight").get("latest").isNull()).isFalse();
        assertThat(body.get("measurements").findValuesAsString("key")).contains("waist");
        String exerciseId = api.body(api.get(base + "/exercises", manager.accessToken()))
                .get("exercises")
                .get(0)
                .get("exerciseId")
                .stringValue();
        for (String page : List.of(
                "/api/v1/people",
                base + "/overview",
                base + "/sessions",
                base + "/sessions/" + person.sessionId,
                base + "/exercises",
                base + "/exercises/" + exerciseId,
                base + "/plan",
                base + "/body?days=365")) {
            assertThat(api.get(page, manager.accessToken())).as(page).hasStatusOk();
        }
    }

    private void measure(TestUser user, int daysAgo, String typeKey, double value) {
        var local = Instant.now().minus(Duration.ofDays(daysAgo)).atZone(ZoneId.of("Australia/Sydney"));
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind", "MEASUREMENT",
                                        "occurredOn", LocalDate.from(local).toString(),
                                        "time", local.toLocalTime().withNano(0).toString(),
                                        "measurement", Map.of("typeKey", typeKey, "value", value))))))
                .hasStatus(HttpStatus.CREATED);
    }

    @Test
    void aPersonsPagesAreOnlyForTheirManagerWhileTheyShare() {
        TestUser manager = manager("Alex Rivera");
        String code = code(manager);
        TrainedPerson person = TrainedPerson.withPushAt(api, Instant.now().minus(Duration.ofHours(2)));
        String workout = askedCategory(person.user, code);
        String shareId = api.body(api.post(
                        "/api/v1/me/shares",
                        person.user.accessToken(),
                        Map.of("code", code, "categoryIds", List.of(workout), "body", true)))
                .get("id")
                .stringValue();
        String base = "/api/v1/people/" + shareId;
        List<String> pages = List.of(
                base + "/overview",
                base + "/sessions",
                base + "/sessions/" + person.sessionId,
                base + "/exercises",
                base + "/body");
        for (String page : pages) {
            assertThat(api.get(page, manager.accessToken())).as(page).hasStatusOk();
        }
        // Another manager, the person themselves and anyone else get nothing.
        TestUser otherManager = manager("Sam Other");
        for (TestUser outsider : List.of(otherManager, person.user, api.registerUser())) {
            for (String page : pages) {
                assertThat(api.get(page, outsider.accessToken())).as(page).hasStatus(HttpStatus.NOT_FOUND);
            }
        }
        // Once sharing stops, the manager gets nothing either.
        api.delete("/api/v1/me/shares/" + shareId, person.user.accessToken(), null);
        for (String page : pages) {
            assertThat(api.get(page, manager.accessToken())).as(page).hasStatus(HttpStatus.NOT_FOUND);
        }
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
            "startedAt",
            // A person's page (FR-SHR-06): sessions, sets, records, the plan, shared goals and body.
            "person",
            "goals",
            "weekStart",
            "today",
            "thisWeek",
            "weeks",
            "records",
            "block",
            "weekNo",
            "week",
            "id",
            "metric",
            "comparator",
            "target",
            "targetHigh",
            "unit",
            "cadence",
            "value",
            "status",
            "severity",
            "progress",
            "periodFrom",
            "periodTo",
            "expected",
            "start",
            "startedOn",
            "due",
            "neededPerWeek",
            "history",
            "milestones",
            "count",
            "reached",
            "next",
            "nextProgress",
            "toGo",
            "items",
            "number",
            "state",
            "reachedOn",
            "last",
            "blockId",
            "sessionsDone",
            "sessionsPlanned",
            "kind",
            "exerciseId",
            "exerciseName",
            "atLoad",
            "previousValue",
            "achievedAt",
            "sessionId",
            "type",
            "volume",
            "previousVolume",
            "bodyweightLeftOut",
            "from",
            "to",
            "sessions",
            "session",
            "percentChange",
            "headline",
            "exercises",
            "weightRule",
            "measures",
            "sets",
            "setNo",
            "loadEntered",
            "loadCounted",
            "reps",
            "durationSeconds",
            "distanceMeters",
            "firstDone",
            "lastDone",
            "lastBest",
            "heaviestLoad",
            "e1rm",
            "bestSets",
            "stallWeeks",
            "sessionName",
            "topLoad",
            "bestE1rm",
            "bestVolume",
            "mostRepsAtLoad",
            "heaviestSet",
            "bestE1rmSet",
            "bestVolumeSessionId",
            "bestVolumeOn",
            "load",
            "sessionTemplateId",
            "cells",
            "weekTotals",
            "blockVolume",
            "days",
            "weight",
            "measurements",
            "label",
            "latest",
            "change",
            "series",
            "date",
            "trend",
            // Pounds where the person logs pounds (FR-TRN-49): the unit, and each weight as typed.
            "weightUnit",
            "enteredAmount",
            "enteredUnit");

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
        // And every People route answers with one of them, holding only them and enums: nothing
        // shared with the person's own screens can slip in.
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
                Set<String> reached = new TreeSet<>();
                reach(schemas, ref.substring(ref.lastIndexOf('/') + 1), reached);
                for (String schema : reached) {
                    assertThat(schema.matches("(People|Person).*")
                                    || schemas.get(schema).has("enum"))
                            .as(path + " reaches " + schema)
                            .isTrue();
                }
            }
        }
    }

    private static void reach(JsonNode schemas, String name, Set<String> reached) {
        if (!reached.add(name)) {
            return;
        }
        List<String> refs = new ArrayList<>();
        schemas.get(name).findValues("$ref").forEach(r -> refs.add(r.stringValue()));
        for (String ref : refs) {
            reach(schemas, ref.substring(ref.lastIndexOf('/') + 1), reached);
        }
    }

    private void goal(TestUser user, String name, String metric, int value, String unit, String cadence) {
        assertThat(api.post(
                        "/api/v1/context/sections/" + sectionId(api, user, "goals_phases") + "/targets",
                        user.accessToken(),
                        Map.of(
                                "name", name,
                                "metric", metric,
                                "comparator", "AT_LEAST",
                                "value", value,
                                "unit", unit,
                                "cadence", cadence)))
                .hasStatus(HttpStatus.CREATED);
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
