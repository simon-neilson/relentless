package app.relentless.training;

import static app.relentless.training.TrainingProblems.problem;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.EntrySource;
import app.relentless.sessions.SessionCatalog.SetRecord;
import app.relentless.settings.SettingsService;
import app.relentless.training.WorkoutCsv.Lift;
import app.relentless.training.WorkoutCsv.Movement;
import app.relentless.training.WorkoutCsv.Workout;
import app.relentless.training.WorkoutCsvImportApi.WorkoutCsvDuplicate;
import app.relentless.training.WorkoutCsvImportApi.WorkoutCsvDuplicateReason;
import app.relentless.training.WorkoutCsvImportApi.WorkoutCsvExercise;
import app.relentless.training.WorkoutCsvImportApi.WorkoutCsvExerciseSource;
import app.relentless.training.WorkoutCsvImportApi.WorkoutCsvImportResult;
import app.relentless.training.WorkoutCsvImportApi.WorkoutCsvWeightUnit;
import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Brings in another workout app's CSV export (FR-TRN-50) as finished sessions, at the times they were done.
 *
 * <p>Nothing is counted twice (Simon, 3 Dec 2026):
 *
 * <ul>
 *   <li>A session in Train on the same day that overlaps it in time, or that has at least half its
 *       exercises, is the same session, and the file's is left out. So loading a file again, or one
 *       from a second app holding sessions first brought in from another, adds nothing new.
 *   <li>A session of the same type logged another way that day (chat, a form, a photo, a back-fill
 *       or a connected source) that overlaps it, or has no time, is left out the same way.
 *   <li>A watch workout that overlaps it is joined to it as for any session, and the larger burn
 *       counts, never the sum (FR-DEV-06, FR-TRN-14).
 * </ul>
 *
 * <p>Exercises are matched to yours by name or alias, then by the same words in another order (as
 * duplicates are found, FR-TRN-02), then without the app's equipment in brackets when the equipment
 * agrees; then to the starter library the same ways; and otherwise added as your own.
 */
@Service
public class WorkoutCsvImportService {

    /** A file of this many sessions or fewer goes in as one; a longer one in parts this size. */
    static final int SESSIONS_PER_PART = 60;

    /** How long a session the file gives no length for is taken to be. */
    static final Duration DEFAULT_LENGTH = Duration.ofMinutes(HistoryImportService.DEFAULT_MINUTES);

    private static final int MAX_LISTED = 100;

    /** The most sets of one exercise a session keeps. */
    static final int MAX_SETS = 30;

    private static final Set<EntrySource> LOGGED_ANOTHER_WAY = EnumSet.of(
            EntrySource.CHAT,
            EntrySource.PHOTO,
            EntrySource.FORM,
            EntrySource.IMPORT,
            EntrySource.BACKFILL,
            EntrySource.SOURCE);

    private final ExerciseRepository exerciseRepository;
    private final ExerciseService exercises;
    private final ExerciseCatalog catalog;
    private final WorkoutSessionRepository sessions;
    private final WorkoutExerciseRepository workoutExercises;
    private final SetEntryRepository sets;
    private final WorkoutLogChanges workouts;
    private final Bodyweights bodyweights;
    private final SessionEnergy energy;
    private final EntryService entries;
    private final SettingsService settings;
    private final UserCalendar calendar;
    private final ConsentService consents;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;

    WorkoutCsvImportService(
            ExerciseRepository exerciseRepository,
            ExerciseService exercises,
            ExerciseCatalog catalog,
            WorkoutSessionRepository sessions,
            WorkoutExerciseRepository workoutExercises,
            SetEntryRepository sets,
            WorkoutLogChanges workouts,
            Bodyweights bodyweights,
            SessionEnergy energy,
            EntryService entries,
            SettingsService settings,
            UserCalendar calendar,
            ConsentService consents,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions) {
        this.exerciseRepository = exerciseRepository;
        this.exercises = exercises;
        this.catalog = catalog;
        this.sessions = sessions;
        this.workoutExercises = workoutExercises;
        this.sets = sets;
        this.workouts = workouts;
        this.bodyweights = bodyweights;
        this.energy = energy;
        this.entries = entries;
        this.settings = settings;
        this.calendar = calendar;
        this.consents = consents;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
    }

    /**
     * Reads the file and adds what isn't here yet, or with {@code dryRun} only says what it would
     * add. New exercises are added first, outside any transaction, since the coach proposes their
     * muscles and rule; then the sessions go in, a part at a time, each part whole or not at all. A
     * part that fails leaves those before it saved, and loading the file again carries on, since
     * what's saved is left out as already here.
     *
     * @param weightUnit the unit to read weights in when the file doesn't say
     */
    public WorkoutCsvImportResult load(UUID userId, byte[] content, WorkoutCsvWeightUnit weightUnit, boolean dryRun) {
        WorkoutCsv.File file =
                WorkoutCsv.read(content, weightUnit == null ? null : WorkoutCsv.Unit.valueOf(weightUnit.name()));
        Plan plan = Objects.requireNonNull(transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            requireHealthDataConsent(userId);
            return plan(userId, file);
        }));
        if (dryRun || plan.adding().isEmpty()) {
            return plan.result(true, file, 0);
        }
        addNewExercises(userId, plan);
        List<Planned> adding = plan.adding();
        int added = 0;
        for (int from = 0; from < adding.size(); from += SESSIONS_PER_PART) {
            List<Planned> part = adding.subList(from, Math.min(adding.size(), from + SESSIONS_PER_PART));
            added += Objects.requireNonNull(transactions.execute(status -> {
                rowLevelSecurity.bindUser(userId);
                requireHealthDataConsent(userId);
                return write(userId, part, WeightUnit.valueOf(file.unit().name()));
            }));
        }
        return plan.result(false, file, added);
    }

    // --- Planning ---

    /** A file session to add, with its times. */
    private record Planned(Workout workout, Instant start, Instant end, LocalDate day) {}

    private record Plan(
            List<Planned> adding,
            List<WorkoutCsvDuplicate> duplicates,
            Map<String, Resolved> resolved,
            List<String> leftOut,
            int setsAdded) {

        WorkoutCsvImportResult result(boolean dryRun, WorkoutCsv.File file, int burnsPending) {
            Map<String, Integer> setsByExercise = new HashMap<>();
            for (Planned p : adding) {
                for (Movement m : p.workout().exercises()) {
                    setsByExercise.merge(m.name(), m.sets().size(), Integer::sum);
                }
            }
            List<WorkoutCsvExercise> listed = new ArrayList<>();
            resolved.forEach((name, r) -> {
                int count = setsByExercise.getOrDefault(name, 0);
                if (count > 0) {
                    listed.add(new WorkoutCsvExercise(name, r.source(), r.matchedName(), count));
                }
            });
            return new WorkoutCsvImportResult(
                    dryRun,
                    WorkoutCsvWeightUnit.valueOf(file.unit().name()),
                    file.unitFromFile(),
                    file.workouts().size(),
                    adding.size(),
                    setsAdded,
                    adding.isEmpty() ? null : adding.getFirst().day(),
                    adding.isEmpty() ? null : adding.getLast().day(),
                    duplicates.size() > MAX_LISTED ? duplicates.subList(0, MAX_LISTED) : duplicates,
                    duplicates.size(),
                    listed,
                    leftOut,
                    burnsPending);
        }
    }

    private Plan plan(UUID userId, WorkoutCsv.File file) {
        ZoneId zone = calendar.zone(userId);
        LocalDate today = calendar.today(userId);
        NameMatcher matcher =
                new NameMatcher(exerciseRepository.findByUserIdAndArchivedAtIsNullOrderByNameAsc(userId), catalog);
        Map<String, List<Lift>> liftsByName = new LinkedHashMap<>();
        for (Workout w : file.workouts()) {
            for (Movement m : w.exercises()) {
                liftsByName.computeIfAbsent(m.name(), k -> new ArrayList<>()).addAll(m.sets());
            }
        }
        Map<String, Resolved> resolved = new LinkedHashMap<>();
        liftsByName.forEach((name, lifts) -> resolved.put(name, matcher.resolve(name, recordsFrom(lifts))));
        List<String> leftOut = new ArrayList<>();
        if (file.skippedRows() > 0) {
            leftOut.add(file.skippedRows() + (file.skippedRows() == 1 ? " row isn't a set" : " rows aren't sets")
                    + " (rest timers and notes), so " + (file.skippedRows() == 1 ? "it's" : "they're") + " left out.");
        }

        // Sessions already here: Train's, and those logged another way, over the file's days.
        List<Workout> inFile = file.workouts().stream()
                .filter(w -> !w.start().toLocalDate().isAfter(today))
                .toList();
        int future = file.workouts().size() - inFile.size();
        if (future > 0) {
            leftOut.add(future + (future == 1 ? " session is" : " sessions are") + " in the future, so left out.");
        }
        List<Planned> candidates = new ArrayList<>();
        for (Workout w : inFile) {
            Instant start = w.start().atZone(zone).toInstant();
            Instant end = w.end() == null || !w.end().isAfter(w.start())
                    ? start.plus(DEFAULT_LENGTH)
                    : w.end().atZone(zone).toInstant();
            candidates.add(new Planned(w, start, end, calendar.dateOf(userId, start)));
        }
        if (candidates.isEmpty()) {
            return new Plan(List.of(), List.of(), resolved, leftOut, 0);
        }
        LocalDate from =
                candidates.stream().map(Planned::day).min(LocalDate::compareTo).orElseThrow();
        LocalDate to =
                candidates.stream().map(Planned::day).max(LocalDate::compareTo).orElseThrow();
        List<WorkoutSession> here = sessions.findByUserIdAndStatusAndOccurredOnBetweenOrderByStartedAtAsc(
                userId, WorkoutStatus.FINISHED, from, to);
        Map<UUID, Set<UUID>> exercisesOf = new HashMap<>();
        if (!here.isEmpty()) {
            workoutExercises
                    .findBySessionIdInOrderByOrdAsc(
                            here.stream().map(WorkoutSession::getId).toList())
                    .forEach(we -> exercisesOf
                            .computeIfAbsent(we.getSessionId(), k -> new HashSet<>())
                            .add(we.getExerciseId()));
        }
        UUID typeId = energy.typeFor(userId, null, null);
        String typeKey = energy.typeKey(userId, typeId).orElse(null);
        List<EntriesApi.Entry> logged = typeKey == null
                ? List.of()
                : entries.entriesBound(userId, from, to, Set.of(EntryKind.ACTIVITY), false).stream()
                        .filter(e -> LOGGED_ANOTHER_WAY.contains(e.source())
                                && e.activity() != null
                                && e.activity().session() != null
                                && typeKey.equals(e.activity().session().type()))
                        .toList();

        List<Planned> adding = new ArrayList<>();
        List<WorkoutCsvDuplicate> duplicates = new ArrayList<>();
        int setsAdded = 0;
        int setsUnfit = 0;
        int pastMax = 0;
        Map<String, Integer> unfitByExercise = new LinkedHashMap<>();
        for (Planned p : candidates) {
            Workout w = p.workout();
            String name = sessionName(w.title());
            Set<UUID> fileExercises = new HashSet<>();
            for (Movement m : w.exercises()) {
                Resolved r = resolved.get(m.name());
                if (r.existing() != null) {
                    fileExercises.add(r.existing().getId());
                }
            }
            Optional<WorkoutSession> inTrain = here.stream()
                    .filter(s -> s.getOccurredOn().equals(p.day()))
                    .filter(s -> overlaps(p.start(), p.end(), s.getStartedAt(), s.getEndedAt())
                            || sharesMost(fileExercises, w.exercises().size(), exercisesOf.get(s.getId())))
                    .findFirst();
            if (inTrain.isPresent()) {
                duplicates.add(new WorkoutCsvDuplicate(
                        p.day(),
                        name,
                        WorkoutCsvDuplicateReason.IN_TRAIN,
                        inTrain.get().getName()));
                continue;
            }
            Optional<EntriesApi.Entry> loggedThen = logged.stream()
                    .filter(e -> e.occurredOn().equals(p.day()))
                    .filter(e ->
                            e.time() == null || overlaps(p.start(), p.end(), entryStart(e, zone), entryEnd(e, zone)))
                    .findFirst();
            if (loggedThen.isPresent()) {
                duplicates.add(new WorkoutCsvDuplicate(
                        p.day(),
                        name,
                        WorkoutCsvDuplicateReason.LOGGED,
                        loggedThen.get().description()));
                continue;
            }
            int fitting = 0;
            for (Movement m : w.exercises()) {
                int kept = 0;
                for (Lift lift : m.sets()) {
                    if (kept == MAX_SETS) {
                        pastMax++;
                    } else if (fits(resolved.get(m.name()).records(), lift)) {
                        fitting++;
                        kept++;
                    } else {
                        setsUnfit++;
                        unfitByExercise.merge(m.name(), 1, Integer::sum);
                    }
                }
            }
            if (fitting == 0) {
                continue;
            }
            setsAdded += fitting;
            adding.add(p);
        }
        if (setsUnfit > 0) {
            unfitByExercise.forEach((exercise, count) -> leftOut.add(count + (count == 1 ? " set" : " sets") + " of "
                    + exercise + (count == 1 ? " doesn't" : " don't") + " give what "
                    + resolved.get(exercise).displayName() + " records, so "
                    + (count == 1 ? "it's" : "they're") + " left out."));
        }
        if (pastMax > 0) {
            leftOut.add(pastMax + (pastMax == 1 ? " set comes" : " sets come") + " after the " + MAX_SETS
                    + "th of an exercise in a session, more than a session keeps, so "
                    + (pastMax == 1 ? "it's" : "they're") + " left out.");
        }
        return new Plan(adding, duplicates, resolved, leftOut, setsAdded);
    }

    private static boolean overlaps(Instant start, Instant end, Instant otherStart, Instant otherEnd) {
        Instant otherTo = otherEnd == null ? otherStart.plus(DEFAULT_LENGTH) : otherEnd;
        return start.isBefore(otherTo) && end.isAfter(otherStart);
    }

    /** Whether a session in Train has at least half the file session's exercises. */
    private static boolean sharesMost(Set<UUID> fileExercises, int fileCount, Set<UUID> trainExercises) {
        if (trainExercises == null || fileExercises.isEmpty() || fileCount == 0) {
            return false;
        }
        long shared = fileExercises.stream().filter(trainExercises::contains).count();
        return shared * 2 >= fileCount;
    }

    private static Instant entryStart(EntriesApi.Entry e, ZoneId zone) {
        return e.occurredOn().atTime(e.time()).atZone(zone).toInstant();
    }

    private static Instant entryEnd(EntriesApi.Entry e, ZoneId zone) {
        BigDecimal minutes = e.activity().durationMin();
        Duration length = minutes == null || minutes.signum() <= 0
                ? DEFAULT_LENGTH
                : Duration.ofSeconds(minutes.multiply(BigDecimal.valueOf(60)).longValue());
        return entryStart(e, zone).plus(length);
    }

    // --- Exercises ---

    /**
     * Where an exercise in the file comes from: one you have, a starter one, or new; and what its
     * sets record.
     *
     * @param existing the exercise you have; null otherwise
     * @param catalogKey the starter exercise; null otherwise
     * @param equipment the equipment the file names in brackets, if any
     */
    record Resolved(
            String name,
            WorkoutCsvExerciseSource source,
            Exercise existing,
            ExerciseCatalog.Entry starter,
            Equipment equipment,
            List<SetRecord> records) {

        String matchedName() {
            return existing != null ? existing.getName() : starter != null ? starter.name() : null;
        }

        String displayName() {
            String matched = matchedName();
            return matched == null ? name : matched;
        }
    }

    private static final Pattern BRACKETS = Pattern.compile("^(.*?)\\s*\\(([^)]*)\\)\\s*$");

    /** Matches the file's names to your exercises, then the starter library. */
    static final class NameMatcher {
        private final Map<String, Exercise> byName = new LinkedHashMap<>();
        private final Map<String, Exercise> byWords = new LinkedHashMap<>();
        private final Map<String, List<Exercise>> byBaseWords = new HashMap<>();
        private final Map<String, ExerciseCatalog.Entry> starterByName = new HashMap<>();
        private final Map<String, ExerciseCatalog.Entry> starterByWords = new HashMap<>();
        private final Map<String, List<ExerciseCatalog.Entry>> starterByBaseWords = new HashMap<>();
        private final Map<String, Exercise> byCatalogKey = new HashMap<>();

        NameMatcher(List<Exercise> yours, ExerciseCatalog catalog) {
            // By name first, then by alias, so an alias never hides an exercise of that name.
            yours.forEach(e -> byName.putIfAbsent(ExerciseService.normal(e.getName()), e));
            yours.forEach(e -> e.getAliases().forEach(a -> byName.putIfAbsent(ExerciseService.normal(a), e)));
            yours.forEach(e -> byWords.putIfAbsent(ExerciseDuplicates.words(e.getName()), e));
            yours.forEach(e -> e.getAliases().forEach(a -> byWords.putIfAbsent(ExerciseDuplicates.words(a), e)));
            for (Exercise e : yours) {
                List<String> names = new ArrayList<>(e.getAliases());
                names.addFirst(e.getName());
                names.forEach(n -> byBaseWords
                        .computeIfAbsent(ExerciseDuplicates.words(base(n)), k -> new ArrayList<>())
                        .add(e));
                if (e.getCatalogKey() != null) {
                    byCatalogKey.putIfAbsent(e.getCatalogKey(), e);
                }
            }
            for (ExerciseCatalog.Entry entry : catalog.all()) {
                for (String n : entry.names()) {
                    starterByName.putIfAbsent(ExerciseService.normal(n), entry);
                    starterByWords.putIfAbsent(ExerciseDuplicates.words(n), entry);
                    starterByBaseWords
                            .computeIfAbsent(ExerciseDuplicates.words(base(n)), k -> new ArrayList<>())
                            .add(entry);
                }
            }
        }

        /** {@code name} as the file gives it; {@code wanted} is what a new one records. */
        Resolved resolve(String name, List<SetRecord> wanted) {
            Equipment equipment = equipment(name);
            String base = ExerciseDuplicates.words(base(name));
            Exercise yours = byName.get(ExerciseService.normal(name));
            if (yours == null) {
                yours = byWords.get(ExerciseDuplicates.words(name));
            }
            if (yours == null) {
                yours = sameEquipment(byBaseWords.get(base), equipment, Exercise::getEquipment);
            }
            if (yours != null) {
                return new Resolved(
                        name, WorkoutCsvExerciseSource.EXISTING, yours, null, equipment, yours.getRecords());
            }
            ExerciseCatalog.Entry starter = starterByName.get(ExerciseService.normal(name));
            if (starter == null) {
                starter = starterByWords.get(ExerciseDuplicates.words(name));
            }
            if (starter == null) {
                starter = sameEquipment(starterByBaseWords.get(base), equipment, ExerciseCatalog.Entry::equipment);
            }
            // Starter exercises record weight and reps, so one timed or for distance in the file is its own.
            if (starter != null && !wanted.isEmpty() && !SetRecords.weightAndReps(wanted)) {
                starter = null;
            }
            if (starter != null) {
                // A starter exercise you already have under its key is yours.
                Exercise adopted = byCatalogKey.get(starter.key());
                if (adopted != null) {
                    return new Resolved(
                            name, WorkoutCsvExerciseSource.EXISTING, adopted, null, equipment, adopted.getRecords());
                }
                return new Resolved(
                        name, WorkoutCsvExerciseSource.LIBRARY, null, starter, equipment, SetRecords.WEIGHT_AND_REPS);
            }
            return new Resolved(name, WorkoutCsvExerciseSource.NEW, null, null, equipment, wanted);
        }

        /** The one candidate whose equipment agrees with the file's brackets, or the only one when there are none. */
        private static <T> T sameEquipment(
                List<T> candidates, Equipment equipment, java.util.function.Function<T, Equipment> of) {
            if (candidates == null || candidates.isEmpty()) {
                return null;
            }
            if (equipment == null) {
                return candidates.size() == 1 ? candidates.getFirst() : null;
            }
            List<T> agreeing = candidates.stream()
                    .filter(c -> of.apply(c) == equipment)
                    .distinct()
                    .toList();
            return agreeing.size() == 1 ? agreeing.getFirst() : null;
        }
    }

    /** A name without the bracketed part both apps add, such as "Bench Press (Barbell)". */
    static String base(String name) {
        java.util.regex.Matcher m = BRACKETS.matcher(name);
        return m.matches() && !m.group(1).isBlank() ? m.group(1) : name;
    }

    /** The equipment named in brackets, if it's one Train knows. */
    static Equipment equipment(String name) {
        java.util.regex.Matcher m = BRACKETS.matcher(name);
        if (!m.matches()) {
            return null;
        }
        String said = m.group(2).toLowerCase(Locale.ROOT);
        if (said.contains("smith")) {
            return Equipment.SMITH;
        }
        if (said.contains("barbell") || said.contains("ez bar") || said.contains("trap bar")) {
            return Equipment.BARBELL;
        }
        if (said.contains("dumbbell")) {
            return Equipment.DUMBBELL;
        }
        if (said.contains("cable")) {
            return Equipment.CABLE;
        }
        if (said.contains("machine")) {
            return Equipment.MACHINE;
        }
        if (said.contains("bodyweight") || said.contains("assisted") || said.contains("weighted")) {
            return Equipment.BODYWEIGHT;
        }
        return null;
    }

    /** What a new exercise records, from the figures its sets carry. */
    static List<SetRecord> recordsFrom(List<Lift> lifts) {
        boolean weightOrReps = lifts.stream().anyMatch(l -> l.reps() != null || l.weightKg() != null);
        if (weightOrReps) {
            return SetRecords.WEIGHT_AND_REPS;
        }
        boolean time = lifts.stream().anyMatch(l -> l.seconds() != null);
        boolean distance = lifts.stream().anyMatch(l -> l.meters() != null);
        if (distance && time) {
            return List.of(SetRecord.DISTANCE, SetRecord.TIME);
        }
        if (distance) {
            return List.of(SetRecord.DISTANCE);
        }
        if (time) {
            return List.of(SetRecord.TIME);
        }
        return List.of(SetRecord.DONE);
    }

    /** Whether a set gives everything its exercise records. */
    static boolean fits(List<SetRecord> records, Lift lift) {
        if (records == null) {
            return false;
        }
        for (SetRecord r : records) {
            boolean given = switch (r) {
                case WEIGHT -> true; // an empty weight is none: bodyweight, or an empty bar left out
                case REPS -> lift.reps() != null;
                case TIME -> lift.seconds() != null;
                case DISTANCE -> lift.meters() != null;
                case COUNT, NUMBER -> false;
                case DONE -> true;
            };
            if (!given) {
                return false;
            }
        }
        return true;
    }

    /**
     * Adds the file's new exercises to your library. Those of weight and reps go to the coach,
     * which proposes their muscles, equipment and rule to review (FR-TRN-23); those of time or
     * distance are added as the file describes them. Starter ones are added from the library.
     */
    private void addNewExercises(UUID userId, Plan plan) {
        Map<String, List<Lift>> liftsByName = new LinkedHashMap<>();
        for (Planned p : plan.adding()) {
            for (Movement m : p.workout().exercises()) {
                liftsByName.computeIfAbsent(m.name(), k -> new ArrayList<>()).addAll(m.sets());
            }
        }
        List<String> proposed = new ArrayList<>();
        List<String> starterKeys = new ArrayList<>();
        Set<String> named = new HashSet<>();
        for (Map.Entry<String, List<Lift>> e : liftsByName.entrySet()) {
            Resolved r = plan.resolved().get(e.getKey());
            if (r.source() == WorkoutCsvExerciseSource.NEW && !named.add(ExerciseService.normal(e.getKey()))) {
                continue; // The same name twice, differing only in case or spacing.
            }
            if (r.source() == WorkoutCsvExerciseSource.LIBRARY) {
                starterKeys.add(r.starter().key());
            } else if (r.source() == WorkoutCsvExerciseSource.NEW) {
                List<SetRecord> records = recordsFrom(e.getValue());
                if (SetRecords.weightAndReps(records)) {
                    proposed.add(e.getKey());
                } else {
                    String name = e.getKey().strip();
                    transactions.executeWithoutResult(status -> {
                        rowLevelSecurity.bindUser(userId);
                        exercises.create(
                                userId,
                                new ExerciseApi.CreateExerciseRequest(
                                        name.length() > ExerciseApi.MAX_NAME
                                                ? name.substring(0, ExerciseApi.MAX_NAME)
                                                : name,
                                        null,
                                        r.equipment() == null ? Equipment.OTHER : r.equipment(),
                                        WeightRule.AS_SHOWN,
                                        null,
                                        HistoryImportService.DEFAULT_STEP,
                                        null,
                                        null,
                                        List.of(),
                                        records,
                                        null,
                                        null));
                    });
                }
            }
        }
        if (!starterKeys.isEmpty()) {
            transactions.executeWithoutResult(status -> {
                rowLevelSecurity.bindUser(userId);
                exercises.adopt(userId, starterKeys, exercises.lookup());
            });
        }
        for (int i = 0; i < proposed.size(); i += 30 * 14) {
            List<String> chunk = proposed.subList(i, Math.min(proposed.size(), i + 30 * 14));
            List<ExerciseApi.ImportSession> groups = new ArrayList<>();
            for (int j = 0; j < chunk.size(); j += 30) {
                groups.add(new ExerciseApi.ImportSession(
                        "Training history", chunk.subList(j, Math.min(chunk.size(), j + 30))));
            }
            exercises.importFromGrid(userId, new ExerciseApi.ImportExercisesRequest(groups));
        }
    }

    // --- Writing ---

    /** Writes a part of the file's sessions, its weights typed in [unit], and returns how many were added. */
    private int write(UUID userId, List<Planned> part, WeightUnit unit) {
        NameMatcher matcher =
                new NameMatcher(exerciseRepository.findByUserIdAndArchivedAtIsNullOrderByNameAsc(userId), catalog);
        String bodyweightSource =
                settings.value(userId, "training.bodyweightSource").stringValue();
        UUID typeId = energy.typeFor(userId, null, null);
        // What's here may have changed since the plan, such as by a part that went in before.
        LocalDate from =
                part.stream().map(Planned::day).min(LocalDate::compareTo).orElseThrow();
        LocalDate to = part.stream().map(Planned::day).max(LocalDate::compareTo).orElseThrow();
        List<WorkoutSession> here = sessions.findByUserIdAndStatusAndOccurredOnBetweenOrderByStartedAtAsc(
                userId, WorkoutStatus.FINISHED, from, to);
        Map<String, Exercise> byFileName = new HashMap<>();
        List<WorkoutSession> added = new ArrayList<>();
        for (Planned p : part) {
            boolean taken = here.stream()
                    .anyMatch(s -> s.getOccurredOn().equals(p.day())
                            && overlaps(p.start(), p.end(), s.getStartedAt(), s.getEndedAt()));
            if (taken) {
                continue;
            }
            WorkoutSession session = session(userId, p, typeId, matcher, byFileName, bodyweightSource, unit);
            if (session != null) {
                added.add(session);
                here.add(session);
            }
        }
        workouts.addedFromHistory(userId, added);
        return added.size();
    }

    private WorkoutSession session(
            UUID userId,
            Planned p,
            UUID typeId,
            NameMatcher matcher,
            Map<String, Exercise> byFileName,
            String bodyweightSource,
            WeightUnit unit) {
        Workout w = p.workout();
        WorkoutSession session =
                new WorkoutSession(UUID.randomUUID(), userId, sessionName(w.title()), p.start(), p.day());
        session.setSessionTypeId(typeId);
        session.setNotes(clip(w.notes(), 1000));
        session.finish(p.end());

        record Doing(Exercise exercise, List<Lift> lifts) {}
        List<Doing> doing = new ArrayList<>();
        for (Movement m : w.exercises()) {
            Exercise exercise = byFileName.computeIfAbsent(m.name(), name -> {
                Resolved r = matcher.resolve(name, List.of());
                if (r.existing() == null) {
                    throw problem(HttpStatus.CONFLICT, name + " couldn't be added to your library. Try again.");
                }
                return r.existing();
            });
            List<Lift> lifts = m.sets().stream()
                    .filter(l -> fits(exercise.getRecords(), l))
                    .limit(MAX_SETS)
                    .toList();
            if (!lifts.isEmpty()) {
                doing.add(new Doing(exercise, lifts));
            }
        }
        if (doing.isEmpty()) {
            return null;
        }
        sessions.saveAndFlush(session);

        int setCount = doing.stream().mapToInt(d -> d.lifts().size()).sum();
        List<Instant> times = WorkoutLogChanges.spread(p.start(), Duration.between(p.start(), p.end()), setCount);
        List<WorkoutExercise> planned = new ArrayList<>();
        List<SetEntry> logged = new ArrayList<>();
        int ord = 0;
        int at = 0;
        for (Doing d : doing) {
            Exercise exercise = d.exercise();
            List<SetRecord> records = exercise.getRecords();
            boolean weight = records.contains(SetRecord.WEIGHT);
            int repMin = d.lifts().stream()
                    .map(Lift::reps)
                    .filter(Objects::nonNull)
                    .mapToInt(Integer::intValue)
                    .min()
                    .orElse(1);
            int repMax = d.lifts().stream()
                    .map(Lift::reps)
                    .filter(Objects::nonNull)
                    .mapToInt(Integer::intValue)
                    .max()
                    .orElse(1);
            WorkoutExercise we = new WorkoutExercise(UUID.randomUUID(), userId, session.getId());
            we.set(
                    ord++,
                    exercise.getId(),
                    null,
                    Math.min(12, d.lifts().size()),
                    Math.min(100, repMin),
                    Math.min(100, repMax),
                    exercise.getDefaultRestSeconds(),
                    false);
            planned.add(we);
            BigDecimal bodyweight = weight && exercise.getWeightRule().needsBodyweight()
                    ? bodyweights
                            .on(userId, p.day(), bodyweightSource)
                            .map(TrainingMaths::kg)
                            .orElseThrow(() -> problem(
                                    HttpStatus.UNPROCESSABLE_CONTENT,
                                    exercise.getName() + " counts your bodyweight, and there's no weight logged to"
                                            + " count it with. Log your weight, then load the file again."))
                    : null;
            int setNo = 1;
            for (Lift lift : d.lifts()) {
                // The weight as written, kept in the file's unit (FR-TRN-49), and counted in exact
                // kilograms; none is an empty bar or your bodyweight alone.
                BigDecimal typed = weight ? (lift.amount() == null ? BigDecimal.ZERO : lift.amount()) : null;
                BigDecimal entered =
                        weight ? TrainingMaths.kg(lift.weightKg() == null ? BigDecimal.ZERO : lift.weightKg()) : null;
                SetEntry set = new SetEntry(UUID.randomUUID(), userId, session.getId());
                set.placeIn(we, setNo++);
                set.record(
                        lift.kind(),
                        typed,
                        unit,
                        entered == null ? null : TrainingMaths.kg(exercise.counted(entered, bodyweight)),
                        bodyweight,
                        exercise.getWeightRule(),
                        records.contains(SetRecord.REPS) ? lift.reps() : null,
                        // Taken to failure is all you had: RPE 10, unless the file says otherwise.
                        lift.rpe() != null ? lift.rpe() : lift.failure() ? BigDecimal.TEN : null,
                        times.get(at++),
                        null,
                        clip(lift.notes(), 300));
                set.quantities(
                        records.contains(SetRecord.TIME) ? lift.seconds() : null,
                        records.contains(SetRecord.DISTANCE) ? lift.meters() : null,
                        null,
                        null);
                logged.add(set);
            }
        }
        workoutExercises.saveAllAndFlush(planned);
        sets.saveAllAndFlush(logged);
        return session;
    }

    /** The file's name for a session, as Train keeps it: up to 40 characters. */
    static String sessionName(String title) {
        String name = title == null || title.isBlank() ? "Workout" : title.strip();
        return name.length() > 40 ? name.substring(0, 40).strip() : name;
    }

    private static String clip(String text, int max) {
        if (text == null) {
            return "";
        }
        String t = text.replace("\\n", "\n").strip();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw problem(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }
}
