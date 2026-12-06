package app.relentless.sessions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.sessions.SessionRegistry.SessionMetric;
import app.relentless.sessions.SessionRegistry.Type;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

/**
 * Session categories and types as data (FR-TRN-39): what an entry is, and what a metric means, come
 * from the registry alone. The same checks run against the starters and against a made-up set in
 * which every key, name and word is different, so a place that named an example would fail.
 */
class SessionRegistryTest {

    private static final SessionRegistry STARTER = SessionRegistry.of(SessionCatalog.starter());
    private static final SessionRegistry RENAMED = SessionRegistry.of(new SessionCatalog(
            new ClassPathResource("sessions/renamed-categories.yml"),
            new ClassPathResource("sessions/renamed-types.yml")));

    /**
     * One entry in both worlds.
     *
     * @param expected the type key it resolves to in that world, or null for no session
     * @param minutes whether its minutes are active minutes
     */
    private record Case(String word, boolean hub, boolean train, String expected, boolean minutes) {}

    private static void check(SessionRegistry registry, List<Case> cases) {
        for (Case c : cases) {
            Optional<Type> type = registry.resolve(null, c.word(), c.hub(), c.train());
            assertThat(type.map(Type::key).orElse(null)).as(c.word()).isEqualTo(c.expected());
            assertThat(registry.activeMinutes(type, c.word(), c.hub()))
                    .as(c.word())
                    .isEqualTo(c.minutes());
        }
    }

    @Test
    void anEntrysTypeComesFromTheRegistryWhateverItsNames() {
        // Typed, a type's word; typed, a word no type has; from a hub, a type's word, a walk, an unmapped
        // session and a breathing exercise; from Train with no word a type has; a typed word of a
        // category that isn't exercise.
        check(
                STARTER,
                List.of(
                        new Case("weights", false, false, "strength", true),
                        new Case("gardening", false, false, null, false),
                        new Case("running", true, false, "run", true),
                        new Case("walking", true, false, null, true),
                        new Case("underwater_hockey", true, false, "other_workout", true),
                        new Case("guided_breathing", true, false, null, false),
                        new Case("not_a_word_anyone_has", false, true, "strength", true),
                        new Case("study", false, false, "study", false)));
        check(
                RENAMED,
                List.of(
                        new Case("plonk", false, false, "brack", true),
                        new Case("gardening", false, false, null, false),
                        new Case("skerries", true, false, "skerry", true),
                        new Case("glide", true, false, null, true),
                        new Case("underwater_hockey", true, false, "wimble", true),
                        new Case("puff", true, false, null, false),
                        new Case("not_a_word_anyone_has", false, true, "brack", true),
                        new Case("nooking", false, false, "nook", false)));
    }

    @Test
    void anEntrysOwnTypeWinsOverItsWord() {
        List<Type> types = new ArrayList<>();
        SessionRegistry starter = STARTER;
        java.util.UUID id = java.util.UUID.randomUUID();
        for (Type t : starter.types()) {
            types.add(
                    t.key().equals("study")
                            ? new Type(
                                    id,
                                    t.key(),
                                    t.category(),
                                    t.name(),
                                    t.icon(),
                                    t.aliases(),
                                    t.setRecords(),
                                    t.totals(),
                                    t.headline(),
                                    t.better(),
                                    t.burnsEnergy(),
                                    t.exercise(),
                                    t.prompts(),
                                    false)
                            : t);
        }
        SessionRegistry registry = SessionRegistry.of(starter.categories(), types, SessionCatalog.starter());

        assertThat(registry.resolve(id, "weights", false, false).map(Type::key)).contains("study");
    }

    @Test
    void metricsResolveFromTheRegistryAndOlderNamesFromConfiguration() {
        for (SessionRegistry registry : List.of(STARTER, RENAMED)) {
            for (SessionMetric m : registry.metrics()) {
                assertThat(registry.metric(m.name())).as(m.name()).isPresent();
            }
            for (SessionCatalog.MetricName older : registry.olderNames()) {
                SessionMetric m = registry.metric(older.name()).orElseThrow();
                assertThat(m.label()).isEqualTo(older.label());
                assertThat(m.unit()).isEqualTo(older.unit());
            }
            assertThat(registry.metric(registry.attendance().orElseThrow())).isPresent();
        }
        SessionMetric tempo = RENAMED.metric("sessions.zorp.skerry.tempo").orElseThrow();
        assertThat(tempo.additive()).isFalse();
        assertThat(tempo.unit()).isEqualTo("min/km");
        assertThat(RENAMED.metric("sessions.zorp.days").orElseThrow().unit()).isEqualTo("days");
        // A type under another category, a category that doesn't exist, a total it doesn't have.
        assertThat(RENAMED.metric("sessions.quill.brack.count")).isEmpty();
        assertThat(RENAMED.metric("sessions.nope.count")).isEmpty();
        assertThat(RENAMED.metric("sessions.zorp.brack.reach_km")).isEmpty();
        assertThat(RENAMED.metric("zorps.count").orElseThrow().label()).isEqualTo("Zorps");
    }

    /** The lists in application.yml before categories, as fixture data. */
    private static final Set<String> OLD_WORKOUT = Set.of(
            "gym",
            "workout",
            "strength",
            "weights",
            "hiit",
            "class",
            "sport",
            "crossfit",
            "cardio",
            "calisthenics",
            "strength_training",
            "weightlifting",
            "traditional_strength_training",
            "functional_strength_training",
            "core_training",
            "cross_training",
            "mixed_cardio",
            "high_intensity_interval_training",
            "pilates",
            "yoga",
            "barre",
            "run",
            "running",
            "running_treadmill",
            "jog",
            "jogging",
            "cycle",
            "cycling",
            "biking",
            "biking_stationary",
            "ride",
            "spin",
            "swim",
            "swimming",
            "swimming_pool",
            "swimming_open_water",
            "rowing",
            "rowing_machine",
            "hike",
            "hiking",
            "elliptical",
            "stair_climbing",
            "stair_climbing_machine",
            "step_training",
            "jump_rope",
            "skipping",
            "dance",
            "dancing",
            "cardio_dance",
            "climbing",
            "rock_climbing",
            "skiing",
            "snowboarding",
            "skating",
            "ice_skating",
            "surfing",
            "paddling",
            "paddle_sports",
            "kayaking",
            "soccer",
            "football",
            "futsal",
            "australian_football",
            "american_football",
            "rugby",
            "touch_football",
            "basketball",
            "netball",
            "cricket",
            "hockey",
            "tennis",
            "squash",
            "badminton",
            "table_tennis",
            "pickleball",
            "racquetball",
            "volleyball",
            "handball",
            "baseball",
            "softball",
            "golf",
            "boxing",
            "kickboxing",
            "martial_arts",
            "wrestling",
            "gymnastics",
            "water_polo",
            "track_and_field");

    private static final Set<String> OLD_GYM = Set.of(
            "gym",
            "weights",
            "strength",
            "strength_training",
            "weightlifting",
            "traditional_strength_training",
            "functional_strength_training");
    private static final Set<String> OLD_RUN =
            Set.of("run", "running", "running_treadmill", "jog", "jogging", "trail_running", "treadmill_run");
    private static final Set<String> OLD_SPORT = Set.of(
            "sport",
            "soccer",
            "football",
            "futsal",
            "australian_football",
            "american_football",
            "rugby",
            "touch_football",
            "basketball",
            "netball",
            "cricket",
            "hockey",
            "ice_hockey",
            "field_hockey",
            "roller_hockey",
            "tennis",
            "squash",
            "badminton",
            "table_tennis",
            "pickleball",
            "racquetball",
            "volleyball",
            "beach_volleyball",
            "handball",
            "baseball",
            "softball",
            "golf",
            "water_polo",
            "frisbee_disc",
            "ultimate_frisbee",
            "lacrosse",
            "polo");
    private static final List<String> TEN = List.of(
            "trail_running",
            "treadmill_run",
            "ice_hockey",
            "field_hockey",
            "roller_hockey",
            "beach_volleyball",
            "frisbee_disc",
            "ultimate_frisbee",
            "lacrosse",
            "polo");

    @Test
    void theStartersReproduceTheOldListsSoNoFigureChanges() {
        Set<String> exercise = new HashSet<>();
        for (Type t : STARTER.types()) {
            if (t.countsAsExercise()) {
                exercise.addAll(t.aliases());
            }
        }
        Set<String> old = new HashSet<>(OLD_WORKOUT);
        old.addAll(OLD_RUN);
        old.addAll(OLD_SPORT);
        assertThat(exercise).isEqualTo(old);
        String gymDays = STARTER.metric("gym.days").orElseThrow().type().key();
        String runs = STARTER.metric("runs.count").orElseThrow().type().key();
        String sport = STARTER.metric("sport.minutes").orElseThrow().type().key();
        assertThat(STARTER.type(gymDays).orElseThrow().aliases()).containsExactlyInAnyOrderElementsOf(OLD_GYM);
        assertThat(STARTER.type(runs).orElseThrow().aliases()).containsExactlyInAnyOrderElementsOf(OLD_RUN);
        assertThat(STARTER.type(sport).orElseThrow().aliases()).containsExactlyInAnyOrderElementsOf(OLD_SPORT);
    }

    @Test
    void theTenWordsThatWereARunOrSportButNotAWorkoutNowCountAsWorkouts() {
        // The one change on purpose (FR-TRN-39): typed, these were a run or sport but not a workout.
        for (String word : TEN) {
            assertThat(OLD_WORKOUT).doesNotContain(word);
            Type type = STARTER.resolve(null, word, false, false).orElseThrow();
            assertThat(type.countsAsExercise()).as(word).isTrue();
            assertThat(STARTER.activeMinutes(Optional.of(type), word, false)).isTrue();
        }
    }

    @Test
    void aBadStarterFileStopsTheAppStarting() {
        String categories = """
                version: 1
                categories:
                  - {key: one, name: One, burnsEnergy: true, exercise: true}
                """;
        assertThatThrownBy(() -> catalog(categories, """
                        version: 1
                        types:
                          - {key: a, category: one, name: A, aliases: [same]}
                          - {key: b, category: one, name: B, aliases: [same]}
                        """)).hasMessageContaining("same");
        assertThatThrownBy(() -> catalog(categories, """
                        version: 1
                        types:
                          - key: a
                            category: one
                            name: A
                            totals: [{key: count, name: C, unit: x, from: minutes, report: SUM}]
                        """)).hasMessageContaining("count");
        assertThatThrownBy(() -> catalog(categories, """
                        version: 1
                        types:
                          - {key: a, category: two, name: A}
                        """)).hasMessageContaining("isn't a category");
        assertThatThrownBy(() -> catalog(categories, """
                        version: 1
                        types:
                          - {key: a, category: one, name: A}
                        metrics:
                          - {name: old.name, metric: sessions.one.nope.count}
                        """)).hasMessageContaining("old.name");
    }

    private static SessionCatalog catalog(String categories, String types) {
        return new SessionCatalog(
                new ByteArrayResource(categories.getBytes(StandardCharsets.UTF_8)),
                new ByteArrayResource(types.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Files that may still hold one of the words, and why. Nothing else in the backend's code may
     * hold a starter category's or type's key, or a type's other word, as a string.
     */
    private static final Set<String> ALLOWED = Set.of(
            // Train's entry word, until Train writes its type's id (INTEGRATION(M12), slice 4).
            "training/TrainingActivities.java",
            // Column headings in a person's own spreadsheet, not session types.
            "imports/Headers.java",
            "imports/Reconciler.java");

    @Test
    void setupOffersOnlyTheStartersMarkedForItAndAlwaysThePersonsOwn() {
        SessionCatalog starter = SessionCatalog.starter();
        for (SessionCatalog.CategorySeed c : starter.categories()) {
            assertThat(starter.offeredAtSetup(c.key())).as(c.key()).isEqualTo(c.setup());
            if (c.needs() != null) {
                assertThat(starter.setupNeeds().contains(c.needs())).as(c.key()).isEqualTo(c.setup());
            }
        }
        assertThat(starter.categories()).anyMatch(SessionCatalog.CategorySeed::setup);
        assertThat(starter.offeredAtSetup("a_category_of_their_own")).isNull();
    }

    @Test
    void noCodeNamesAStarterCategoryTypeOrWord() throws IOException {
        Set<String> words = new HashSet<>();
        SessionCatalog.starter().categories().forEach(c -> words.add(c.key()));
        for (SessionCatalog.TypeSeed t : SessionCatalog.starter().types()) {
            words.add(t.key());
            words.addAll(t.aliases());
        }
        Pattern literal = Pattern.compile("\"([a-z_]+)\"");
        Path root = Path.of("src/main/java/app/relentless");
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String relative = root.relativize(file).toString().replace('\\', '/');
                if (ALLOWED.contains(relative)) {
                    continue;
                }
                for (String line : Files.readAllLines(file)) {
                    String code = line.strip();
                    if (code.startsWith("*") || code.startsWith("//") || code.startsWith("/*")) {
                        continue;
                    }
                    Matcher m = literal.matcher(code);
                    while (m.find()) {
                        if (words.contains(m.group(1))) {
                            found.add(relative + ": " + m.group(1));
                        }
                    }
                }
            }
        }
        assertThat(found).isEmpty();
    }
}
