package app.relentless.training;

import static app.relentless.training.TrainingProblems.problem;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.settings.SettingsService;
import app.relentless.training.HistoryImportApi.HistoryBlockOutcome;
import app.relentless.training.HistoryImportApi.HistoryExerciseSource;
import app.relentless.training.HistoryImportApi.HistoryImportBlock;
import app.relentless.training.HistoryImportApi.HistoryImportBlockResult;
import app.relentless.training.HistoryImportApi.HistoryImportExercise;
import app.relentless.training.HistoryImportApi.HistoryImportExerciseResult;
import app.relentless.training.HistoryImportApi.HistoryImportFile;
import app.relentless.training.HistoryImportApi.HistoryImportResult;
import app.relentless.training.HistoryImportApi.HistoryImportSet;
import app.relentless.training.HistoryImportApi.HistoryImportTemplate;
import app.relentless.training.HistoryImportApi.HistoryImportTemplateExercise;
import app.relentless.training.HistoryImportApi.HistoryImportWorkout;
import app.relentless.training.HistoryImportApi.HistoryImportWorkoutExercise;
import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Loads past training from a file (FR-TRN-26): the exercises it uses, its finished blocks, and the
 * sessions done in them with every set, on the days they were done. Sessions go in as finished, so
 * volume, records and calories are worked out as for any other, oldest first, and the coach
 * estimates their burns afterwards (FR-TRN-14).
 */
@Service
public class HistoryImportService {

    static final LocalTime DEFAULT_START = LocalTime.of(17, 30);
    static final int DEFAULT_MINUTES = 60;
    static final BigDecimal DEFAULT_STEP = new BigDecimal("2.5");

    /** Between two sessions on the same day. */
    private static final Duration BETWEEN_SESSIONS = Duration.ofMinutes(15);

    private final ExerciseRepository exerciseRepository;
    private final ExerciseService exercises;
    private final ExerciseCatalog catalog;
    private final BlockRepository blocks;
    private final WorkoutSessionRepository sessions;
    private final WorkoutExerciseRepository workoutExercises;
    private final SetEntryRepository sets;
    private final WorkoutLogChanges workouts;
    private final Bodyweights bodyweights;
    private final WatchSessions watch;
    private final SettingsService settings;
    private final UserCalendar calendar;
    private final ConsentService consents;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;

    HistoryImportService(
            ExerciseRepository exerciseRepository,
            ExerciseService exercises,
            ExerciseCatalog catalog,
            BlockRepository blocks,
            WorkoutSessionRepository sessions,
            WorkoutExerciseRepository workoutExercises,
            SetEntryRepository sets,
            WorkoutLogChanges workouts,
            Bodyweights bodyweights,
            WatchSessions watch,
            SettingsService settings,
            UserCalendar calendar,
            ConsentService consents,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions) {
        this.exerciseRepository = exerciseRepository;
        this.exercises = exercises;
        this.catalog = catalog;
        this.blocks = blocks;
        this.sessions = sessions;
        this.workoutExercises = workoutExercises;
        this.sets = sets;
        this.workouts = workouts;
        this.bodyweights = bodyweights;
        this.watch = watch;
        this.settings = settings;
        this.calendar = calendar;
        this.consents = consents;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
    }

    /**
     * Loads the file, or with {@code dryRun} only says what it would add. New exercises are added
     * first, since the coach proposes their muscles and rule outside any database transaction; the
     * rest goes in together or not at all.
     */
    public HistoryImportResult load(UUID userId, HistoryImportFile file, boolean dryRun) {
        Plan plan = transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            requireHealthDataConsent(userId);
            check(file, calendar.today(userId));
            return plan(userId, file);
        });
        if (dryRun) {
            return plan.result(true, plan.sessionsAdded() + plan.lengthened());
        }
        Map<String, HistoryImportExercise> byName = new HashMap<>();
        file.exercises().forEach(e -> byName.put(ExerciseService.normal(e.name()), e));
        List<String> proposed = new ArrayList<>();
        for (HistoryImportExerciseResult e : plan.exercises()) {
            if (e.source() != HistoryExerciseSource.NEW) {
                continue;
            }
            HistoryImportExercise given = byName.get(ExerciseService.normal(e.name()));
            if (given.described()) {
                exercises.create(userId, described(given, plan.muscles()));
            } else {
                proposed.add(e.name());
            }
        }
        if (!proposed.isEmpty()) {
            List<ExerciseApi.ImportSession> groups = new ArrayList<>();
            for (int i = 0; i < proposed.size(); i += 30) {
                groups.add(new ExerciseApi.ImportSession(
                        "Training history", proposed.subList(i, Math.min(proposed.size(), i + 30))));
            }
            exercises.importFromGrid(userId, new ExerciseApi.ImportExercisesRequest(groups));
        }
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            int pending = write(userId, file, plan);
            return plan.result(false, pending);
        });
    }

    /** A new exercise as the file describes it, added as reviewed. */
    private static ExerciseApi.CreateExerciseRequest described(HistoryImportExercise e, Map<String, UUID> muscles) {
        List<ExerciseApi.MuscleAssignment> assigned = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (String key : Optional.ofNullable(e.primaryMuscles()).orElse(List.of())) {
            UUID id = muscles.get(key);
            if (seen.add(id)) {
                assigned.add(new ExerciseApi.MuscleAssignment(id, MuscleRole.PRIMARY));
            }
        }
        for (String key : Optional.ofNullable(e.secondaryMuscles()).orElse(List.of())) {
            UUID id = muscles.get(key);
            if (seen.add(id)) {
                assigned.add(new ExerciseApi.MuscleAssignment(id, MuscleRole.SECONDARY));
            }
        }
        return new ExerciseApi.CreateExerciseRequest(
                e.name().strip(),
                e.aliases(),
                e.equipment(),
                e.weightRule(),
                e.baseLoad(),
                e.weightStep() == null ? DEFAULT_STEP : e.weightStep(),
                null,
                e.notes(),
                assigned,
                SetRecords.WEIGHT_AND_REPS,
                null,
                null);
    }

    // --- Checking and planning ---

    private static void check(HistoryImportFile file, LocalDate today) {
        Set<String> names = new HashSet<>();
        for (HistoryImportExercise e : file.exercises()) {
            if (!names.add(ExerciseService.normal(e.name()))) {
                throw invalid("The file names " + e.name() + " twice.");
            }
        }
        Set<String> blockNames = new HashSet<>();
        for (HistoryImportBlock block : file.blocks()) {
            if (!blockNames.add(ExerciseService.normal(block.name()))) {
                throw invalid("The file has two blocks called " + block.name() + ".");
            }
            Map<String, HistoryImportTemplate> templates = new HashMap<>();
            for (HistoryImportTemplate t : block.sessions()) {
                if (templates.put(ExerciseService.normal(t.name()), t) != null) {
                    throw invalid(block.name() + " has two sessions called " + t.name() + ".");
                }
                for (HistoryImportTemplateExercise e : t.exercises()) {
                    requireExercise(names, e.exercise(), block.name());
                    if (e.repMin() > e.repMax()) {
                        throw invalid("A rep range runs from the lower number to the higher.");
                    }
                }
            }
            for (HistoryImportWorkout w : block.workouts()) {
                if (!templates.containsKey(ExerciseService.normal(w.session()))) {
                    throw invalid(block.name() + " has no session called " + w.session() + ".");
                }
                if (w.week() > block.weeks()) {
                    throw invalid(block.name() + " has " + block.weeks() + " weeks.");
                }
                if (w.date().isAfter(today)) {
                    throw invalid("A session on " + w.date() + " is in the future.");
                }
                Set<String> done = new HashSet<>();
                for (HistoryImportWorkoutExercise e : w.exercises()) {
                    requireExercise(names, e.exercise(), block.name());
                    if (!done.add(ExerciseService.normal(e.exercise()))) {
                        throw invalid(block.name() + " on " + w.date() + " has " + e.exercise() + " twice.");
                    }
                }
            }
        }
        if (file.lengthen() != null
                && file.lengthen().to().isBefore(file.lengthen().from())) {
            throw invalid("Lengthen sessions from one day to a later one.");
        }
    }

    private static void requireExercise(Set<String> names, String exercise, String block) {
        if (!names.contains(ExerciseService.normal(exercise))) {
            throw invalid(block + " uses " + exercise + ", which isn't in the file's exercises.");
        }
    }

    private Plan plan(UUID userId, HistoryImportFile file) {
        Map<String, Exercise> held = held(userId);
        List<HistoryImportExerciseResult> resolved = new ArrayList<>();
        for (HistoryImportExercise e : file.exercises()) {
            Exercise match = match(held, e);
            if (match != null) {
                resolved.add(
                        new HistoryImportExerciseResult(e.name(), HistoryExerciseSource.EXISTING, match.getName()));
            } else if (e.catalogKey() != null && !e.catalogKey().isBlank()) {
                ExerciseCatalog.Entry entry = catalog.find(e.catalogKey())
                        .orElseThrow(() -> invalid("There's no starter exercise " + e.catalogKey() + "."));
                resolved.add(new HistoryImportExerciseResult(e.name(), HistoryExerciseSource.LIBRARY, entry.name()));
            } else {
                resolved.add(new HistoryImportExerciseResult(e.name(), HistoryExerciseSource.NEW, null));
            }
        }
        Set<String> have = new HashSet<>();
        blocks.findByUserIdOrderByCreatedAtDesc(userId).forEach(b -> have.add(ExerciseService.normal(b.getName())));
        List<HistoryImportBlockResult> outcomes = new ArrayList<>();
        int sessionsAdded = 0;
        int setsAdded = 0;
        for (HistoryImportBlock block : file.blocks()) {
            boolean there = have.contains(ExerciseService.normal(block.name()));
            LocalDate first = block.workouts().stream()
                    .map(HistoryImportWorkout::date)
                    .min(LocalDate::compareTo)
                    .orElseThrow();
            LocalDate last = block.workouts().stream()
                    .map(HistoryImportWorkout::date)
                    .max(LocalDate::compareTo)
                    .orElseThrow();
            outcomes.add(new HistoryImportBlockResult(
                    block.name(),
                    there ? HistoryBlockOutcome.ALREADY_THERE : HistoryBlockOutcome.ADDED,
                    block.workouts().size(),
                    first,
                    last));
            if (!there) {
                sessionsAdded += block.workouts().size();
                setsAdded += block.workouts().stream()
                        .flatMap(w -> w.exercises().stream())
                        .mapToInt(e -> e.sets().size())
                        .sum();
            }
        }
        if (BlockService.MAX_BLOCKS - blocks.countByUserId(userId)
                < outcomes.stream()
                        .filter(o -> o.outcome() == HistoryBlockOutcome.ADDED)
                        .count()) {
            throw invalid("That's more blocks than Train keeps (" + BlockService.MAX_BLOCKS + ").");
        }
        int lengthened = toLengthen(userId, file).size();
        Map<String, UUID> muscleIds = new HashMap<>();
        ExerciseService.Lookup lookup = exercises.lookup();
        for (HistoryImportExercise e : file.exercises()) {
            List<String> keys =
                    new ArrayList<>(Optional.ofNullable(e.primaryMuscles()).orElse(List.of()));
            keys.addAll(Optional.ofNullable(e.secondaryMuscles()).orElse(List.of()));
            for (String key : keys) {
                Muscle muscle = lookup.byKey(key)
                        .orElseThrow(() -> invalid(e.name() + " names a muscle Train doesn't know: " + key + "."));
                muscleIds.put(key, muscle.getId());
            }
            if (e.weightRule() == WeightRule.BASE_PLUS && e.described() && e.baseLoad() == null) {
                throw invalid(e.name() + " adds to a base, so give its base load.");
            }
        }
        List<String> switched = exercises.enterPairsTogether(userId, false).stream()
                .map(Exercise::getName)
                .toList();
        return new Plan(resolved, outcomes, sessionsAdded, setsAdded, lengthened, muscleIds, switched);
    }

    private List<WorkoutSession> toLengthen(UUID userId, HistoryImportFile file) {
        if (file.lengthen() == null) {
            return List.of();
        }
        Duration length = Duration.ofMinutes(minutes(file));
        return sessions
                .findByUserIdAndStatusAndOccurredOnBetweenOrderByStartedAtAsc(
                        userId,
                        WorkoutStatus.FINISHED,
                        file.lengthen().from(),
                        file.lengthen().to())
                .stream()
                .filter(s -> s.getEndedAt() != null
                        && Duration.between(s.getStartedAt(), s.getEndedAt()).compareTo(length) < 0)
                .toList();
    }

    /** Your exercises by name, then by alias, so an alias never hides an exercise that has that name. */
    private Map<String, Exercise> held(UUID userId) {
        Map<String, Exercise> byName = new LinkedHashMap<>();
        List<Exercise> all = exerciseRepository.findByUserIdAndArchivedAtIsNullOrderByNameAsc(userId);
        all.forEach(e -> byName.putIfAbsent(ExerciseService.normal(e.getName()), e));
        all.forEach(e -> e.getAliases().forEach(a -> byName.putIfAbsent(ExerciseService.normal(a), e)));
        Map<String, Exercise> byKey = new HashMap<>();
        all.stream()
                .filter(e -> e.getCatalogKey() != null)
                .forEach(e -> byKey.putIfAbsent("key:" + e.getCatalogKey(), e));
        byName.putAll(byKey);
        return byName;
    }

    /**
     * The exercise you have for one in the file: by its name or one of its aliases, then as the
     * starter exercise it names, by key, name or alias.
     */
    private Exercise match(Map<String, Exercise> held, HistoryImportExercise e) {
        List<String> said = new ArrayList<>();
        said.add(e.name());
        if (e.aliases() != null) {
            said.addAll(e.aliases());
        }
        for (String name : said) {
            Exercise found = held.get(ExerciseService.normal(name));
            if (found != null) {
                return found;
            }
        }
        if (e.catalogKey() == null || e.catalogKey().isBlank()) {
            return null;
        }
        Exercise byKey = held.get("key:" + e.catalogKey());
        if (byKey != null) {
            return byKey;
        }
        Optional<ExerciseCatalog.Entry> entry = catalog.find(e.catalogKey());
        if (entry.isEmpty()) {
            return null;
        }
        List<String> starter = new ArrayList<>(entry.get().aliases());
        starter.addFirst(entry.get().name());
        for (String name : starter) {
            Exercise found = held.get(ExerciseService.normal(name));
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    // --- Writing ---

    /** Writes the file and returns how many sessions wait for the coach's burn estimate. */
    private int write(UUID userId, HistoryImportFile file, Plan plan) {
        requireHealthDataConsent(userId);
        exercises.enterPairsTogether(userId, true);
        Map<String, Exercise> held = held(userId);
        Map<String, Exercise> byFileName = new HashMap<>();
        List<String> starterKeys = new ArrayList<>();
        for (HistoryImportExercise e : file.exercises()) {
            Exercise match = match(held, e);
            if (match != null) {
                byFileName.put(ExerciseService.normal(e.name()), match);
            } else if (e.catalogKey() != null && !e.catalogKey().isBlank()) {
                starterKeys.add(e.catalogKey());
            } else {
                throw problem(HttpStatus.CONFLICT, e.name() + " couldn't be added to your library. Try again.");
            }
        }
        if (!starterKeys.isEmpty()) {
            Map<String, Exercise> adopted = exercises.adopt(userId, starterKeys, exercises.lookup());
            for (HistoryImportExercise e : file.exercises()) {
                if (!byFileName.containsKey(ExerciseService.normal(e.name()))) {
                    byFileName.put(ExerciseService.normal(e.name()), adopted.get(e.catalogKey()));
                }
            }
        }

        ZoneId zone = calendar.zone(userId);
        LocalTime startTime = file.startTime() == null ? DEFAULT_START : LocalTime.parse(file.startTime());
        Duration length = Duration.ofMinutes(minutes(file));
        String bodyweightSource =
                settings.value(userId, "training.bodyweightSource").stringValue();
        Map<LocalDate, Instant> dayTaken = new HashMap<>();
        List<WorkoutSession> added = new ArrayList<>();
        Set<String> skipped = new HashSet<>();
        plan.blocks().stream()
                .filter(b -> b.outcome() == HistoryBlockOutcome.ALREADY_THERE)
                .forEach(b -> skipped.add(ExerciseService.normal(b.name())));

        for (HistoryImportBlock input : file.blocks()) {
            if (skipped.contains(ExerciseService.normal(input.name()))) {
                continue;
            }
            Block block = new Block(UUID.randomUUID(), userId, BlockStatus.PLANNED, null);
            block.setName(input.name().strip());
            block.setWeeks(input.weeks());
            block.setStartDate(input.workouts().stream()
                    .map(HistoryImportWorkout::date)
                    .min(LocalDate::compareTo)
                    .orElseThrow());
            Map<String, SessionTemplate> templates = new HashMap<>();
            int ord = 0;
            for (HistoryImportTemplate t : input.sessions()) {
                SessionTemplate template = new SessionTemplate(UUID.randomUUID(), userId);
                template.set(ord++, t.name().strip());
                int itemOrd = 0;
                for (HistoryImportTemplateExercise e : t.exercises()) {
                    TemplateExercise item = new TemplateExercise(UUID.randomUUID(), userId);
                    item.set(
                            itemOrd++,
                            byFileName.get(ExerciseService.normal(e.exercise())).getId(),
                            e.sets(),
                            e.repMin(),
                            e.repMax(),
                            e.restSeconds(),
                            e.startLoad(),
                            false,
                            "");
                    template.getExercises().add(item);
                }
                block.getSessions().add(template);
                templates.put(ExerciseService.normal(t.name()), template);
            }
            blocks.saveAndFlush(block);

            Instant blockEnd = null;
            for (HistoryImportWorkout w : input.workouts()) {
                // A second session that day follows the first; a day's first starts with the watch's
                // strength workout, if it recorded one, else at the file's time.
                Instant start = dayTaken.containsKey(w.date())
                        ? dayTaken.get(w.date()).plus(BETWEEN_SESSIONS)
                        : watch.strengthStart(
                                        userId,
                                        w.date().atStartOfDay(zone).toInstant(),
                                        w.date().plusDays(1).atStartOfDay(zone).toInstant())
                                .orElse(w.date().atTime(startTime).atZone(zone).toInstant());
                Instant end = start.plus(length);
                dayTaken.put(w.date(), end);
                blockEnd = blockEnd == null || end.isAfter(blockEnd) ? end : blockEnd;
                SessionTemplate template = templates.get(ExerciseService.normal(w.session()));
                added.add(session(userId, block, template, w, start, end, byFileName, bodyweightSource));
            }
            block.complete(blockEnd);
            blocks.saveAndFlush(block);
        }
        workouts.addedFromHistory(userId, added);
        List<WorkoutSession> lengthen = toLengthen(userId, file);
        for (WorkoutSession s : lengthen) {
            workouts.lengthen(userId, s, length);
        }
        return added.size() + lengthen.size();
    }

    private WorkoutSession session(
            UUID userId,
            Block block,
            SessionTemplate template,
            HistoryImportWorkout w,
            Instant start,
            Instant end,
            Map<String, Exercise> byFileName,
            String bodyweightSource) {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), userId, template.getName(), start, w.date());
        session.planFrom(block.getId(), w.week(), template.getId());
        session.finish(end);
        sessions.saveAndFlush(session);

        int setCount = w.exercises().stream().mapToInt(e -> e.sets().size()).sum();
        List<Instant> times = WorkoutLogChanges.spread(start, Duration.between(start, end), setCount);
        List<WorkoutExercise> planned = new ArrayList<>();
        List<SetEntry> logged = new ArrayList<>();
        int ord = 0;
        int at = 0;
        for (HistoryImportWorkoutExercise e : w.exercises()) {
            Exercise exercise = byFileName.get(ExerciseService.normal(e.exercise()));
            TemplateExercise item = template.getExercises().stream()
                    .filter(t -> t.getExerciseId().equals(exercise.getId()))
                    .findFirst()
                    .orElse(null);
            int repMin =
                    e.sets().stream().mapToInt(HistoryImportSet::reps).min().orElse(1);
            int repMax =
                    e.sets().stream().mapToInt(HistoryImportSet::reps).max().orElse(1);
            WorkoutExercise we = new WorkoutExercise(UUID.randomUUID(), userId, session.getId());
            we.set(
                    ord++,
                    exercise.getId(),
                    item == null ? null : item.getId(),
                    Math.min(
                            12,
                            Math.max(item == null ? 0 : item.getSets(), e.sets().size())),
                    item == null ? Math.min(100, repMin) : item.getRepMin(),
                    item == null ? Math.min(100, repMax) : item.getRepMax(),
                    item != null && item.getRestSeconds() != null
                            ? item.getRestSeconds()
                            : exercise.getDefaultRestSeconds(),
                    false);
            planned.add(we);
            BigDecimal bodyweight =
                    exercise.getWeightRule().needsBodyweight() ? bodyweight(userId, w, bodyweightSource) : null;
            int setNo = 1;
            for (HistoryImportSet s : e.sets()) {
                WeightUnit unit = s.unit() == null ? WeightUnit.KG : s.unit();
                BigDecimal entered = entered(
                        exercise.getWeightRule(), java.util.Objects.requireNonNull(unit.toKg(s.load())), bodyweight);
                // As written when the load is what was entered; worked out from bodyweight otherwise.
                BigDecimal typed = exercise.getWeightRule().needsBodyweight() ? unit.fromKg(entered, 2) : s.load();
                SetEntry set = new SetEntry(UUID.randomUUID(), userId, session.getId());
                set.placeIn(we, setNo++);
                set.record(
                        SetKind.WORKING,
                        typed,
                        unit,
                        exercise.counted(entered, bodyweight),
                        bodyweight,
                        exercise.getWeightRule(),
                        s.reps(),
                        null,
                        times.get(at++),
                        null,
                        "");
                logged.add(set);
            }
        }
        workoutExercises.saveAllAndFlush(planned);
        sets.saveAllAndFlush(logged);
        return session;
    }

    private BigDecimal bodyweight(UUID userId, HistoryImportWorkout w, String source) {
        if (w.bodyweightKg() != null) {
            return TrainingMaths.kg(w.bodyweightKg());
        }
        return bodyweights
                .on(userId, w.date(), source)
                .map(TrainingMaths::kg)
                .orElseThrow(() -> invalid("The session on " + w.date()
                        + " has an exercise that counts your bodyweight. Give its bodyweight in the file."));
    }

    /**
     * The weight to enter for a set. For an exercise that counts your bodyweight, the file gives the
     * load moved, so the added weight or the assistance is worked out from that day's bodyweight.
     */
    static BigDecimal entered(WeightRule rule, BigDecimal load, BigDecimal bodyweight) {
        return switch (rule) {
            case BODYWEIGHT_PLUS -> load.subtract(bodyweight).max(BigDecimal.ZERO);
            case BODYWEIGHT_MINUS -> bodyweight.subtract(load).max(BigDecimal.ZERO);
            default -> load;
        };
    }

    private static int minutes(HistoryImportFile file) {
        return file.sessionMinutes() == null ? DEFAULT_MINUTES : file.sessionMinutes();
    }

    private void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw problem(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }

    private static RuntimeException invalid(String detail) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, detail);
    }

    private record Plan(
            List<HistoryImportExerciseResult> exercises,
            List<HistoryImportBlockResult> blocks,
            int sessionsAdded,
            int setsAdded,
            int lengthened,
            Map<String, UUID> muscles,
            List<String> switched) {

        HistoryImportResult result(boolean dryRun, int burnsPending) {
            return new HistoryImportResult(
                    dryRun, exercises, blocks, sessionsAdded, setsAdded, lengthened, burnsPending, switched);
        }
    }
}
