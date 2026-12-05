package app.relentless.sharing;

import app.relentless.context.targets.StatsTargets;
import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetService;
import app.relentless.goals.GoalsApi;
import app.relentless.goals.GoalsService;
import app.relentless.logging.MeasurementTypeService;
import app.relentless.logging.MeasurementTypesApi;
import app.relentless.sessions.SessionRegistry;
import app.relentless.stats.Metrics;
import app.relentless.training.SharedTraining;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which of a person's goals a manager may see (SPEC FR-SHR-05): measured goals whose metric reads
 * only what the share covers. Session figures of a shared category or its types, under their own or
 * older names; {@code training.*} when every session of weight and reps is of a shared type and, with
 * body measurements private, it reads no bodyweight; and the weight trend and tape measurements when
 * body measurements are shared. Habits and every other goal stay the person's. Runs bound to the
 * person.
 */
@Component
class SharedGoals {

    static final String WEIGHT = "weight";
    static final String TAPE_UNIT = "cm";

    private final GoalsService goals;
    private final TargetService targets;
    private final MeasurementTypeService measurementTypes;
    private final SharedTraining training;

    SharedGoals(
            GoalsService goals,
            TargetService targets,
            MeasurementTypeService measurementTypes,
            SharedTraining training) {
        this.goals = goals;
        this.targets = targets;
        this.measurementTypes = measurementTypes;
        this.training = training;
    }

    /** The shared goals and how each is going on the day, in the person's order. */
    @Transactional(propagation = Propagation.MANDATORY)
    List<GoalsApi.GoalProgress> progress(PersonReader.Scope scope, LocalDate today) {
        Set<String> tape = scope.body() ? tapeKeys(scope) : Set.of();
        return goals.progressBound(scope.personId(), today).goals().stream()
                .filter(g -> g.kind() == GoalsApi.GoalKind.MEASURED)
                .filter(g -> g.metric() != null && shared(scope, g.metric(), tape))
                .toList();
    }

    /**
     * The target of a shared goal counting sessions or days each week ("3 of 4"), the person's first
     * such; null with none.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    Integer weeklyTarget(PersonReader.Scope scope, LocalDate today) {
        Set<String> keys = scope.categoryKeys();
        return targets.goalsBound(scope.personId(), today).stream()
                .map(TargetService.Goal::target)
                .filter(t -> t.cadence() == TargetCadence.WEEKLY && t.value() != null)
                .filter(t -> sessionMetric(scope, t.metric())
                        .filter(m -> keys.contains(m.category().key()))
                        .filter(m ->
                                SessionRegistry.COUNT.equals(m.measure()) || SessionRegistry.DAYS.equals(m.measure()))
                        .isPresent())
                .map(t -> t.value().intValue())
                .findFirst()
                .orElse(null);
    }

    /** The person's tape measurements: their own types measured in centimetres, never a sensitive one. */
    Set<String> tapeKeys(PersonReader.Scope scope) {
        Set<String> keys = new HashSet<>();
        for (MeasurementTypesApi.MeasurementTypeView t :
                measurementTypes.listBound(scope.personId()).types()) {
            if (!t.sensitive()
                    && t.unit() != null
                    && TAPE_UNIT.equals(t.unit().strip().toLowerCase(Locale.ROOT))) {
                keys.add(t.key());
            }
        }
        return keys;
    }

    private boolean shared(PersonReader.Scope scope, String goalMetric, Set<String> tape) {
        String metric = StatsTargets.statsMetric(goalMetric).orElse(goalMetric);
        Optional<SessionRegistry.SessionMetric> session = sessionMetric(scope, goalMetric);
        if (session.isPresent()) {
            return scope.categoryKeys().contains(session.get().category().key());
        }
        if (metric.startsWith("training.")) {
            return training.trainingMetricShared(scope.personId(), metric, scope.typeIds(), scope.body());
        }
        if (!scope.body()) {
            return false;
        }
        return Metrics.measurementKey(metric)
                .map(key -> key.equals(WEIGHT) || tape.contains(key))
                .orElse(false);
    }

    /** A session figure under its own or an older name, or a target's key for one ("training_sessions"). */
    private static Optional<SessionRegistry.SessionMetric> sessionMetric(PersonReader.Scope scope, String metric) {
        return scope.registry().metric(StatsTargets.statsMetric(metric).orElse(metric));
    }
}
