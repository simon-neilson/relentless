package app.relentless.training;

import app.relentless.common.db.TransactionMemo;
import app.relentless.sessions.SessionCatalog;
import app.relentless.sessions.SessionRegistry;
import app.relentless.settings.SettingsService;
import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * The session overview every workout call returns (FR-TRN-07 to FR-TRN-15): each exercise's card
 * with its sets beside last time's, the suggestion for each open set, rests, pace against last
 * time, and once the session is finished its summary.
 */
@Component
class WorkoutOverview {

    private final WorkoutSessionRepository sessions;
    private final WorkoutExerciseRepository workoutExercises;
    private final SetEntryRepository sets;
    private final PersonalRecordRepository records;
    private final TemplateExerciseRepository templateExercises;
    private final ExerciseService exercises;
    private final BlockService blocks;
    private final TrainingHistory history;
    private final LearnedDefaults learned;
    private final List<Progression> progressions;
    private final SettingsService settings;
    private final SessionEnergy energy;
    private final GymUnits gymUnits;

    WorkoutOverview(
            WorkoutSessionRepository sessions,
            WorkoutExerciseRepository workoutExercises,
            SetEntryRepository sets,
            PersonalRecordRepository records,
            TemplateExerciseRepository templateExercises,
            ExerciseService exercises,
            BlockService blocks,
            TrainingHistory history,
            LearnedDefaults learned,
            List<Progression> progressions,
            SettingsService settings,
            SessionEnergy energy,
            GymUnits gymUnits) {
        this.gymUnits = gymUnits;
        this.sessions = sessions;
        this.workoutExercises = workoutExercises;
        this.sets = sets;
        this.records = records;
        this.templateExercises = templateExercises;
        this.exercises = exercises;
        this.blocks = blocks;
        this.history = history;
        this.learned = learned;
        this.progressions = progressions;
        this.settings = settings;
        this.energy = energy;
    }

    /**
     * The rest after a set (FR-TRN-27): the rest recorded with it, else the rest after the set before
     * it ({@code before}), which for set 1 is the session's planned rest from the block.
     */
    static int restAfter(Integer recorded, int before) {
        return recorded != null ? recorded : before;
    }

    /**
     * Whether an exercise's sets start with the Rest tick on (FR-TRN-10): the block's "Rest after
     * each set", and in a superset only for the group's last exercise, so A1 goes straight to B1.
     */
    static boolean restsByDefault(WorkoutExercise we) {
        return we.isRestAfter() && !we.isSupersetWithNext();
    }

    WorkoutApi.WorkoutView view(UUID userId, WorkoutSession session) {
        Inputs in = inputs(userId, session);
        Tally tally = new Tally();
        List<WorkoutApi.ExerciseView> cards = new ArrayList<>();
        for (WorkoutExercise we : in.exercises()) {
            cards.add(new Card(in, we, tally).build());
        }
        BigDecimal volume = TrainingMaths.kg(
                TrainingMaths.volume(in.logged().stream().map(SetEntry::figures).toList()));
        WorkoutSession previous = in.previous();
        BigDecimal previousVolume = previous == null ? null : TrainingMaths.kg(previous.getVolume());
        return new WorkoutApi.WorkoutView(
                session.getId(),
                session.getName(),
                session.getBlockId(),
                session.getWeekNo(),
                session.getSessionTemplateId(),
                session.getSessionTypeId(),
                session.getStatus(),
                session.getStartedAt(),
                session.getEndedAt(),
                session.getOccurredOn(),
                session.getNotes(),
                volume,
                previousVolume,
                previous == null ? null : previous.getId(),
                pace(TrainingMaths.pace(tally.headerPairs)),
                previousVolume != null && volume.compareTo(previousVolume) > 0,
                tally.setsDone,
                tally.setsPlanned,
                cards,
                session.isFinished() ? summary(userId, session, cards, previousVolume, volume, in.library()) : null,
                // Shown while it runs (FR-NOT-05).
                session.isFinished() ? List.of() : energy.prompts(userId, session.getSessionTypeId()));
    }

    /** Each exercise's learned step, sets and rests (FR-TRN-27), from sessions before this one. */
    Map<UUID, LearnedDefaults.Learned> learn(UUID userId, Set<UUID> exerciseIds, Instant before, UUID exclude) {
        WeightUnit gymDefault = gymUnits.gymDefault(userId);
        Map<UUID, WeightUnit> units = new HashMap<>();
        exercises.byId(userId, exerciseIds).forEach((id, e) -> units.put(id, e.unit(gymDefault)));
        return learned.learn(
                userId,
                exerciseIds,
                before,
                exclude,
                settings.value(userId, "training.learnStepMinSeen").intValue(),
                units);
    }

    /** Everything the overview reads, read once. */
    private record Inputs(
            WorkoutSession session,
            List<WorkoutExercise> exercises,
            List<SetEntry> logged,
            Map<UUID, Exercise> library,
            ExerciseService.Lookup lookup,
            WorkoutSession previous,
            Map<UUID, TrainingHistory.Occurrence> last,
            Map<UUID, TemplateExercise> templates,
            Map<UUID, LearnedDefaults.Learned> learnt,
            Progression progression,
            int dropReps,
            int fatigue,
            WeightUnit gymDefault) {

        TemplateExercise templateOf(WorkoutExercise we) {
            return we.getTemplateExerciseId() == null ? null : templates.get(we.getTemplateExerciseId());
        }

        List<SetEntry> setsOf(WorkoutExercise we) {
            return logged.stream()
                    .filter(s -> s.getWorkoutExerciseId().equals(we.getId()))
                    .toList();
        }
    }

    private Inputs inputs(UUID userId, WorkoutSession session) {
        List<WorkoutExercise> wes = workoutExercises.findBySessionIdOrderByOrdAsc(session.getId());
        Set<UUID> exerciseIds = wes.stream().map(WorkoutExercise::getExerciseId).collect(Collectors.toSet());
        Before before = session.isFinished()
                ? before(userId, session, exerciseIds)
                // While a session runs, logging a set changes nothing before it, and each set asks for
                // the overview twice (its suggestion, then the answer): read the past once.
                : TransactionMemo.getUntilChanged(
                        List.of("overview-before", userId, session.getId(), session.getStartedAt(), exerciseIds),
                        () -> before(userId, session, exerciseIds));
        WorkoutSession previous = before.previous();
        Map<UUID, TemplateExercise> templates = templateExercises
                .findAllById(wes.stream()
                        .map(WorkoutExercise::getTemplateExerciseId)
                        .filter(Objects::nonNull)
                        .toList())
                .stream()
                .collect(Collectors.toMap(TemplateExercise::getId, t -> t));
        return new Inputs(
                session,
                wes,
                sets.findBySessionIdOrderBySetNoAsc(session.getId()),
                exercises.byId(userId, exerciseIds),
                exercises.lookup(),
                previous,
                before.last(),
                templates,
                before.learnt(),
                progression(userId),
                settings.value(userId, "training.dropRepsThreshold").intValue(),
                // Switched off during a session: the weight never steps down on its own.
                settings.value(userId, "training.autoAdjust").booleanValue()
                        ? settings.value(userId, "training.fatigueRepDrop").intValue()
                        : 0,
                gymUnits.gymDefault(userId));
    }

    /** What the overview reads from the sessions before this one. */
    private record Before(
            WorkoutSession previous,
            Map<UUID, TrainingHistory.Occurrence> last,
            Map<UUID, LearnedDefaults.Learned> learnt) {}

    private Before before(UUID userId, WorkoutSession session, Set<UUID> exerciseIds) {
        WorkoutSession previous = previousOf(userId, session);
        return new Before(
                previous,
                history.lastOccurrences(userId, exerciseIds, session.getStartedAt(), session.getId(), previous),
                learn(userId, exerciseIds, session.getStartedAt(), session.getId()));
    }

    /** The session-wide figures the cards add up as they're built. */
    private static final class Tally {
        /** Today's sets paired with the previous same session's, for the header's pace. */
        final List<TrainingMaths.Pair> headerPairs = new ArrayList<>();

        int setsDone;
        int setsPlanned;
    }

    /** One exercise's card, built set by set. */
    private static final class Card {

        private final Inputs in;
        private final WorkoutExercise we;
        private final Tally tally;
        private final Exercise exercise;
        private final TemplateExercise template;
        private final TrainingHistory.Occurrence occurrence;
        private final LearnedDefaults.Learned known;

        /** The unit its weights are entered in; the step and suggestions are in it (FR-TRN-49). */
        private final WeightUnit unit;

        private final BigDecimal step;
        private final List<SetEntry> mine;

        /** Whether last time was the previous same session, whose sets the header's pace compares. */
        private final boolean fromPrevious;

        /** Last time's working sets, which today's working sets are compared with in turn. */
        private final List<SetEntry> lastWorking;

        private final List<TrainingMaths.Pair> pairs = new ArrayList<>();
        private int working;
        private Progression.Done earlier;
        private Progression.Suggestion earlierSuggested;

        Card(Inputs in, WorkoutExercise we, Tally tally) {
            this.in = in;
            this.we = we;
            this.tally = tally;
            this.exercise = in.library().get(we.getExerciseId());
            this.template = in.templateOf(we);
            this.occurrence = in.last().get(we.getExerciseId());
            this.known = in.learnt().getOrDefault(we.getExerciseId(), LearnedDefaults.Learned.NONE);
            this.unit = exercise.unit(in.gymDefault());
            this.step = known.step() != null ? known.step() : exercise.stepIn(unit);
            this.mine = in.setsOf(we);
            this.fromPrevious = occurrence != null
                    && in.previous() != null
                    && Objects.equals(
                            occurrence.session().getId(), in.previous().getId());
            this.lastWorking = occurrence == null ? List.of() : occurrence.working();
        }

        WorkoutApi.ExerciseView build() {
            int slots = Math.max(
                    we.getPlannedSets(),
                    mine.stream().mapToInt(SetEntry::getSetNo).max().orElse(0));
            List<WorkoutApi.SetView> rows = new ArrayList<>();
            // Set 1 rests for the planned rest; each later set as long as the set before it.
            int rest = we.getRestSeconds();
            // The Rest tick likewise: as logged, else as the set before, else the default (FR-TRN-10).
            boolean restDefault = restsByDefault(we);
            boolean off = !restDefault;
            for (int n = 1; n <= slots; n++) {
                SetEntry s = logged(n);
                rest = restAfter(s == null ? null : s.getRestSecondsActual(), rest);
                off = s == null ? off : s.isRestOff();
                rows.add(row(n, s, rest, off));
            }
            int counted = (int) mine.stream().filter(e -> e.getKind().counts()).count();
            // Warm-ups planned before the working sets aren't sets to beat (FR-TRN-20).
            tally.setsPlanned += Math.max(we.getPlannedSets() - we.getWarmupSets(), counted);
            return new WorkoutApi.ExerciseView(
                    we.getId(),
                    we.getOrd(),
                    exercise.getId(),
                    exercise.getName(),
                    exercise.getEquipment(),
                    exercise.getWeightRule(),
                    exercise.baseLoadIn(unit),
                    TrainingMaths.kg(step),
                    known.step() != null,
                    primaryMuscles(),
                    we.getRepMin(),
                    we.getRepMax(),
                    we.getRestSeconds(),
                    we.isSupersetWithNext(),
                    template != null && !template.getExerciseId().equals(we.getExerciseId()),
                    in.session().getSessionTemplateId() != null && we.getTemplateExerciseId() == null,
                    we.getPlannedSets(),
                    counted,
                    TrainingMaths.kg(TrainingMaths.volume(
                            mine.stream().map(SetEntry::figures).toList())),
                    occurrence == null
                            ? null
                            : TrainingMaths.kg(TrainingMaths.volume(occurrence.sets().stream()
                                    .map(SetEntry::figures)
                                    .toList())),
                    pace(TrainingMaths.pace(pairs)),
                    lastTime(),
                    rows,
                    exercise.getRecords(),
                    exercise.getUnit(),
                    template == null ? null : template.getDurationSeconds(),
                    template == null ? null : template.getDistanceMeters(),
                    template == null ? null : template.getCount(),
                    unit,
                    exercise.getNotes(),
                    exercise.barLoadIn(unit),
                    we.getWarmupSets(),
                    restDefault);
        }

        private SetEntry logged(int setNo) {
            return mine.stream().filter(e -> e.getSetNo() == setNo).findFirst().orElse(null);
        }

        /** Set {@code n}: what was logged, if anything, beside last time's counterpart and the suggestion. */
        private WorkoutApi.SetView row(int n, SetEntry s, int rest, boolean restOff) {
            // A set still to do is a warm-up when it's one planned before the working sets.
            boolean warm = s != null ? !s.getKind().counts() : n <= we.getWarmupSets();
            SetEntry counterpart = warm || working >= lastWorking.size() ? null : lastWorking.get(working);
            SetEntry basis =
                    counterpart != null ? counterpart : (warm || lastWorking.isEmpty() ? null : lastWorking.getLast());
            Progression.Suggestion suggestion = suggestion(s, warm, basis);
            if (!warm) {
                working++;
            }
            BigDecimal change = null;
            if (s != null && !warm && counterpart != null) {
                TrainingMaths.Pair pair = new TrainingMaths.Pair(s.figures(), counterpart.figures());
                pairs.add(pair);
                if (fromPrevious) {
                    tally.headerPairs.add(pair);
                }
                change = TrainingMaths.kg(
                        s.figures().volume().subtract(counterpart.figures().volume()));
            }
            if (s != null && !warm) {
                earlier = new Progression.Done(s.enteredIn(unit), s.getReps());
                earlierSuggested = suggestion;
                tally.setsDone++;
            }
            return setView(
                    n,
                    s,
                    warm ? SetKind.WARMUP : null,
                    rest,
                    restOff,
                    counterpart == null ? null : lastSet(working, counterpart),
                    change,
                    suggestion,
                    unit);
        }

        /** The suggestion's load is in the exercise's unit; the view gives it in kg too. */
        private static WorkoutApi.SetView setView(
                int n,
                SetEntry s,
                SetKind planned,
                int rest,
                boolean restOff,
                WorkoutApi.LastSet last,
                BigDecimal change,
                Progression.Suggestion suggestion,
                WeightUnit unit) {
            WorkoutApi.SuggestionView suggested = suggestion == null
                    ? null
                    : new WorkoutApi.SuggestionView(
                            TrainingMaths.exactKg(unit.toKg(suggestion.load())),
                            suggestion.reps(),
                            suggestion.basis(),
                            suggestion.load() == null ? null : TrainingMaths.kg(suggestion.load()));
            if (s == null) {
                return new WorkoutApi.SetView(
                        n, null, false, planned, null, null, null, null, null, "", null, rest, last, change, suggested,
                        null, null, null, null, null, null, null, null, restOff, null);
            }
            return new WorkoutApi.SetView(
                    n,
                    s.getId(),
                    true,
                    s.getKind(),
                    s.loadEnteredOrNull(),
                    s.loadCountedOrNull(),
                    s.getBodyweightUsed(),
                    s.repsOrNull(),
                    s.getRpe(),
                    s.getNotes(),
                    s.getCompletedAt(),
                    rest,
                    last,
                    change,
                    suggested,
                    s.getDurationSeconds(),
                    s.getDistanceMeters(),
                    s.getCount(),
                    s.getValue(),
                    s.enteredAmountOrNull(),
                    s.loadEnteredOrNull() == null ? null : s.getEnteredUnit(),
                    s.getHeartRateAvg(),
                    s.getHeartRateMax(),
                    restOff,
                    s.getVersion());
        }

        /**
         * The suggestion kept with a logged set, else the progression's from last time's set and the
         * sets before it today. Only weight and reps are suggested (FR-TRN-40); other sets aim for
         * their targets.
         */
        private Progression.Suggestion suggestion(SetEntry s, boolean warm, SetEntry basis) {
            if (s != null && s.getSuggestedLoad() != null) {
                return new Progression.Suggestion(
                        unit.fromKg(s.getSuggestedLoad(), 2), s.getSuggestedReps(), "LAST_TIME");
            }
            if (warm || !exercise.isWeightAndReps()) {
                return null;
            }
            return in.progression()
                    .suggest(new Progression.Input(
                            basis == null ? null : new Progression.Done(inUnit(basis), basis.getReps()),
                            earlier,
                            earlierSuggested,
                            step,
                            we.getRepMin(),
                            we.getRepMax(),
                            template == null ? null : unit.fromKg(template.getStartLoad(), 2),
                            exercise.getWeightRule() == WeightRule.BODYWEIGHT_MINUS,
                            in.dropReps(),
                            in.fatigue()));
        }

        /**
         * A set's entered weight in the exercise's unit: as typed when it was typed in it, otherwise
         * converted and rounded to the step, so a suggestion from a set in kg lands on a weight the
         * stack in pounds has (FR-TRN-49).
         */
        private BigDecimal inUnit(SetEntry set) {
            if (set.getEnteredUnit() == unit || step == null || step.signum() <= 0) {
                return set.enteredIn(unit);
            }
            BigDecimal converted = set.enteredIn(unit);
            return converted
                    .divide(step, 0, java.math.RoundingMode.HALF_UP)
                    .multiply(step)
                    .setScale(2, java.math.RoundingMode.HALF_EVEN);
        }

        private List<String> primaryMuscles() {
            return exercise.getMuscles().stream()
                    .filter(m -> m.role() == MuscleRole.PRIMARY)
                    .map(m -> in.lookup()
                            .muscle(m.muscleId())
                            .map(Muscle::getName)
                            .orElse(null))
                    .filter(Objects::nonNull)
                    .sorted()
                    .toList();
        }

        private List<WorkoutApi.LastSet> lastTime() {
            List<WorkoutApi.LastSet> lastTime = new ArrayList<>();
            if (occurrence != null) {
                int i = 0;
                for (SetEntry e : occurrence.sets()) {
                    lastTime.add(lastSet(++i, e));
                }
            }
            return lastTime;
        }
    }

    // --- The summary, once finished ---

    private WorkoutApi.Summary summary(
            UUID userId,
            WorkoutSession session,
            List<WorkoutApi.ExerciseView> cards,
            BigDecimal previousVolume,
            BigDecimal volume,
            Map<UUID, Exercise> library) {
        long minutes =
                Duration.between(session.getStartedAt(), session.getEndedAt()).toMinutes();
        List<SetEntry> logged = sets.findBySessionIdOrderBySetNoAsc(session.getId());
        SessionHeadlines.Totals quantities = SessionHeadlines.Totals.of(logged);
        SessionRegistry.Type type = energy.type(userId, session).orElse(null);
        // Where neither direction is better, there's nothing to compare (FR-TRN-40).
        boolean comparable = type == null || type.better() != SessionCatalog.Better.NEITHER;
        return new WorkoutApi.Summary(
                minutes,
                (int) cards.stream()
                        .mapToLong(WorkoutApi.ExerciseView::setsDone)
                        .sum(),
                comparable ? TrainingMaths.percent(TrainingMaths.change(volume, previousVolume)) : null,
                totalsByExercise(cards, library),
                recordsOf(session, library),
                session.getActiveKcal(),
                session.getKcalSource(),
                session.getActivityEntryId(),
                completesBlock(userId, session),
                new WorkoutApi.SetTotals(
                        quantities.seconds(), TrainingMaths.kg(quantities.meters()), quantities.count()),
                headline(userId, session, type, logged, minutes, comparable),
                session.getHeartRateAvg(),
                session.getHeartRateMax());
    }

    /** Each exercise's volume beside last time's, an exercise done twice counted once. */
    private static List<WorkoutApi.ExerciseTotal> totalsByExercise(
            List<WorkoutApi.ExerciseView> cards, Map<UUID, Exercise> library) {
        Map<UUID, BigDecimal[]> byExercise = new LinkedHashMap<>();
        for (WorkoutApi.ExerciseView card : cards) {
            BigDecimal[] totals =
                    byExercise.computeIfAbsent(card.exerciseId(), k -> new BigDecimal[] {BigDecimal.ZERO, null});
            totals[0] = totals[0].add(card.volume());
            if (totals[1] == null) {
                totals[1] = card.previousVolume();
            }
        }
        return byExercise.entrySet().stream()
                .map(e -> new WorkoutApi.ExerciseTotal(
                        e.getKey(),
                        library.get(e.getKey()).getName(),
                        e.getValue()[0],
                        e.getValue()[1],
                        TrainingMaths.percent(TrainingMaths.change(e.getValue()[0], e.getValue()[1]))))
                .toList();
    }

    private List<WorkoutApi.RecordView> recordsOf(WorkoutSession session, Map<UUID, Exercise> library) {
        return records.findBySessionId(session.getId()).stream()
                .sorted((a, b) -> a.getKind().compareTo(b.getKind()))
                .map(r -> new WorkoutApi.RecordView(
                        r.getKind(),
                        r.getExerciseId(),
                        r.getExerciseId() == null || !library.containsKey(r.getExerciseId())
                                ? null
                                : library.get(r.getExerciseId()).getName(),
                        TrainingMaths.kg(r.getValue()),
                        TrainingMaths.kg(r.getAtLoad()),
                        TrainingMaths.kg(r.getPreviousValue()),
                        r.getSetEntryId(),
                        r.getAchievedAt()))
                .toList();
    }

    /** Whether this was the last session of a block that's now complete. */
    private boolean completesBlock(UUID userId, WorkoutSession session) {
        return session.getBlockId() != null
                && blocks.all(userId).stream()
                        .filter(b -> Objects.equals(b.getId(), session.getBlockId()))
                        .anyMatch(b -> b.getStatus() == BlockStatus.COMPLETED
                                && Objects.equals(
                                        sessions.findByUserIdAndBlockIdAndStatusOrderByStartedAtAsc(
                                                        userId, b.getId(), WorkoutStatus.FINISHED)
                                                .getLast()
                                                .getId(),
                                        session.getId()));
    }

    /** The type's headline total for the session, beside the previous same session's (FR-TRN-40). */
    private WorkoutApi.SessionHeadline headline(
            UUID userId,
            WorkoutSession session,
            SessionRegistry.Type type,
            List<SetEntry> logged,
            long minutes,
            boolean comparable) {
        Optional<SessionCatalog.Total> total = SessionHeadlines.headline(type);
        if (total.isEmpty()) {
            return null;
        }
        Optional<BigDecimal> value = SessionHeadlines.value(total.get(), logged, minutes);
        if (value.isEmpty()) {
            return null;
        }
        BigDecimal previous = null;
        WorkoutSession before = comparable ? previousOf(userId, session) : null;
        if (before != null && before.getEndedAt() != null) {
            previous = SessionHeadlines.value(
                            total.get(),
                            sets.findBySessionIdOrderBySetNoAsc(before.getId()),
                            Duration.between(before.getStartedAt(), before.getEndedAt())
                                    .toMinutes())
                    .orElse(null);
        }
        return new WorkoutApi.SessionHeadline(
                total.get().key(),
                total.get().name(),
                total.get().unit(),
                value.get(),
                previous,
                comparable ? total.get().better().name() : SessionCatalog.Better.NEITHER.name());
    }

    private WorkoutSession previousOf(UUID userId, WorkoutSession session) {
        if (session.isFinished() && session.getPreviousSessionId() != null) {
            return sessions.findByIdAndUserId(session.getPreviousSessionId(), userId)
                    .orElse(null);
        }
        return history.previousSame(userId, session.getName(), session.getStartedAt(), session.getId())
                .orElse(null);
    }

    private Progression progression(UUID userId) {
        String key = settings.value(userId, "training.progression").stringValue();
        return progressions.stream()
                .filter(p -> p.key().equals(key))
                .findFirst()
                .orElseGet(() -> progressions.stream()
                        .filter(p -> p.key().equals("doubleProgression"))
                        .findFirst()
                        .orElseThrow());
    }

    private static WorkoutApi.LastSet lastSet(int setNo, SetEntry e) {
        return new WorkoutApi.LastSet(
                setNo,
                e.getKind(),
                e.loadEnteredOrNull(),
                e.loadCountedOrNull(),
                e.repsOrNull(),
                e.getDurationSeconds(),
                e.getDistanceMeters(),
                e.getCount(),
                e.getValue(),
                e.enteredAmountOrNull(),
                e.getEnteredUnit());
    }

    private static WorkoutApi.Pace pace(TrainingMaths.Pace pace) {
        return new WorkoutApi.Pace(
                TrainingMaths.kg(pace.today()), TrainingMaths.kg(pace.last()), TrainingMaths.percent(pace.change()));
    }
}
