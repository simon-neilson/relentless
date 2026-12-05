package app.relentless.training;

import static app.relentless.training.TrainingProblems.notFound;
import static app.relentless.training.TrainingProblems.problem;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
import app.relentless.settings.SettingsService;
import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The exercise library and the muscles it refers to (FR-TRN-01 to FR-TRN-03, FR-TRN-22).
 *
 * <p>An exercise with history is archived rather than deleted, so past sessions and reports stay
 * intact. Merging moves history to the exercise kept, and the merged name becomes an alias of it.
 */
@Service
public class ExerciseService {

    static final int MAX_EXERCISES = 300;

    static final int MAX_OWN_MUSCLES = 40;
    private static final BigDecimal DEFAULT_STEP = new BigDecimal("2.5");
    static final String BOTH_TOGETHER = "bothTogether";
    static final String BOTH_TOGETHER_NOTE = "Enter both dumbbells or sides together; it counts as entered.";

    private final ExerciseRepository exercises;
    private final MuscleRepository muscles;
    private final MuscleGroupRepository groups;
    private final ExerciseHistory history;
    private final ExerciseProposer proposer;
    private final ExerciseCatalog catalog;
    private final RowLevelSecurity rowLevelSecurity;
    private final ConsentService consents;
    private final SettingsService settings;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final SessionRegistryService registries;
    private final ApplicationEventPublisher events;
    private final ExerciseMergeRepository merges;
    private final ExerciseMergeItemRepository mergeItems;
    private final ExerciseDuplicateDismissalRepository dismissals;
    private final GymUnits gymUnits;

    ExerciseService(
            ExerciseRepository exercises,
            MuscleRepository muscles,
            MuscleGroupRepository groups,
            ExerciseHistory history,
            ExerciseProposer proposer,
            ExerciseCatalog catalog,
            RowLevelSecurity rowLevelSecurity,
            ConsentService consents,
            SettingsService settings,
            TransactionTemplate transactions,
            Clock clock,
            SessionRegistryService registries,
            ApplicationEventPublisher events,
            ExerciseMergeRepository merges,
            ExerciseMergeItemRepository mergeItems,
            ExerciseDuplicateDismissalRepository dismissals,
            GymUnits gymUnits) {
        this.gymUnits = gymUnits;
        this.exercises = exercises;
        this.muscles = muscles;
        this.groups = groups;
        this.history = history;
        this.proposer = proposer;
        this.catalog = catalog;
        this.rowLevelSecurity = rowLevelSecurity;
        this.consents = consents;
        this.settings = settings;
        this.transactions = transactions;
        this.clock = clock;
        this.registries = registries;
        this.events = events;
        this.merges = merges;
        this.mergeItems = mergeItems;
        this.dismissals = dismissals;
    }

    // --- Muscles (FR-TRN-03) ---

    @Transactional(readOnly = true)
    public ExerciseApi.MuscleGroupsResponse muscles(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Map<UUID, List<Muscle>> byGroup =
                muscles.findAllByOrderByOrdAscNameAsc().stream().collect(Collectors.groupingBy(Muscle::getGroupId));
        return new ExerciseApi.MuscleGroupsResponse(groups.findAllByOrderByOrdAscNameAsc().stream()
                .map(group -> new ExerciseApi.MuscleGroupItem(
                        group.getId(),
                        group.getKey(),
                        group.getName(),
                        group.getUserId() != null,
                        byGroup.getOrDefault(group.getId(), List.of()).stream()
                                .map(m -> new ExerciseApi.MuscleItem(
                                        m.getId(), m.getKey(), m.getName(), m.getUserId() != null))
                                .toList()))
                .toList());
    }

    @Transactional
    public ExerciseApi.MuscleGroupsResponse addMuscle(UUID userId, ExerciseApi.AddMuscleRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        MuscleGroup group = groups.findById(request.groupId()).orElseThrow(() -> notFound("muscle group"));
        if (muscles.countByUserId(userId) >= MAX_OWN_MUSCLES) {
            throw problem(HttpStatus.CONFLICT, "You can add at most " + MAX_OWN_MUSCLES + " muscles of your own.");
        }
        String name = request.name().strip();
        String key = "own_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        muscles.saveAndFlush(new Muscle(UUID.randomUUID(), userId, group.getId(), key, name, 100));
        return muscles(userId);
    }

    // --- Exercises (FR-TRN-01, FR-TRN-02) ---

    /**
     * The library, filtered.
     *
     * @param query matches names and aliases, ignoring case
     * @param muscle a muscle key or a group key
     */
    @Transactional(readOnly = true)
    public ExerciseApi.ExercisesResponse list(
            UUID userId, String query, String muscle, Equipment equipment, boolean includeArchived) {
        return list(userId, query, muscle, equipment, includeArchived, false);
    }

    /**
     * The library, filtered.
     *
     * @param logged only exercises with a counted set in a finished session
     */
    @Transactional(readOnly = true)
    public ExerciseApi.ExercisesResponse list(
            UUID userId, String query, String muscle, Equipment equipment, boolean includeArchived, boolean logged) {
        rowLevelSecurity.bindUser(userId);
        Set<UUID> withHistory = logged ? history.withHistory(userId) : null;
        Lookup lookup = lookup();
        Set<UUID> muscleFilter = muscle == null ? null : lookup.matching(muscle);
        String q = query == null || query.isBlank() ? null : query.strip().toLowerCase(Locale.ROOT);
        List<Exercise> all = includeArchived
                ? exercises.findByUserIdOrderByNameAsc(userId)
                : exercises.findByUserIdAndArchivedAtIsNullOrderByNameAsc(userId);
        return new ExerciseApi.ExercisesResponse(all.stream()
                .filter(e -> withHistory == null || withHistory.contains(e.getId()))
                .filter(e -> equipment == null || e.getEquipment() == equipment)
                .filter(e -> q == null || matches(e, q))
                .filter(e -> muscleFilter == null
                        || e.getMuscles().stream().anyMatch(m -> muscleFilter.contains(m.muscleId())))
                .map(e -> toApi(e, lookup))
                .toList());
    }

    /** Exercises in the library that are likely the same one: their names share their words. */
    @Transactional(readOnly = true)
    public ExerciseApi.ExerciseDuplicatesResponse duplicates(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Lookup lookup = lookup();
        Map<UUID, Exercise> byId = new LinkedHashMap<>();
        Map<UUID, List<String>> names = new LinkedHashMap<>();
        for (Exercise e : exercises.findByUserIdAndArchivedAtIsNullOrderByNameAsc(userId)) {
            byId.put(e.getId(), e);
            List<String> all = new ArrayList<>();
            all.add(e.getName());
            all.addAll(e.getAliases());
            names.put(e.getId(), all);
        }
        Set<String> dismissed = dismissals.findByUserId(userId).stream()
                .map(ExerciseDuplicateDismissal::getGroupKey)
                .collect(Collectors.toSet());
        return new ExerciseApi.ExerciseDuplicatesResponse(ExerciseDuplicates.groups(names).stream()
                .filter(group -> !dismissed.contains(ExerciseDuplicateDismissal.keyOf(group)))
                .map(group -> new ExerciseApi.ExerciseDuplicateGroup(
                        group.stream().map(id -> toApi(byId.get(id), lookup)).toList()))
                .toList());
    }

    @Transactional(readOnly = true)
    public ExerciseApi.ExerciseItem get(UUID userId, UUID exerciseId) {
        rowLevelSecurity.bindUser(userId);
        return toApi(load(userId, exerciseId), lookup());
    }

    @Transactional
    public ExerciseApi.ExerciseItem create(UUID userId, ExerciseApi.CreateExerciseRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        requireRoom(userId, 1);
        Lookup lookup = lookup();
        Exercise exercise = new Exercise(UUID.randomUUID(), userId);
        exercise.setName(cleanName(request.name()));
        exercise.setAliases(cleanAliases(request.aliases(), exercise.getName()));
        exercise.setEquipment(request.equipment());
        ExerciseApi.WeightUnitChoice choice = request.weightUnit();
        if (choice != null) {
            exercise.setWeightUnit(choice.own());
        }
        // The base and step are in the unit the exercise ends up with (FR-TRN-49).
        WeightUnit unit = gymUnits.of(userId, exercise);
        exercise.setWeightRule(request.weightRule(), requireBase(request.weightRule(), request.baseLoad()), unit);
        exercise.setWeightStep(request.weightStep(), unit);
        exercise.setDefaultRestSeconds(
                request.defaultRestSeconds() == null ? defaultRest(userId) : request.defaultRestSeconds());
        exercise.setNotes(request.notes() == null ? "" : request.notes().strip());
        exercise.setMuscles(assignments(userId, request.muscles(), lookup));
        exercise.setReviewed(true);
        // A new exercise starts from its session type's quantities, and can be changed (FR-TRN-40).
        SessionRegistry registry = registries.registry(userId);
        Optional<SessionRegistry.Type> type = registry.resolve(request.sessionTypeId(), null, false, true);
        if (request.sessionTypeId() != null
                && type.map(t -> !request.sessionTypeId().equals(t.id())).orElse(true)) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "No such session type.");
        }
        exercise.setSessionTypeId(request.sessionTypeId());
        exercise.setRecords(
                request.records() != null
                        ? request.records()
                        : SetRecords.parse(
                                type.map(SessionRegistry.Type::setRecords).orElse(List.of())),
                cleanUnit(request.unit()));
        requireUniqueName(userId, exercise.getName(), null);
        return toApi(exercises.saveAndFlush(exercise), lookup);
    }

    @Transactional
    public ExerciseApi.ExerciseItem update(UUID userId, UUID exerciseId, ExerciseApi.UpdateExerciseRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        Lookup lookup = lookup();
        Exercise exercise = load(userId, exerciseId);
        if (request.name() != null) {
            String name = cleanName(request.name());
            requireUniqueName(userId, name, exercise.getId());
            exercise.setName(name);
        }
        if (request.aliases() != null) {
            exercise.setAliases(cleanAliases(request.aliases(), exercise.getName()));
        }
        if (request.equipment() != null) {
            exercise.setEquipment(request.equipment());
        }
        WeightRule oldRule = exercise.getWeightRule();
        BigDecimal oldBaseKg = exercise.getBaseLoadUnit().toKg(exercise.getBaseLoad());
        ExerciseApi.WeightUnitChoice choice = request.weightUnit();
        if (choice != null) {
            exercise.setWeightUnit(choice.own());
        }
        // The base and step are in the unit the exercise ends up with (FR-TRN-49).
        WeightUnit unit = gymUnits.of(userId, exercise);
        if (request.weightRule() != null || request.baseLoad() != null) {
            WeightRule rule = request.weightRule() == null ? exercise.getWeightRule() : request.weightRule();
            BigDecimal base = request.baseLoad() == null ? exercise.baseLoadIn(unit) : request.baseLoad();
            exercise.setWeightRule(rule, requireBase(rule, base), unit);
        }
        if (request.weightStep() != null) {
            exercise.setWeightStep(request.weightStep(), unit);
        }
        if (request.barLoad() != null) {
            exercise.setBarLoad(request.barLoad(), unit);
        }
        if (request.defaultRestSeconds() != null) {
            exercise.setDefaultRestSeconds(request.defaultRestSeconds());
        }
        if (request.notes() != null) {
            exercise.setNotes(request.notes().strip());
        }
        if (request.muscles() != null) {
            exercise.setMuscles(assignments(userId, request.muscles(), lookup));
        }
        if (request.records() != null || request.unit() != null) {
            exercise.setRecords(
                    request.records() != null ? request.records() : exercise.getRecords(),
                    request.unit() != null ? cleanUnit(request.unit()) : exercise.getUnit());
        }
        if (request.reviewed() != null) {
            exercise.setReviewed(request.reviewed());
        }
        boolean ruleChanged = exercise.getWeightRule() != oldRule
                || !sameLoad(exercise.getBaseLoadUnit().toKg(exercise.getBaseLoad()), oldBaseKg);
        exercises.saveAndFlush(exercise);
        if (ruleChanged && Boolean.TRUE.equals(request.recalculatePastSets())) {
            history.recount(userId, exercise);
        }
        return toApi(exercise, lookup);
    }

    /** Deletes an exercise, or archives it when it has history (FR-TRN-02). */
    @Transactional
    public ExerciseApi.RemoveExerciseResponse remove(UUID userId, UUID exerciseId) {
        rowLevelSecurity.bindUser(userId);
        Exercise exercise = load(userId, exerciseId);
        if (history.isUsed(userId, exerciseId)) {
            exercise.archive(clock.instant());
            exercises.saveAndFlush(exercise);
            return new ExerciseApi.RemoveExerciseResponse(true);
        }
        exercises.delete(exercise);
        exercises.flush();
        return new ExerciseApi.RemoveExerciseResponse(false);
    }

    /** Brings an archived exercise back into the library. */
    @Transactional
    public ExerciseApi.ExerciseItem restore(UUID userId, UUID exerciseId) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        Exercise exercise = load(userId, exerciseId);
        if (exercise.isArchived()) {
            requireRoom(userId, 1);
            requireUniqueName(userId, exercise.getName(), exercise.getId());
            exercise.restore();
            exercises.saveAndFlush(exercise);
        }
        return toApi(exercise, lookup());
    }

    /**
     * Merges a duplicate into the exercise to keep: its sets and template entries move across, its
     * name and aliases become aliases of the one kept, and it is archived.
     */
    @Transactional
    public ExerciseApi.ExerciseMergeResult merge(UUID userId, UUID exerciseId, UUID intoId) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        if (exerciseId.equals(intoId)) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "An exercise can't be merged into itself.");
        }
        Exercise source = load(userId, exerciseId);
        Exercise target = load(userId, intoId);
        if (target.isArchived()) {
            throw problem(HttpStatus.CONFLICT, "Merge into an exercise that isn't archived.");
        }
        List<String> aliases = new ArrayList<>(target.getAliases());
        aliases.add(source.getName());
        aliases.addAll(source.getAliases());
        target.setAliases(cleanAliases(aliases, target.getName()));
        ExerciseHistory.Moved moved = history.move(userId, source, target);
        // Records from the first moved set on compare against both exercises' sets now (FR-TRN-13).
        moved.from().ifPresent(from -> events.publishEvent(new ExerciseMergedEvent(userId, target.getId(), from)));
        Instant now = clock.instant();
        source.mergeInto(target.getId(), now);
        exercises.saveAll(List.of(source, target));
        ExerciseMerge merge =
                merges.save(new ExerciseMerge(UUID.randomUUID(), userId, source.getId(), target.getId(), now));
        List<ExerciseMergeItem> items = new ArrayList<>();
        moved.templateIds()
                .forEach(id ->
                        items.add(new ExerciseMergeItem(userId, merge.getId(), ExerciseMergeItem.Kind.TEMPLATE, id)));
        moved.workoutIds()
                .forEach(id ->
                        items.add(new ExerciseMergeItem(userId, merge.getId(), ExerciseMergeItem.Kind.WORKOUT, id)));
        moved.setIds()
                .forEach(id -> items.add(new ExerciseMergeItem(userId, merge.getId(), ExerciseMergeItem.Kind.SET, id)));
        mergeItems.saveAll(items);
        exercises.flush();
        return new ExerciseApi.ExerciseMergeResult(toApi(target, lookup()), merge.getId());
    }

    /**
     * Undoes a merge (FR-TRN-02, D61): what it moved goes back to the duplicate, the names it added
     * come off the exercise kept, the duplicate is restored and records are worked out again. Sets
     * logged to the exercise kept since stay with it.
     */
    @Transactional
    public ExerciseApi.ExerciseItem undoMerge(UUID userId, UUID mergeId) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        ExerciseMerge merge = merges.findByIdAndUserId(mergeId, userId).orElseThrow(() -> notFound("merge"));
        if (merge.isUndone()) {
            throw problem(HttpStatus.CONFLICT, "That merge has already been undone.");
        }
        Exercise source = load(userId, merge.getFromExerciseId());
        Exercise target = load(userId, merge.getIntoExerciseId());
        if (!Objects.equals(target.getId(), source.getMergedIntoId())) {
            throw problem(HttpStatus.CONFLICT, "That exercise has changed since the merge, so it can't be undone.");
        }
        Map<ExerciseMergeItem.Kind, List<UUID>> byKind = mergeItems.findByMergeId(merge.getId()).stream()
                .collect(Collectors.groupingBy(
                        ExerciseMergeItem::getKind,
                        Collectors.mapping(ExerciseMergeItem::getItemId, Collectors.toList())));
        ExerciseHistory.Moved moved = new ExerciseHistory.Moved(
                byKind.getOrDefault(ExerciseMergeItem.Kind.TEMPLATE, List.of()),
                byKind.getOrDefault(ExerciseMergeItem.Kind.WORKOUT, List.of()),
                byKind.getOrDefault(ExerciseMergeItem.Kind.SET, List.of()),
                Optional.empty());
        Optional<Instant> from = history.moveBack(userId, moved, target.getId(), source.getId());
        Set<String> added = new HashSet<>();
        added.add(normal(source.getName()));
        source.getAliases().forEach(alias -> added.add(normal(alias)));
        target.setAliases(target.getAliases().stream()
                .filter(alias -> !added.contains(normal(alias)))
                .toList());
        source.restore();
        merge.undone(clock.instant());
        exercises.saveAll(List.of(source, target));
        merges.save(merge);
        exercises.flush();
        from.ifPresent(at -> events.publishEvent(new ExerciseMergedEvent(userId, source.getId(), at)));
        return toApi(source, lookup());
    }

    /** Marks a group of likely duplicates as not the same, so it isn't pointed out again (FR-TRN-02). */
    @Transactional
    public void dismissDuplicates(UUID userId, List<UUID> exerciseIds) {
        rowLevelSecurity.bindUser(userId);
        if (exerciseIds.stream().distinct().count() < 2) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "Name two or more exercises.");
        }
        exerciseIds.forEach(id -> load(userId, id));
        String key = ExerciseDuplicateDismissal.keyOf(exerciseIds);
        if (!dismissals.existsByUserIdAndGroupKey(userId, key)) {
            dismissals.save(new ExerciseDuplicateDismissal(userId, key));
        }
    }

    /**
     * Adds the exercises named in a gym log's block grid (FR-TRN-02). Names already in the library,
     * by name or alias, are matched rather than added. New exercises carry the coach's proposal for
     * equipment, muscles, weight rule and step, marked for review. Claude is called outside any
     * database transaction.
     */
    public ExerciseApi.ImportExercisesResponse importFromGrid(UUID userId, ExerciseApi.ImportExercisesRequest request) {
        ImportPlan plan = transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            requireHealthDataConsent(userId);
            Map<String, Exercise> known = new LinkedHashMap<>();
            for (Exercise e : exercises.findByUserIdAndArchivedAtIsNullOrderByNameAsc(userId)) {
                known.putIfAbsent(normal(e.getName()), e);
                e.getAliases().forEach(alias -> known.putIfAbsent(normal(alias), e));
            }
            Map<String, ExerciseProposer.Named> wanted = new LinkedHashMap<>();
            Set<UUID> existing = new LinkedHashSet<>();
            for (ExerciseApi.ImportSession session : request.sessions()) {
                for (String raw : session.exercises()) {
                    String name = cleanName(raw);
                    Exercise match = known.get(normal(name));
                    if (match != null) {
                        existing.add(match.getId());
                    } else {
                        wanted.putIfAbsent(
                                normal(name),
                                new ExerciseProposer.Named(name, session.name().strip()));
                    }
                }
            }
            return new ImportPlan(
                    List.copyOf(wanted.values()),
                    List.copyOf(existing),
                    consents.isCurrent(userId, ConsentKind.AI_PROCESSING),
                    lookup().keys());
        });

        List<ExerciseProposer.Proposal> proposals = plan.ask() && !plan.wanted().isEmpty()
                ? proposer.propose(userId, plan.wanted(), plan.muscleKeys())
                : List.of();
        Map<String, ExerciseProposer.Proposal> byName = new LinkedHashMap<>();
        proposals.forEach(p -> {
            if (p.name() != null) {
                byName.putIfAbsent(normal(p.name()), p);
            }
        });

        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            requireRoom(userId, plan.wanted().size());
            Lookup lookup = lookup();
            int rest = defaultRest(userId);
            boolean together = bothTogether(userId);
            List<Exercise> created = new ArrayList<>();
            for (ExerciseProposer.Named named : plan.wanted()) {
                Exercise exercise = new Exercise(UUID.randomUUID(), userId);
                exercise.setName(named.name());
                exercise.setDefaultRestSeconds(rest);
                exercise.setReviewed(false);
                apply(exercise, byName.get(normal(named.name())), lookup);
                if (together && countsOneSide(exercise.getWeightRule())) {
                    exercise.setWeightRule(WeightRule.AS_SHOWN, null);
                }
                created.add(exercise);
            }
            exercises.saveAllAndFlush(created);
            List<ExerciseApi.ExerciseItem> existing = exercises.findByUserIdAndIdIn(userId, plan.existing()).stream()
                    .sorted(Comparator.comparing(Exercise::getName))
                    .map(e -> toApi(e, lookup))
                    .toList();
            return new ExerciseApi.ImportExercisesResponse(
                    created.stream().map(e -> toApi(e, lookup)).toList(), existing, !proposals.isEmpty());
        });
    }

    // --- The starter library (FR-TRN-02) ---

    /** The starter exercises you haven't got yet, by key, name or alias. */
    @Transactional(readOnly = true)
    public ExerciseApi.CatalogExercisesResponse catalog(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Lookup lookup = lookup();
        Held held = held(userId);
        return new ExerciseApi.CatalogExercisesResponse(
                catalog.all().stream()
                        .filter(entry -> held.match(entry) == null)
                        .map(entry -> toApi(entry, lookup))
                        .toList(),
                ExerciseCatalog.CREDIT);
    }

    /** A starter exercise's name. */
    String catalogName(String key) {
        return catalog.find(key).map(ExerciseCatalog.Entry::name).orElse(key);
    }

    /**
     * Adds a starter exercise to your library and returns it. If you already have it, by key, name or
     * alias, that exercise is returned instead, so adding twice changes nothing.
     */
    @Transactional
    public ExerciseApi.ExerciseItem addFromCatalog(UUID userId, String key) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        ExerciseCatalog.Entry entry = catalog.find(key).orElseThrow(() -> notFound("starter exercise"));
        Lookup lookup = lookup();
        return toApi(adopt(userId, List.of(entry.key()), lookup).get(entry.key()), lookup);
    }

    /**
     * Your exercise for each starter key: the one you already have, by key, name or alias, or a new
     * copy of the starter exercise. The caller's transaction is bound to the user and has checked
     * consent.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    Map<String, Exercise> adopt(UUID userId, Collection<String> keys, Lookup lookup) {
        Held held = held(userId);
        Map<String, Exercise> result = new LinkedHashMap<>();
        List<ExerciseCatalog.Entry> missing = new ArrayList<>();
        for (String key : new LinkedHashSet<>(keys)) {
            ExerciseCatalog.Entry entry = catalog.find(key).orElseThrow(() -> notFound("starter exercise"));
            Exercise match = held.match(entry);
            if (match == null) {
                missing.add(entry);
                continue;
            }
            if (match.getCatalogKey() == null && !held.byKey().containsKey(key)) {
                match.setCatalogKey(key);
                held.byKey().put(key, match);
                exercises.save(match);
            }
            result.put(key, match);
        }
        requireRoom(userId, missing.size());
        int rest = missing.isEmpty() ? 0 : defaultRest(userId);
        boolean together = !missing.isEmpty() && bothTogether(userId);
        for (ExerciseCatalog.Entry entry : missing) {
            Exercise exercise = new Exercise(UUID.randomUUID(), userId);
            exercise.setName(entry.name());
            exercise.setAliases(cleanAliases(entry.aliases(), entry.name()));
            exercise.setEquipment(entry.equipment());
            exercise.setWeightStep(entry.weightStep());
            exercise.setDefaultRestSeconds(rest);
            if (together && countsOneSide(entry.weightRule())) {
                exercise.setWeightRule(WeightRule.AS_SHOWN, null);
                exercise.setNotes(BOTH_TOGETHER_NOTE);
            } else {
                exercise.setWeightRule(entry.weightRule(), null);
                exercise.setNotes(entry.notes());
            }
            exercise.setReviewed(true);
            exercise.setCatalogKey(entry.key());
            exercise.setMuscles(catalogMuscles(userId, entry, lookup));
            result.put(entry.key(), exercises.save(exercise));
        }
        exercises.flush();
        return result;
    }

    private Held held(UUID userId) {
        Map<String, Exercise> byKey = new LinkedHashMap<>();
        Map<String, Exercise> byName = new LinkedHashMap<>();
        for (Exercise e : exercises.findByUserIdAndArchivedAtIsNullOrderByNameAsc(userId)) {
            if (e.getCatalogKey() != null) {
                byKey.putIfAbsent(e.getCatalogKey(), e);
            }
            byName.putIfAbsent(normal(e.getName()), e);
        }
        // Names win over aliases, so an alias never hides an exercise that has that name.
        for (Exercise e : exercises.findByUserIdAndArchivedAtIsNullOrderByNameAsc(userId)) {
            e.getAliases().forEach(alias -> byName.putIfAbsent(normal(alias), e));
        }
        return new Held(byKey, byName);
    }

    private Set<ExerciseMuscle> catalogMuscles(UUID userId, ExerciseCatalog.Entry entry, Lookup lookup) {
        Set<ExerciseMuscle> assigned = new LinkedHashSet<>();
        Set<UUID> seen = new HashSet<>();
        entry.primaryMuscles()
                .forEach(key -> lookup.byKey(key)
                        .filter(m -> seen.add(m.getId()))
                        .ifPresent(m -> assigned.add(new ExerciseMuscle(m.getId(), userId, MuscleRole.PRIMARY))));
        entry.secondaryMuscles()
                .forEach(key -> lookup.byKey(key)
                        .filter(m -> seen.add(m.getId()))
                        .ifPresent(m -> assigned.add(new ExerciseMuscle(m.getId(), userId, MuscleRole.SECONDARY))));
        return assigned;
    }

    private static ExerciseApi.CatalogExerciseItem toApi(ExerciseCatalog.Entry entry, Lookup lookup) {
        List<ExerciseApi.ExerciseMuscleItem> muscles = new ArrayList<>();
        entry.primaryMuscles()
                .forEach(key ->
                        lookup.byKey(key).ifPresent(m -> muscles.add(muscleItem(m, lookup, MuscleRole.PRIMARY))));
        entry.secondaryMuscles()
                .forEach(key ->
                        lookup.byKey(key).ifPresent(m -> muscles.add(muscleItem(m, lookup, MuscleRole.SECONDARY))));
        return new ExerciseApi.CatalogExerciseItem(
                entry.key(),
                entry.name(),
                entry.aliases(),
                entry.equipment(),
                entry.weightRule(),
                entry.weightStep(),
                entry.notes(),
                muscles);
    }

    private static ExerciseApi.ExerciseMuscleItem muscleItem(Muscle m, Lookup lookup, MuscleRole role) {
        return new ExerciseApi.ExerciseMuscleItem(
                m.getId(), m.getKey(), m.getName(), lookup.groupKey(m.getGroupId()), role);
    }

    /** Your exercises in use, by starter key and by name or alias. */
    private record Held(Map<String, Exercise> byKey, Map<String, Exercise> byName) {

        Exercise match(ExerciseCatalog.Entry entry) {
            Exercise byCatalogKey = byKey.get(entry.key());
            if (byCatalogKey != null) {
                return byCatalogKey;
            }
            for (String name : entry.names()) {
                Exercise e = byName.get(normal(name));
                if (e != null) {
                    return e;
                }
            }
            return null;
        }
    }

    /** Exercises by id, for other parts of training. The caller's transaction is bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Map<UUID, Exercise> byId(UUID userId, Collection<UUID> ids) {
        return exercises.findByUserIdAndIdIn(userId, ids).stream()
                .collect(Collectors.toMap(Exercise::getId, Function.identity()));
    }

    /** Muscles and groups, for attribution. The caller's transaction is bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Lookup lookup() {
        Map<UUID, MuscleGroup> groupsById = groups.findAllByOrderByOrdAscNameAsc().stream()
                .collect(Collectors.toMap(MuscleGroup::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Map<UUID, Muscle> musclesById = muscles.findAllByOrderByOrdAscNameAsc().stream()
                .collect(Collectors.toMap(Muscle::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        return new Lookup(groupsById, musclesById);
    }

    Exercise load(UUID userId, UUID exerciseId) {
        return exercises.findByIdAndUserId(exerciseId, userId).orElseThrow(() -> notFound("exercise"));
    }

    ExerciseApi.ExerciseItem toApi(Exercise e, Lookup lookup) {
        List<ExerciseApi.ExerciseMuscleItem> items = e.getMuscles().stream()
                .map(m -> lookup.muscle(m.muscleId())
                        .map(muscle -> new ExerciseApi.ExerciseMuscleItem(
                                muscle.getId(),
                                muscle.getKey(),
                                muscle.getName(),
                                lookup.groupKey(muscle.getGroupId()),
                                m.role()))
                        .orElse(null))
                .filter(java.util.Objects::nonNull)
                .sorted(Comparator.comparing(ExerciseApi.ExerciseMuscleItem::role)
                        .thenComparing(item -> lookup.order(item.muscleId())))
                .toList();
        WeightUnit unit = gymUnits.of(e.getUserId(), e);
        return new ExerciseApi.ExerciseItem(
                e.getId(),
                e.getName(),
                e.getAliases(),
                e.getEquipment(),
                e.getWeightRule(),
                e.baseLoadIn(unit),
                e.stepIn(unit),
                e.getDefaultRestSeconds(),
                e.getNotes(),
                e.isReviewed(),
                items,
                e.getArchivedAt(),
                e.getMergedIntoId(),
                e.getCatalogKey(),
                e.getRecords(),
                e.getUnit(),
                e.getSessionTypeId(),
                unit,
                e.getWeightUnit(),
                e.barLoadIn(unit));
    }

    private static String cleanUnit(String unit) {
        return unit == null || unit.isBlank() ? null : unit.strip();
    }

    // --- Dumbbell pairs and two-sided exercises (FR-TRN-22) ---

    /**
     * Whether you enter both dumbbells, handles or sides together, so they count as entered ({@code
     * training.pairsEnteredAs}), rather than one side counted twice.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    boolean bothTogether(UUID userId) {
        return BOTH_TOGETHER.equals(
                settings.value(userId, "training.pairsEnteredAs").stringValue());
    }

    static boolean countsOneSide(WeightRule rule) {
        return rule == WeightRule.DUMBBELL_PAIR || rule == WeightRule.EACH_SIDE;
    }

    /**
     * Your exercises that would count one side twice, which, when you enter both together, switch to
     * counting the weight as entered, with their logged sets recounted. Sessions' records follow when
     * they're next worked out.
     *
     * @param write false to only say which would switch
     * @return the exercises switched, or that would be
     */
    @Transactional(propagation = Propagation.MANDATORY)
    List<Exercise> enterPairsTogether(UUID userId, boolean write) {
        if (!bothTogether(userId)) {
            return List.of();
        }
        List<Exercise> switching = exercises.findByUserIdOrderByNameAsc(userId).stream()
                .filter(e -> countsOneSide(e.getWeightRule()))
                .toList();
        if (!write) {
            return switching;
        }
        for (Exercise exercise : switching) {
            String catalogNote = exercise.getCatalogKey() == null
                    ? null
                    : catalog.find(exercise.getCatalogKey())
                            .map(ExerciseCatalog.Entry::notes)
                            .orElse(null);
            exercise.setWeightRule(WeightRule.AS_SHOWN, null);
            String notes = exercise.getNotes();
            if (notes == null || notes.isBlank() || notes.equals(catalogNote)) {
                exercise.setNotes(BOTH_TOGETHER_NOTE);
            }
            exercises.saveAndFlush(exercise);
            history.recount(userId, exercise);
        }
        return switching;
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    int defaultRest(UUID userId) {
        return settings.value(userId, "training.defaultRestSeconds").intValue();
    }

    private void apply(Exercise exercise, ExerciseProposer.Proposal proposal, Lookup lookup) {
        if (proposal == null) {
            exercise.setEquipment(Equipment.OTHER);
            exercise.setWeightRule(WeightRule.AS_SHOWN, null);
            exercise.setWeightStep(DEFAULT_STEP);
            return;
        }
        exercise.setEquipment(proposal.equipment() == null ? Equipment.OTHER : proposal.equipment());
        WeightRule rule = proposal.weightRule() == null ? WeightRule.AS_SHOWN : proposal.weightRule();
        if (rule == WeightRule.BASE_PLUS
                && (proposal.baseLoad() == null || proposal.baseLoad().signum() < 0)) {
            rule = WeightRule.AS_SHOWN;
        }
        exercise.setWeightRule(rule, proposal.baseLoad());
        BigDecimal step = proposal.weightStep();
        exercise.setWeightStep(
                step == null || step.signum() <= 0 || step.compareTo(BigDecimal.valueOf(100)) > 0
                        ? DEFAULT_STEP
                        : step);
        Set<ExerciseMuscle> assigned = new LinkedHashSet<>();
        Set<UUID> seen = new HashSet<>();
        for (String key : proposal.primaryMuscles()) {
            lookup.byKey(key)
                    .filter(m -> seen.add(m.getId()))
                    .ifPresent(
                            m -> assigned.add(new ExerciseMuscle(m.getId(), exercise.getUserId(), MuscleRole.PRIMARY)));
        }
        for (String key : proposal.secondaryMuscles()) {
            lookup.byKey(key)
                    .filter(m -> seen.add(m.getId()))
                    .ifPresent(m ->
                            assigned.add(new ExerciseMuscle(m.getId(), exercise.getUserId(), MuscleRole.SECONDARY)));
        }
        exercise.setMuscles(assigned);
    }

    private Set<ExerciseMuscle> assignments(UUID userId, List<ExerciseApi.MuscleAssignment> requested, Lookup lookup) {
        if (requested == null) {
            return Set.of();
        }
        Map<UUID, ExerciseMuscle> byMuscle = new LinkedHashMap<>();
        for (ExerciseApi.MuscleAssignment assignment : requested) {
            if (lookup.muscle(assignment.muscleId()).isEmpty()) {
                throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "No such muscle");
            }
            byMuscle.put(assignment.muscleId(), new ExerciseMuscle(assignment.muscleId(), userId, assignment.role()));
        }
        return new LinkedHashSet<>(byMuscle.values());
    }

    private void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw problem(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }

    private void requireRoom(UUID userId, int adding) {
        if (exercises.countByUserIdAndArchivedAtIsNull(userId) + adding > MAX_EXERCISES) {
            throw problem(HttpStatus.CONFLICT, "Your library can hold at most " + MAX_EXERCISES + " exercises.");
        }
    }

    private void requireUniqueName(UUID userId, String name, UUID except) {
        boolean taken = exercises.findByUserIdAndArchivedAtIsNullOrderByNameAsc(userId).stream()
                .anyMatch(e -> !java.util.Objects.equals(e.getId(), except)
                        && normal(e.getName()).equals(normal(name)));
        if (taken) {
            throw problem(HttpStatus.CONFLICT, "You already have an exercise with that name.");
        }
    }

    private static BigDecimal requireBase(WeightRule rule, BigDecimal base) {
        if (rule == WeightRule.BASE_PLUS && base == null) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "A fixed base plus added rule needs the base load.");
        }
        return base;
    }

    private static boolean sameLoad(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private static boolean matches(Exercise e, String q) {
        return e.getName().toLowerCase(Locale.ROOT).contains(q)
                || e.getAliases().stream()
                        .anyMatch(a -> a.toLowerCase(Locale.ROOT).contains(q));
    }

    private static String cleanName(String name) {
        return name.strip().replaceAll("\\s+", " ");
    }

    private static List<String> cleanAliases(List<String> aliases, String name) {
        if (aliases == null) {
            return List.of();
        }
        Map<String, String> unique = new LinkedHashMap<>();
        aliases.stream()
                .map(ExerciseService::cleanName)
                .filter(a -> !a.isEmpty() && !normal(a).equals(normal(name)))
                .forEach(a -> unique.putIfAbsent(normal(a), a));
        return unique.values().stream().limit(ExerciseApi.MAX_ALIASES).toList();
    }

    static String normal(String name) {
        return name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private record ImportPlan(
            List<ExerciseProposer.Named> wanted, List<UUID> existing, boolean ask, List<String> muscleKeys) {}

    /** Muscles and groups by id, for one request. */
    record Lookup(Map<UUID, MuscleGroup> groups, Map<UUID, Muscle> muscles) {

        Optional<Muscle> muscle(UUID id) {
            return Optional.ofNullable(muscles.get(id));
        }

        Optional<Muscle> byKey(String key) {
            return muscles.values().stream().filter(m -> m.getKey().equals(key)).findFirst();
        }

        String groupKey(UUID groupId) {
            MuscleGroup group = groups.get(groupId);
            return group == null ? "" : group.getKey();
        }

        int order(UUID muscleId) {
            int i = 0;
            for (UUID id : muscles.keySet()) {
                if (id.equals(muscleId)) {
                    return i;
                }
                i++;
            }
            return i;
        }

        List<String> keys() {
            return muscles.values().stream().map(Muscle::getKey).toList();
        }

        /** The muscles a muscle key or group key stands for. */
        Set<UUID> matching(String key) {
            Set<UUID> groupIds = groups.values().stream()
                    .filter(g -> g.getKey().equals(key))
                    .map(MuscleGroup::getId)
                    .collect(Collectors.toSet());
            return muscles.values().stream()
                    .filter(m -> m.getKey().equals(key) || groupIds.contains(m.getGroupId()))
                    .map(Muscle::getId)
                    .collect(Collectors.toSet());
        }
    }
}
