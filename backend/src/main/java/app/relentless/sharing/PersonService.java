package app.relentless.sharing;

import app.relentless.goals.GoalsApi;
import app.relentless.sessions.SessionRegistry;
import app.relentless.stats.StatsApi;
import app.relentless.stats.StatsService;
import app.relentless.training.ReportApi;
import app.relentless.training.SharedTraining;
import app.relentless.training.TrainingMaths;
import app.relentless.training.WorkoutApi;
import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A person's page, for the manager they share with (SPEC FR-SHR-06): Overview, Sessions,
 * Exercises, Plan and Body. Each request opens the share through {@link PersonReader}, which checks
 * it bound to the person and records the look, and reads only what the share covers (FR-SHR-05,
 * FR-SHR-07).
 */
@Service
public class PersonService {

    static final int WEEKS = 8;
    static final int LATEST_RECORDS = 5;
    static final int MAX_SESSION_DAYS = 400;
    static final Set<Integer> BODY_WINDOWS = Set.of(30, 90, 180, 365);

    private final PersonReader reader;
    private final SharedTraining training;
    private final SharedGoals goals;
    private final StatsService stats;

    PersonService(PersonReader reader, SharedTraining training, SharedGoals goals, StatsService stats) {
        this.reader = reader;
        this.training = training;
        this.goals = goals;
        this.stats = stats;
    }

    @Transactional
    public PersonApi.PersonOverview overview(UUID managerId, UUID shareId) {
        PersonReader.Scope scope = reader.open(managerId, shareId, "overview");
        UUID person = scope.personId();
        SharedTraining.Week week = training.thisWeek(person);
        LocalDate firstWeek = week.start().minusWeeks(WEEKS - 1L);
        List<SharedTraining.SharedSession> recent =
                training.sessionList(person, scope.typeIds(), firstWeek, week.today(), scope.body());
        List<PersonApi.PersonWeekCount> weeks = new ArrayList<>();
        for (int i = 0; i < WEEKS; i++) {
            LocalDate start = firstWeek.plusWeeks(i);
            LocalDate end = start.plusDays(6);
            int count = (int) recent.stream()
                    .filter(s -> !s.day().isBefore(start) && !s.day().isAfter(end))
                    .count();
            weeks.add(new PersonApi.PersonWeekCount(start, count));
        }
        List<PersonApi.PersonSessionItem> thisWeek = recent.stream()
                .filter(s -> !s.day().isBefore(week.start()))
                .map(s -> item(s, scope))
                .toList();
        return new PersonApi.PersonOverview(
                scope.header(),
                goals.progress(scope, week.today()).stream()
                        .map(PersonService::goal)
                        .toList(),
                week.start(),
                week.today(),
                thisWeek,
                weeks,
                goals.weeklyTarget(scope, week.today()),
                records(training.latestRecords(person, scope.typeIds(), LATEST_RECORDS * 2), scope).stream()
                        .limit(LATEST_RECORDS)
                        .toList(),
                training.plan(person, scope.typeIds())
                        .map(grid -> block(plan(grid, scope)))
                        .orElse(null),
                training.gymUnit(person));
    }

    @Transactional
    public PersonApi.PersonSessions sessions(UUID managerId, UUID shareId, LocalDate from, LocalDate to) {
        PersonReader.Scope scope = reader.open(managerId, shareId, "sessions");
        LocalDate today = training.thisWeek(scope.personId()).today();
        LocalDate end = to == null ? today : to;
        LocalDate start = from == null ? end.minusWeeks(12) : from;
        if (start.isAfter(end) || ChronoUnit.DAYS.between(start, end) > MAX_SESSION_DAYS) {
            throw ShareService.problem(
                    HttpStatus.BAD_REQUEST, "Choose dates in order, at most " + MAX_SESSION_DAYS + " days apart.");
        }
        return new PersonApi.PersonSessions(
                start,
                end,
                training.sessionList(scope.personId(), scope.typeIds(), start, end, scope.body()).stream()
                        .map(s -> item(s, scope))
                        .toList(),
                training.gymUnit(scope.personId()));
    }

    @Transactional
    public PersonApi.PersonSession session(UUID managerId, UUID shareId, UUID sessionId) {
        PersonReader.Scope scope = reader.open(managerId, shareId, "session");
        UUID person = scope.personId();
        WorkoutApi.WorkoutView view = training.session(person, sessionId, scope.typeIds())
                .orElseThrow(() -> ShareService.problem(HttpStatus.NOT_FOUND, "No such session."));
        Map<UUID, SharedTraining.ExerciseRef> refs = training.exerciseRefs(
                person,
                view.exercises().stream()
                        .map(WorkoutApi.ExerciseView::exerciseId)
                        .toList());
        boolean leftOut = false;
        List<PersonApi.PersonSessionExercise> exercises = new ArrayList<>();
        BigDecimal kept = BigDecimal.ZERO;
        for (WorkoutApi.ExerciseView e : view.exercises()) {
            boolean hide = hidden(countsBodyweight(refs, e), scope);
            List<PersonApi.PersonSet> sets = e.sets().stream()
                    .filter(WorkoutApi.SetView::done)
                    .map(s -> set(s, hide))
                    .toList();
            if (sets.isEmpty()) {
                continue;
            }
            leftOut |= hide;
            if (!hide && e.volume() != null) {
                kept = kept.add(e.volume());
            }
            exercises.add(new PersonApi.PersonSessionExercise(
                    e.exerciseId(),
                    e.name(),
                    e.weightRule(),
                    e.records(),
                    e.unit(),
                    hide ? null : e.volume(),
                    hide ? null : e.previousVolume(),
                    hide,
                    sets,
                    e.weightUnit()));
        }
        boolean volumeLeftOut = leftOut;
        BigDecimal volume = leftOut ? TrainingMaths.kg(kept) : view.volume();
        BigDecimal previous = leftOut ? null : view.previousVolume();
        WorkoutApi.Summary summary = view.summary();
        WorkoutApi.SessionHeadline headline = summary == null ? null : summary.headline();
        String type = typeName(scope, view.sessionTypeId());
        WeightUnit gym = training.gymUnit(person);
        PersonApi.PersonSessionItem item = new PersonApi.PersonSessionItem(
                view.id(),
                view.occurredOn(),
                view.name(),
                type,
                view.startedAt(),
                view.endedAt(),
                view.weekNo(),
                volume,
                previous,
                leftOut);
        List<PersonApi.PersonRecord> records = summary == null
                ? List.of()
                : summary.records().stream()
                        .filter(r -> !hidden(
                                r.exerciseId() == null ? volumeLeftOut : bodyweightExercise(refs, r.exerciseId()),
                                scope))
                        .map(r -> new PersonApi.PersonRecord(
                                r.kind(),
                                r.exerciseId(),
                                r.exerciseName(),
                                r.value(),
                                r.atLoad(),
                                r.previousValue(),
                                r.achievedAt(),
                                view.id(),
                                r.exerciseId() != null && refs.containsKey(r.exerciseId())
                                        ? refs.get(r.exerciseId()).weightUnit()
                                        : gym))
                        .toList();
        return new PersonApi.PersonSession(
                item,
                leftOut ? null : summary == null ? null : summary.percentChange(),
                headline == null
                        ? null
                        : new PersonApi.PersonHeadline(
                                headline.name(), headline.unit(), headline.value(), headline.previousValue()),
                exercises,
                records,
                gym);
    }

    @Transactional
    public PersonApi.PersonExercises exercises(UUID managerId, UUID shareId) {
        PersonReader.Scope scope = reader.open(managerId, shareId, "exercises");
        UUID person = scope.personId();
        List<ReportApi.ExerciseSummary> found =
                training.exercises(person, scope.typeIds()).exercises();
        Map<UUID, SharedTraining.ExerciseRef> refs = training.exerciseRefs(
                person,
                found.stream().map(ReportApi.ExerciseSummary::exerciseId).toList());
        return new PersonApi.PersonExercises(found.stream()
                .filter(e -> refs.containsKey(e.exerciseId()))
                .map(e -> {
                    SharedTraining.ExerciseRef ref = refs.get(e.exerciseId());
                    boolean hide = hidden(ref.countsBodyweight(), scope);
                    return new PersonApi.PersonExerciseItem(
                            e.exerciseId(),
                            ref.name(),
                            e.sessions(),
                            e.sets(),
                            e.firstDone(),
                            e.lastDone(),
                            e.lastBest() == null ? null : bestSet(e.lastBest(), hide),
                            hide ? null : e.heaviestLoad(),
                            hide,
                            ref.weightUnit());
                })
                .toList());
    }

    @Transactional
    public PersonApi.PersonExercise exercise(UUID managerId, UUID shareId, UUID exerciseId) {
        PersonReader.Scope scope = reader.open(managerId, shareId, "exercise");
        ReportApi.ExerciseReport report = training.exercise(scope.personId(), exerciseId, scope.typeIds())
                .orElseThrow(() -> ShareService.problem(HttpStatus.NOT_FOUND, "No such exercise."));
        boolean hide = hidden(report.weightRule().needsBodyweight(), scope);
        ReportApi.ExerciseRecords r = report.records();
        return new PersonApi.PersonExercise(
                report.exerciseId(),
                report.name(),
                report.weightRule(),
                report.quantities(),
                report.history().stream()
                        .map(h -> new PersonApi.PersonExerciseSession(
                                h.workoutId(),
                                h.occurredOn(),
                                h.sessionName(),
                                h.weekNo(),
                                h.sets().stream().map(s -> set(s, hide)).toList(),
                                hide ? null : h.topLoad(),
                                hide ? null : h.bestE1rm(),
                                hide ? null : h.volume()))
                        .toList(),
                hide
                        ? List.of()
                        : report.bestSets().stream().map(b -> bestSet(b, false)).toList(),
                hide
                        ? null
                        : new PersonApi.PersonExerciseRecords(
                                r.heaviestLoad(),
                                r.bestE1rm(),
                                r.bestVolume(),
                                r.mostRepsAtLoad().stream()
                                        .map(m -> new PersonApi.PersonRepsAtLoad(
                                                m.load(), m.reps(), m.occurredOn(), m.workoutId()))
                                        .toList(),
                                r.heaviestSet() == null ? null : bestSet(r.heaviestSet(), false),
                                r.bestE1rmSet() == null ? null : bestSet(r.bestE1rmSet(), false),
                                r.bestVolumeWorkoutId(),
                                r.bestVolumeOn()),
                hide ? 0 : report.stallWeeks(),
                hide,
                report.weightUnit());
    }

    @Transactional
    public PersonApi.PersonPlan plan(UUID managerId, UUID shareId) {
        PersonReader.Scope scope = reader.open(managerId, shareId, "plan");
        return training.plan(scope.personId(), scope.typeIds())
                .map(grid -> plan(grid, scope))
                .orElseThrow(() -> ShareService.problem(HttpStatus.NOT_FOUND, "No plan running."));
    }

    @Transactional
    public PersonApi.PersonBody body(UUID managerId, UUID shareId, Integer days) {
        int window = days == null ? 90 : days;
        if (!BODY_WINDOWS.contains(window)) {
            throw ShareService.problem(HttpStatus.BAD_REQUEST, "Choose 30, 90, 180 or 365 days.");
        }
        PersonReader.Scope scope = reader.open(managerId, shareId, "body");
        if (!scope.body()) {
            throw ShareService.problem(HttpStatus.NOT_FOUND, "Body measurements aren't shared.");
        }
        List<String> tape = goals.tapeKeys(scope).stream().sorted().toList();
        List<String> metrics = new ArrayList<>();
        metrics.add("weight.trend");
        tape.forEach(key -> metrics.add("measurement." + key));
        PersonApi.PersonTrend weight = null;
        List<PersonApi.PersonTrend> measurements = new ArrayList<>();
        for (StatsApi.TrendResponse t : stats.trendsBound(scope.personId(), metrics, "last:" + window)) {
            if (t.series().stream().noneMatch(p -> p.value() != null)) {
                continue;
            }
            String key = t.metric().equals("weight.trend")
                    ? SharedGoals.WEIGHT
                    : t.metric().substring("measurement.".length());
            PersonApi.PersonTrend trend = new PersonApi.PersonTrend(
                    key,
                    t.label(),
                    t.unit(),
                    t.latest(),
                    t.change(),
                    t.series().stream()
                            .map(p -> new PersonApi.PersonPoint(p.date(), p.value(), p.trend()))
                            .toList());
            if (key.equals(SharedGoals.WEIGHT)) {
                weight = trend;
            } else {
                measurements.add(trend);
            }
        }
        return new PersonApi.PersonBody(window, weight, measurements);
    }

    // ---- Mapping -------------------------------------------------------------------------------

    /** Hidden when it counts bodyweight and body measurements aren't shared (FR-SHR-05). */
    private static boolean hidden(boolean countsBodyweight, PersonReader.Scope scope) {
        return countsBodyweight && !scope.body();
    }

    private static boolean countsBodyweight(Map<UUID, SharedTraining.ExerciseRef> refs, WorkoutApi.ExerciseView e) {
        return e.weightRule().needsBodyweight() || bodyweightExercise(refs, e.exerciseId());
    }

    private static boolean bodyweightExercise(Map<UUID, SharedTraining.ExerciseRef> refs, UUID exerciseId) {
        SharedTraining.ExerciseRef ref = refs.get(exerciseId);
        return ref != null && ref.countsBodyweight();
    }

    private static String typeName(PersonReader.Scope scope, UUID typeId) {
        if (typeId == null) {
            return null;
        }
        return scope.registry().types().stream()
                .filter(t -> typeId.equals(t.id()))
                .map(SessionRegistry.Type::name)
                .findFirst()
                .orElse(null);
    }

    private static PersonApi.PersonSessionItem item(SharedTraining.SharedSession s, PersonReader.Scope scope) {
        return new PersonApi.PersonSessionItem(
                s.id(),
                s.day(),
                s.name(),
                typeName(scope, s.typeId()),
                s.startedAt(),
                s.endedAt(),
                s.weekNo(),
                s.volume(),
                s.previousVolume(),
                s.bodyweightLeftOut());
    }

    private static PersonApi.PersonSet set(WorkoutApi.SetView s, boolean hide) {
        return new PersonApi.PersonSet(
                s.setNo(),
                s.kind(),
                s.loadEntered(),
                hide ? null : s.loadCounted(),
                s.reps(),
                s.durationSeconds(),
                s.distanceMeters(),
                s.count(),
                s.value(),
                s.enteredAmount(),
                s.enteredUnit());
    }

    private static PersonApi.PersonSet set(ReportApi.HistorySet s, boolean hide) {
        return new PersonApi.PersonSet(
                s.setNo(),
                s.kind(),
                s.loadEntered(),
                hide ? null : s.loadCounted(),
                s.reps(),
                s.durationSeconds(),
                s.distanceMeters(),
                s.count(),
                s.value(),
                s.enteredAmount(),
                s.enteredUnit());
    }

    private static PersonApi.PersonBestSet bestSet(ReportApi.BestSet b, boolean hide) {
        return new PersonApi.PersonBestSet(
                b.occurredOn(),
                b.loadEntered(),
                hide ? null : b.loadCounted(),
                b.reps(),
                hide ? null : b.e1rm(),
                b.workoutId(),
                b.enteredAmount(),
                b.enteredUnit());
    }

    private static List<PersonApi.PersonRecord> records(
            List<SharedTraining.SharedRecord> found, PersonReader.Scope scope) {
        return found.stream()
                .filter(r -> !hidden(r.bodyweight(), scope))
                .map(r -> new PersonApi.PersonRecord(
                        r.kind(),
                        r.exerciseId(),
                        r.exerciseName(),
                        r.value(),
                        r.atLoad(),
                        r.previousValue(),
                        r.achievedAt(),
                        r.sessionId(),
                        r.weightUnit()))
                .toList();
    }

    private static PersonApi.PersonGoal goal(GoalsApi.GoalProgress g) {
        GoalsApi.GoalMilestones m = g.milestones();
        return new PersonApi.PersonGoal(
                g.id(),
                g.name(),
                g.metric(),
                g.comparator(),
                g.target(),
                g.targetHigh(),
                g.unit(),
                g.cadence(),
                g.value(),
                g.status(),
                g.severity(),
                g.progress(),
                g.periodFrom(),
                g.periodTo(),
                g.expected(),
                g.start(),
                g.startedOn(),
                g.due(),
                g.neededPerWeek(),
                g.history(),
                m == null
                        ? null
                        : new PersonApi.PersonMilestones(
                                m.count(),
                                m.reached(),
                                m.next(),
                                m.nextProgress(),
                                m.toGo(),
                                m.items().stream()
                                        .map(i -> new PersonApi.PersonMilestone(
                                                i.number(), i.value(), i.due(), i.state(), i.reachedOn(), i.last()))
                                        .toList()));
    }

    /**
     * The grid as the manager sees it: its shared sessions alone, and without body measurements, the
     * exercises that count bodyweight left out of every volume. Totals are worked out again from what
     * is shown.
     */
    private PersonApi.PersonPlan plan(ReportApi.BlockGrid grid, PersonReader.Scope scope) {
        Set<UUID> exerciseIds = grid.sessions().stream()
                .flatMap(s -> s.exercises().stream())
                .map(ReportApi.GridExercise::exerciseId)
                .collect(Collectors.toSet());
        Map<UUID, SharedTraining.ExerciseRef> refs =
                scope.body() ? Map.of() : training.exerciseRefs(scope.personId(), exerciseIds);
        boolean leftOutAny = false;
        List<PersonApi.PersonPlanSession> sessions = new ArrayList<>();
        for (ReportApi.GridSession s : grid.sessions()) {
            Map<Integer, BigDecimal> less = new HashMap<>();
            List<PersonApi.PersonPlanExercise> exercises = new ArrayList<>();
            for (ReportApi.GridExercise e : s.exercises()) {
                boolean hide = hidden(bodyweightExercise(refs, e.exerciseId()), scope);
                List<PersonApi.PersonPlanExerciseCell> cells = new ArrayList<>();
                for (ReportApi.GridExerciseCell c : e.cells()) {
                    if (hide && !c.sets().isEmpty()) {
                        less.merge(c.week(), c.volume() == null ? BigDecimal.ZERO : c.volume(), BigDecimal::add);
                    }
                    cells.add(new PersonApi.PersonPlanExerciseCell(
                            c.week(),
                            c.sets().stream()
                                    .map(set -> new PersonApi.PersonPlanSet(
                                            set.loadEntered(),
                                            set.reps(),
                                            set.kind(),
                                            set.enteredAmount(),
                                            set.enteredUnit()))
                                    .toList(),
                            hide ? null : c.volume(),
                            hide ? null : c.previousVolume(),
                            hide ? null : c.percentChange()));
                }
                leftOutAny |= hide;
                exercises.add(new PersonApi.PersonPlanExercise(e.exerciseId(), e.name(), hide, cells));
            }
            List<PersonApi.PersonPlanCell> cells = new ArrayList<>();
            for (ReportApi.GridCell c : s.cells()) {
                BigDecimal leftOut = less.get(c.week());
                boolean adjusted = leftOut != null;
                BigDecimal volume = c.volume();
                if (adjusted && volume != null) {
                    volume = TrainingMaths.kg(volume.subtract(leftOut));
                }
                BigDecimal previous = adjusted ? null : c.previousVolume();
                cells.add(new PersonApi.PersonPlanCell(
                        c.week(),
                        c.status(),
                        c.workoutId(),
                        c.occurredOn(),
                        volume,
                        previous,
                        adjusted ? null : c.percentChange()));
            }
            sessions.add(new PersonApi.PersonPlanSession(s.sessionTemplateId(), s.name(), cells, exercises));
        }
        List<PersonApi.PersonPlanWeek> weeks = new ArrayList<>();
        BigDecimal blockVolume = BigDecimal.ZERO;
        int done = 0;
        for (int week = 1; week <= grid.weeks(); week++) {
            final int w = week;
            List<PersonApi.PersonPlanCell> inWeek = sessions.stream()
                    .flatMap(s -> s.cells().stream())
                    .filter(c -> c.week() == w)
                    .toList();
            BigDecimal volume = TrainingMaths.kg(inWeek.stream()
                    .map(PersonApi.PersonPlanCell::volume)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add));
            List<BigDecimal> previous = inWeek.stream()
                    .filter(c -> c.volume() != null)
                    .map(PersonApi.PersonPlanCell::previousVolume)
                    .toList();
            BigDecimal previousVolume = previous.isEmpty() || previous.contains(null)
                    ? null
                    : TrainingMaths.kg(previous.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
            int sessionsDone = (int) inWeek.stream()
                    .filter(c -> c.status() == ReportApi.CellStatus.DONE)
                    .count();
            done += sessionsDone;
            blockVolume = blockVolume.add(volume);
            weeks.add(new PersonApi.PersonPlanWeek(
                    week,
                    volume,
                    previousVolume,
                    TrainingMaths.percent(TrainingMaths.change(volume, previousVolume)),
                    sessionsDone,
                    sessions.size()));
        }
        return new PersonApi.PersonPlan(
                grid.blockId(),
                grid.name(),
                grid.weeks(),
                sessions,
                weeks,
                TrainingMaths.kg(blockVolume),
                done,
                sessions.size() * grid.weeks(),
                leftOutAny,
                training.gymUnit(scope.personId()));
    }

    /** Where the block is: the week of the next session still to do. */
    private static PersonApi.PersonBlock block(PersonApi.PersonPlan plan) {
        int week = plan.weeks();
        for (PersonApi.PersonPlanWeek w : plan.weekTotals()) {
            if (w.sessionsDone() < w.sessionsPlanned()) {
                week = w.week();
                break;
            }
        }
        return new PersonApi.PersonBlock(
                plan.blockId(), plan.name(), week, plan.weeks(), plan.sessionsDone(), plan.sessionsPlanned());
    }
}
