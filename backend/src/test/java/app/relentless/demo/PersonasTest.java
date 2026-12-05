package app.relentless.demo;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.logging.MeasurementTypeCatalog;
import app.relentless.sync.HealthConnectTypes;
import app.relentless.training.ExerciseCatalog;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The persona files (SPEC FR-ACC-12) hold together: every name they refer to is there, and each
 * one's training blocks fit its history whatever day it's built on.
 */
class PersonasTest {

    private final Personas personas = new Personas(JsonMapper.builder().build());

    PersonasTest() throws java.io.IOException {}

    @Test
    void everyPersonaReadsAndHasAName() {
        assertThat(personas.all()).isNotEmpty();
        personas.all().forEach(p -> assertThat(p.summary()).as(p.key()).isNotBlank());
    }

    @Test
    void theBlockUnderWayHasStartedAndHasWeeksLeftOnAnyDayItsBuilt() {
        LocalDate start = LocalDate.of(2026, 12, 1);
        for (Persona p : personas.all()) {
            for (int i = 0; i < 120; i++) {
                LocalDate origin = start.plusDays(i);
                TrainingPlan plan = new TrainingPlan(p, origin);
                assertThat(plan.fits()).as(p.key() + " built on " + origin).isTrue();
            }
        }
    }

    @Test
    void aLiveSessionFallsOnlyOnTheBlocksDaysAndOutsideBreaks() {
        for (Persona p : personas.all()) {
            if (p.training() == null) {
                continue;
            }
            LocalDate origin = LocalDate.of(2026, 12, 5);
            TrainingPlan plan = new TrainingPlan(p, origin);
            int live = 0;
            for (int i = 0; i < 28; i++) {
                LocalDate day = origin.plusDays(i);
                if (plan.trainsLive(day)) {
                    live++;
                    assertThat(p.training().current().days()).contains(day.getDayOfWeek());
                }
            }
            assertThat(live)
                    .as(p.key())
                    .isGreaterThan(2 * p.training().current().days().size());
            assertThat(plan.trainsLive(origin.minusDays(1))).isFalse();
            java.time.Instant[] times = plan.times(origin, ZoneId.of("Australia/Melbourne"));
            assertThat(times[1]).isAfter(times[0]);
        }
    }

    @Test
    void everythingAPersonaNamesIsThere() {
        ExerciseCatalog exercises = new ExerciseCatalog();
        MeasurementTypeCatalog measurements = new MeasurementTypeCatalog();
        HealthConnectTypes types = new HealthConnectTypes();
        Set<String> keys = personas.all().stream().map(Persona::key).collect(Collectors.toSet());
        for (Persona p : personas.all()) {
            List<String> goals = goals(p);
            p.milestonesOrEmpty().forEach(g -> assertThat(goals).as(p.key()).contains(g));
            p.habitsOrEmpty().forEach(h -> assertThat(goals).as(p.key()).contains(h.goal()));
            p.goalActionsOrEmpty().forEach(a -> assertThat(goals).as(p.key()).contains(a.goal()));
            p.readingsOrEmpty()
                    .forEach(r -> assertThat(measurements.find(r.typeKey()))
                            .as(p.key() + " " + r.typeKey())
                            .isPresent());
            if (p.device() != null) {
                p.device()
                        .readingsOrEmpty()
                        .forEach(r -> assertThat(types.find(r.type()))
                                .as(p.key() + " " + r.type())
                                .isPresent());
            }
            if (p.training() != null) {
                p.training()
                        .blocks()
                        .forEach(b -> b.sessions()
                                .forEach(s -> s.exercises()
                                        .forEach(l -> assertThat(exercises.find(l.catalogKey()))
                                                .as(p.key() + " " + l.catalogKey())
                                                .isPresent())));
            }
            if (p.manager() != null) {
                p.manager().peopleOrEmpty().forEach(s -> assertThat(keys).contains(s.persona()));
            }
        }
    }

    @Test
    void betweenThemTheyRecordEveryTypeAWatchPhoneOrScaleSendsThatIsStoredAsAMeasurement() {
        HealthConnectTypes types = new HealthConnectTypes();
        Set<String> recorded = personas.all().stream()
                .filter(p -> p.device() != null)
                .flatMap(p -> p.device().readingsOrEmpty().stream())
                .map(Persona.DeviceReading::type)
                .collect(Collectors.toSet());
        recorded.add("restingHeartRate");
        recorded.add("weight");
        List<String> missing = new ArrayList<>();
        types.storedAs(app.relentless.sync.StoredAs.MEASUREMENT).forEach(type -> {
            if (!recorded.contains(type.key()) && type.readBy(app.relentless.sync.Hub.HEALTH_CONNECT)) {
                missing.add(type.key());
            }
        });
        // Typed in by hand instead, as the tape measure is.
        missing.remove("waist");
        assertThat(missing).isEmpty();
    }

    private List<String> goals(Persona p) {
        List<String> names = new ArrayList<>();
        for (JsonNode section : p.sections()) {
            section.path("targets").forEach(t -> names.add(t.path("name").asString()));
        }
        return names;
    }
}
