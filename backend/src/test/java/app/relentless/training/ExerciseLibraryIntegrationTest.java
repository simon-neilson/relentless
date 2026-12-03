package app.relentless.training;

import static app.relentless.training.TrainingTestSupport.consentedUser;
import static app.relentless.training.TrainingTestSupport.exercise;
import static app.relentless.training.TrainingTestSupport.muscle;
import static app.relentless.training.TrainingTestSupport.strings;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** The exercise library, muscles and weight rules (FR-TRN-01 to FR-TRN-03, FR-TRN-22). */
class ExerciseLibraryIntegrationTest extends IntegrationTest {

    private static final String EXERCISES = "/api/v1/exercises";

    @Autowired
    private StubExerciseProposer proposer;

    @BeforeEach
    void noProposals() {
        proposer.reset(List.of());
    }

    @Test
    void theMuscleGroupsAreDataWithTheirMuscles() {
        TestUser user = consentedUser(api);

        JsonNode groups =
                api.body(api.get("/api/v1/muscles", user.accessToken())).get("groups");

        assertThat(strings(groups, "name")).startsWith("Chest", "Back", "Shoulders", "Arms", "Legs", "Core");
        JsonNode shoulders = groups.get(2);
        assertThat(strings(shoulders.get("muscles"), "name"))
                .containsExactly("Front delts", "Side delts", "Rear delts");
        assertThat(strings(groups.get(4).get("muscles"), "key"))
                .contains("quads", "hamstrings", "glutes", "calves", "adductors");
    }

    @Test
    void youCanAddAMuscleOfYourOwnThatOnlyYouSee() {
        TestUser user = consentedUser(api);
        TestUser other = consentedUser(api);
        String core = api.body(api.get("/api/v1/muscles", user.accessToken()))
                .get("groups")
                .get(5)
                .get("id")
                .stringValue();

        JsonNode added =
                api.body(api.post("/api/v1/muscles", user.accessToken(), Map.of("groupId", core, "name", "Serratus")));

        assertThat(strings(added.get("groups").get(5).get("muscles"), "name")).contains("Serratus");
        assertThat(strings(
                        api.body(api.get("/api/v1/muscles", other.accessToken()))
                                .get("groups")
                                .get(5)
                                .get("muscles"),
                        "name"))
                .doesNotContain("Serratus");
    }

    @Test
    void anExerciseHasEquipmentMusclesAWeightRuleAStepAndARest() {
        TestUser user = consentedUser(api);

        JsonNode bss = exercise(
                api,
                user,
                "Bulgarian Split Squats (smith)",
                "EACH_SIDE",
                "5",
                "equipment",
                "SMITH",
                "aliases",
                List.of("BSS", "bss"),
                "defaultRestSeconds",
                120,
                "muscles",
                List.of(
                        Map.of("muscleId", muscle(api, user, "quads"), "role", "PRIMARY"),
                        Map.of("muscleId", muscle(api, user, "glutes"), "role", "PRIMARY"),
                        Map.of("muscleId", muscle(api, user, "hamstrings"), "role", "SECONDARY"),
                        Map.of("muscleId", muscle(api, user, "adductors"), "role", "SECONDARY")));

        assertThat(bss.get("equipment").stringValue()).isEqualTo("SMITH");
        assertThat(bss.get("weightRule").stringValue()).isEqualTo("EACH_SIDE");
        assertThat(bss.get("weightStep").decimalValue()).isEqualByComparingTo("5");
        assertThat(bss.get("defaultRestSeconds").intValue()).isEqualTo(120);
        assertThat(bss.get("aliases").valueStream().map(JsonNode::stringValue)).containsExactly("BSS");
        assertThat(bss.get("reviewed").booleanValue()).isTrue();
        JsonNode muscles = bss.get("muscles");
        assertThat(strings(muscles, "key")).containsExactly("quads", "glutes", "hamstrings", "adductors");
        assertThat(muscles.get(0).get("groupKey").stringValue()).isEqualTo("legs");
        assertThat(muscles.get(2).get("role").stringValue()).isEqualTo("SECONDARY");
    }

    @Test
    void theRestDefaultsToTheSetting() {
        TestUser user = consentedUser(api);
        assertThat(exercise(api, user, "Leg press", "AS_SHOWN", "5")
                        .get("defaultRestSeconds")
                        .intValue())
                .isEqualTo(90);

        api.patch("/api/v1/settings", user.accessToken(), Map.of("training.defaultRestSeconds", 75));

        assertThat(exercise(api, user, "Hack squat", "AS_SHOWN", "5")
                        .get("defaultRestSeconds")
                        .intValue())
                .isEqualTo(75);
    }

    @Test
    void aFixedBaseRuleNeedsItsBase() {
        TestUser user = consentedUser(api);
        assertThat(api.post(
                        EXERCISES,
                        user.accessToken(),
                        Map.of(
                                "name",
                                "Hamstring bends",
                                "equipment",
                                "MACHINE",
                                "weightRule",
                                "BASE_PLUS",
                                "weightStep",
                                "5")))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

        JsonNode bends = exercise(api, user, "Hamstring bends", "BASE_PLUS", "5", "baseLoad", new BigDecimal("50"));

        assertThat(bends.get("baseLoad").decimalValue()).isEqualByComparingTo("50");
    }

    @Test
    void namesAreUniqueIgnoringCase() {
        TestUser user = consentedUser(api);
        exercise(api, user, "Leg press", "AS_SHOWN", "5");

        assertThat(api.post(
                        EXERCISES,
                        user.accessToken(),
                        Map.of(
                                "name",
                                "LEG  PRESS",
                                "equipment",
                                "MACHINE",
                                "weightRule",
                                "AS_SHOWN",
                                "weightStep",
                                5)))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void searchAndFilterByMuscleGroupAndEquipment() {
        TestUser user = consentedUser(api);
        exercise(
                api,
                user,
                "Cable flies flat",
                "AS_SHOWN",
                "3.5",
                "equipment",
                "CABLE",
                "muscles",
                List.of(Map.of("muscleId", muscle(api, user, "mid_chest"), "role", "PRIMARY")));
        exercise(
                api,
                user,
                "Iso lateral row",
                "AS_SHOWN",
                "10",
                "aliases",
                List.of("Hammer row"),
                "muscles",
                List.of(Map.of("muscleId", muscle(api, user, "lats"), "role", "PRIMARY")));

        assertThat(names(user, "?muscle=chest")).containsExactly("Cable flies flat");
        assertThat(names(user, "?muscle=lats")).containsExactly("Iso lateral row");
        assertThat(names(user, "?equipment=CABLE")).containsExactly("Cable flies flat");
        assertThat(names(user, "?q=HAMMER")).containsExactly("Iso lateral row");
        assertThat(names(user, "")).containsExactly("Cable flies flat", "Iso lateral row");
    }

    @Test
    void editingConfirmsAProposalAndChangesTheRule() {
        TestUser user = consentedUser(api);
        String id = exercise(api, user, "Offset pull-ups", "AS_SHOWN", "5")
                .get("id")
                .stringValue();

        JsonNode edited = api.body(api.patch(
                EXERCISES + "/" + id,
                user.accessToken(),
                Map.of("weightRule", "BODYWEIGHT_MINUS", "reviewed", true, "notes", "Machine offset")));

        assertThat(edited.get("weightRule").stringValue()).isEqualTo("BODYWEIGHT_MINUS");
        assertThat(edited.get("notes").stringValue()).isEqualTo("Machine offset");
        assertThat(edited.get("baseLoad").isNull()).isTrue();
    }

    @Test
    void anExerciseWithNoHistoryIsDeleted() {
        TestUser user = consentedUser(api);
        String id = exercise(api, user, "Leg press", "AS_SHOWN", "5").get("id").stringValue();

        JsonNode removed = api.body(api.delete(EXERCISES + "/" + id, user.accessToken(), null));

        assertThat(removed.get("archived").booleanValue()).isFalse();
        assertThat(api.get(EXERCISES + "/" + id, user.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void mergingMakesTheDuplicateAnAliasAndArchivesIt() {
        TestUser user = consentedUser(api);
        String keep = exercise(api, user, "Unilateral Bench Machine", "AS_SHOWN", "10")
                .get("id")
                .stringValue();
        String duplicate = exercise(api, user, "Uni bench", "AS_SHOWN", "10", "aliases", List.of("One-arm bench"))
                .get("id")
                .stringValue();

        JsonNode result =
                api.body(api.post(EXERCISES + "/" + duplicate + "/merge", user.accessToken(), Map.of("intoId", keep)));
        JsonNode kept = result.get("exercise");

        assertThat(kept.get("aliases").valueStream().map(JsonNode::stringValue))
                .containsExactly("Uni bench", "One-arm bench");
        assertThat(names(user, "")).containsExactly("Unilateral Bench Machine");
        JsonNode merged = api.body(api.get(EXERCISES + "/" + duplicate, user.accessToken()));
        assertThat(merged.get("mergedIntoId").stringValue()).isEqualTo(keep);
        assertThat(merged.get("archivedAt").isNull()).isFalse();
        assertThat(api.post(EXERCISES + "/" + keep + "/merge", user.accessToken(), Map.of("intoId", keep)))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

        // Undo puts both back as they were (D61), once.
        String undo = EXERCISES + "/merges/" + result.get("mergeId").stringValue() + "/undo";
        JsonNode restored = api.body(api.post(undo, user.accessToken(), Map.of()));
        assertThat(restored.get("id").stringValue()).isEqualTo(duplicate);
        assertThat(restored.get("archivedAt").isNull()).isTrue();
        assertThat(restored.get("mergedIntoId").isNull()).isTrue();
        assertThat(api.body(api.get(EXERCISES + "/" + keep, user.accessToken()))
                        .get("aliases")
                        .isEmpty())
                .isTrue();
        assertThat(names(user, "")).containsExactly("Uni bench", "Unilateral Bench Machine");
        assertThat(api.post(undo, user.accessToken(), Map.of())).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void importingTheGymGridAddsEachNameOnceWithTheCoachsProposalToReview() {
        TestUser user = consentedUser(api);
        exercise(api, user, "Leg press", "AS_SHOWN", "5");
        proposer.reset(List.of(
                proposal(
                        "Unilateral Bench Machine",
                        "MACHINE",
                        "AS_SHOWN",
                        null,
                        "10",
                        List.of("mid_chest"),
                        List.of("triceps")),
                proposal(
                        "Incline smith press",
                        "SMITH",
                        "AS_SHOWN",
                        null,
                        "2.5",
                        List.of("upper_chest"),
                        List.of("front_delts")),
                proposal(
                        "Offset pull-ups",
                        "MACHINE",
                        "BODYWEIGHT_MINUS",
                        null,
                        "5",
                        List.of("lats"),
                        List.of("biceps")),
                proposal(
                        "Hamstring bends",
                        "MACHINE",
                        "BASE_PLUS",
                        "50",
                        "5",
                        List.of("hamstrings", "not_a_muscle"),
                        List.of()),
                proposal(
                        "Bulgarian Split Squats (smith)",
                        "SMITH",
                        "EACH_SIDE",
                        null,
                        "5",
                        List.of("quads", "glutes"),
                        List.of("hamstrings"))));

        JsonNode result = api.body(api.post(EXERCISES + "/import", user.accessToken(), GymGrid.importRequest()));

        assertThat(result.get("proposedByCoach").booleanValue()).isTrue();
        assertThat(strings(result.get("existing"), "name")).containsExactly("Leg press");
        JsonNode created = result.get("created");
        assertThat(strings(created, "name")).doesNotHaveDuplicates().contains("Cable flies flat");
        assertThat(created.valueStream().allMatch(e -> !e.get("reviewed").booleanValue()))
                .isTrue();
        assertThat(created.size()).isEqualTo(GymGrid.distinctNames().size() - 1);

        JsonNode bench = byName(created, "Unilateral Bench Machine");
        assertThat(bench.get("equipment").stringValue()).isEqualTo("MACHINE");
        assertThat(bench.get("weightStep").decimalValue()).isEqualByComparingTo("10");
        assertThat(strings(bench.get("muscles"), "key")).containsExactly("mid_chest", "triceps");
        assertThat(byName(created, "Offset pull-ups").get("weightRule").stringValue())
                .isEqualTo("BODYWEIGHT_MINUS");
        // Entered both sides together by default, so it counts as entered.
        assertThat(byName(created, "Bulgarian Split Squats (smith)")
                        .get("weightRule")
                        .stringValue())
                .isEqualTo("AS_SHOWN");
        JsonNode bends = byName(created, "Hamstring bends");
        assertThat(bends.get("baseLoad").decimalValue()).isEqualByComparingTo("50");
        assertThat(strings(bends.get("muscles"), "key")).containsExactly("hamstrings");
        // A name the coach didn't place gets plain defaults to fill in.
        JsonNode flies = byName(created, "Cable flies flat");
        assertThat(flies.get("equipment").stringValue()).isEqualTo("OTHER");
        assertThat(flies.get("weightRule").stringValue()).isEqualTo("AS_SHOWN");
        assertThat(flies.get("muscles")).isEmpty();

        // The coach was asked once, about the new names only, with the session each came from.
        assertThat(proposer.asked()).hasSize(1);
        assertThat(proposer.asked().getFirst())
                .extracting(ExerciseProposer.Named::name)
                .doesNotContain("Leg press");
        assertThat(proposer.asked().getFirst())
                .contains(new ExerciseProposer.Named("Unilateral Bench Machine", "Push"));

        // Importing again adds nothing.
        JsonNode again = api.body(api.post(EXERCISES + "/import", user.accessToken(), GymGrid.importRequest()));
        assertThat(again.get("created")).isEmpty();
        assertThat(again.get("existing").size())
                .isEqualTo(GymGrid.distinctNames().size());
    }

    @Test
    void withoutAiConsentTheImportUsesPlainDefaultsAndNeverAsksTheCoach() {
        TestUser user = consentedUser(api, "TERMS", "PRIVACY", "HEALTH_DATA");

        JsonNode result = api.body(api.post(EXERCISES + "/import", user.accessToken(), GymGrid.importRequest()));

        assertThat(result.get("proposedByCoach").booleanValue()).isFalse();
        assertThat(result.get("created").size())
                .isEqualTo(GymGrid.distinctNames().size());
        assertThat(proposer.asked()).isEmpty();
    }

    @Test
    void withoutHealthDataConsentNothingIsStored() {
        TestUser user = consentedUser(api, "TERMS", "PRIVACY");

        assertThat(api.post(
                        EXERCISES,
                        user.accessToken(),
                        Map.of("name", "Leg press", "equipment", "MACHINE", "weightRule", "AS_SHOWN", "weightStep", 5)))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void oneUserCantSeeAnothersExercises() {
        TestUser user = consentedUser(api);
        TestUser other = consentedUser(api);
        String id = exercise(api, user, "Leg press", "AS_SHOWN", "5").get("id").stringValue();

        assertThat(api.get(EXERCISES + "/" + id, other.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.body(api.get(EXERCISES, other.accessToken())).get("exercises"))
                .isEmpty();
    }

    private List<String> names(TestUser user, String query) {
        return strings(api.body(api.get(EXERCISES + query, user.accessToken())).get("exercises"), "name");
    }

    private static JsonNode byName(JsonNode exercises, String name) {
        return exercises
                .valueStream()
                .filter(e -> e.get("name").stringValue().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private static ExerciseProposer.Proposal proposal(
            String name,
            String equipment,
            String rule,
            String base,
            String step,
            List<String> primary,
            List<String> secondary) {
        return new ExerciseProposer.Proposal(
                name,
                Equipment.valueOf(equipment),
                WeightRule.valueOf(rule),
                base == null ? null : new BigDecimal(base),
                new BigDecimal(step),
                primary,
                secondary);
    }
}
