package app.relentless.training;

import static app.relentless.training.TrainingProblems.notFound;
import static app.relentless.training.TrainingProblems.problem;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.library.LibraryService;
import app.relentless.sessions.SessionCatalog;
import app.relentless.sessions.SessionCatalog.SetRecord;
import app.relentless.sessions.SessionRecordedTotals;
import app.relentless.sessions.SessionRegistry;
import app.relentless.settings.SettingsService;
import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Logging a session (FR-TRN-07 to FR-TRN-15): starting it from the block's next session, logging
 * and editing sets, changing exercises mid-session, and finishing with a summary, records and
 * calories. Every write returns the whole overview, so the phone redraws from one response.
 *
 * <p>Ids are made on the phone, and logging a set with a known id replaces it, so a session logged
 * offline can be replayed safely when the phone is back online (FR-TRN-15).
 */
@Service
public class WorkoutService {

    private final WorkoutSessionRepository sessions;
    private final WorkoutExerciseRepository workoutExercises;
    private final SetEntryRepository sets;
    private final PersonalRecordRepository records;
    private final ExerciseService exercises;
    private final BlockService blocks;
    private final TrainingHistory history;
    private final UserCalendar calendar;
    private final Bodyweights bodyweights;
    private final WatchSessions watch;
    private final TrainingActivities activities;
    private final RemovedWorkouts removed;
    private final LibraryService library;
    private final SettingsService settings;
    private final ConsentService consents;
    private final RowLevelSecurity rowLevelSecurity;
    private final Clock clock;
    private final SessionEnergy energy;
    private final WorkoutOverview overview;
    private final SessionRecordedTotals recordedTotals;

    WorkoutService(
            WorkoutSessionRepository sessions,
            WorkoutExerciseRepository workoutExercises,
            SetEntryRepository sets,
            PersonalRecordRepository records,
            ExerciseService exercises,
            BlockService blocks,
            TrainingHistory history,
            UserCalendar calendar,
            Bodyweights bodyweights,
            WatchSessions watch,
            TrainingActivities activities,
            RemovedWorkouts removed,
            LibraryService library,
            SettingsService settings,
            ConsentService consents,
            RowLevelSecurity rowLevelSecurity,
            Clock clock,
            SessionEnergy energy,
            WorkoutOverview overview,
            SessionRecordedTotals recordedTotals) {
        this.sessions = sessions;
        this.workoutExercises = workoutExercises;
        this.sets = sets;
        this.records = records;
        this.exercises = exercises;
        this.blocks = blocks;
        this.history = history;
        this.calendar = calendar;
        this.bodyweights = bodyweights;
        this.watch = watch;
        this.activities = activities;
        this.removed = removed;
        this.library = library;
        this.settings = settings;
        this.consents = consents;
        this.rowLevelSecurity = rowLevelSecurity;
        this.clock = clock;
        this.energy = energy;
        this.overview = overview;
        this.recordedTotals = recordedTotals;
    }

    /**
     * The session's category, which says how the coach reviews it (FR-TRN-41, FR-COACH-03); empty
     * if the session is gone.
     */
    @Transactional(readOnly = true)
    public Optional<SessionRegistry.Category> category(UUID userId, UUID sessionId) {
        rowLevelSecurity.bindUser(userId);
        return sessions.findByIdAndUserId(sessionId, userId)
                .flatMap(session -> energy.type(userId, session))
                .map(SessionRegistry.Type::category);
    }

    /** Whether the user has this session. */
    @Transactional(readOnly = true)
    public boolean exists(UUID userId, UUID sessionId) {
        rowLevelSecurity.bindUser(userId);
        return sessions.findByIdAndUserId(sessionId, userId).isPresent();
    }

    /** Whether the session was started from a clinician's plan (FR-TRN-43). */
    @Transactional(readOnly = true)
    public boolean fromClinicianPlan(UUID userId, UUID sessionId) {
        rowLevelSecurity.bindUser(userId);
        return sessions.findByIdAndUserId(sessionId, userId)
                .map(WorkoutSession::getSessionTemplateId)
                .flatMap(template -> blocks.template(userId, template))
                .map(SessionTemplate::isClinicianPlan)
                .orElse(false);
    }

    /** Sessions a record of a clinician's plan holds at most. */
    static final int PLAN_RECORD_SESSIONS = 60;

    /**
     * What was done of a clinician's plan since it was set or last reviewed (FR-TRN-43). It counts
     * sessions of the same plan in other blocks, such as a copy, which carries it over.
     */
    @Transactional(readOnly = true)
    public WorkoutApi.PlanRecord planRecord(UUID userId, UUID templateId) {
        rowLevelSecurity.bindUser(userId);
        SessionTemplate template = blocks.template(userId, templateId)
                .filter(SessionTemplate::isClinicianPlan)
                .orElseThrow(() -> TrainingProblems.notFound("clinician's plan"));
        String name = template.getName().strip();
        Set<UUID> same = blocks.all(userId).stream()
                .flatMap(b -> b.getSessions().stream())
                .filter(t -> t.isClinicianPlan() && t.getName().strip().equalsIgnoreCase(name))
                .map(SessionTemplate::getId)
                .collect(Collectors.toSet());
        LocalDate since = template.getSetOn();
        List<WorkoutSession> done = sessions
                .findByUserIdAndStatusAndSessionTemplateIdInOrderByStartedAtAsc(userId, WorkoutStatus.FINISHED, same)
                .stream()
                .filter(s -> since == null || !s.getOccurredOn().isBefore(since))
                .toList();
        List<WorkoutSession> latest = done.subList(Math.max(0, done.size() - PLAN_RECORD_SESSIONS), done.size());
        List<BlockApi.TemplateExerciseItem> planned = blocks.get(userId, template.getBlockId()).sessions().stream()
                .filter(s -> s.id().equals(templateId))
                .findFirst()
                .map(BlockApi.SessionItem::exercises)
                .orElse(List.of());
        return new WorkoutApi.PlanRecord(
                template.getName(),
                template.clinicianPlan(),
                since,
                planned,
                latest.stream().map(s -> overview.view(userId, s)).toList());
    }

    // --- The program cursor (FR-TRN-07, SPEC §5.6) ---

    @Transactional(readOnly = true)
    public WorkoutApi.NextSession next(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        UUID activeWorkout = sessions.findByUserIdAndStatus(userId, WorkoutStatus.ACTIVE)
                .map(WorkoutSession::getId)
                .orElse(null);
        Optional<Block> active = blocks.active(userId);
        if (active.isEmpty() || active.get().getSessions().isEmpty()) {
            return new WorkoutApi.NextSession(
                    active.map(Block::getId).orElse(null),
                    active.map(Block::getName).orElse(null),
                    null,
                    active.map(Block::getWeeks).orElse(null),
                    null,
                    null,
                    0,
                    0,
                    null,
                    null,
                    false,
                    activeWorkout);
        }
        Block block = active.get();
        Cursor cursor = cursor(userId, block);
        if (cursor.complete()) {
            return new WorkoutApi.NextSession(
                    block.getId(),
                    block.getName(),
                    null,
                    block.getWeeks(),
                    null,
                    null,
                    0,
                    0,
                    null,
                    null,
                    true,
                    activeWorkout);
        }
        SessionTemplate template = cursor.template();
        Optional<WorkoutSession> previous = history.previousSame(userId, template.getName(), clock.instant(), null);
        Map<UUID, LearnedDefaults.Learned> learnt = overview.learn(
                userId,
                template.getExercises().stream()
                        .map(TemplateExercise::getExerciseId)
                        .collect(Collectors.toSet()),
                clock.instant(),
                null);
        return new WorkoutApi.NextSession(
                block.getId(),
                block.getName(),
                cursor.weekNo(),
                block.getWeeks(),
                template.getId(),
                template.getName(),
                template.getExercises().size(),
                template.getExercises().stream()
                        .mapToInt(t -> plannedSets(t.getSets(), learnt.get(t.getExerciseId())))
                        .sum(),
                previous.map(WorkoutSession::getVolume).map(TrainingMaths::kg).orElse(null),
                previous.map(WorkoutSession::getId).orElse(null),
                false,
                activeWorkout);
    }

    /** Where the block is up to: the template after the last one finished, wrapping into the next week. */
    record Cursor(SessionTemplate template, int weekNo, boolean complete) {}

    Cursor cursor(UUID userId, Block block) {
        List<SessionTemplate> templates = block.getSessions();
        Map<UUID, Integer> position = new LinkedHashMap<>();
        for (int i = 0; i < templates.size(); i++) {
            position.put(templates.get(i).getId(), i);
        }
        List<WorkoutSession> done = sessions
                .findByUserIdAndBlockIdAndStatusOrderByStartedAtAsc(userId, block.getId(), WorkoutStatus.FINISHED)
                .stream()
                .filter(s -> s.getSessionTemplateId() != null && position.containsKey(s.getSessionTemplateId()))
                .filter(s -> s.getWeekNo() != null)
                .toList();
        int week = 1;
        int next = 0;
        if (!done.isEmpty()) {
            WorkoutSession last = done.getLast();
            week = last.getWeekNo();
            next = position.get(last.getSessionTemplateId()) + 1;
            if (next >= templates.size()) {
                next = 0;
                week++;
            }
        }
        if (week > block.getWeeks()) {
            return new Cursor(null, week, true);
        }
        return new Cursor(templates.get(next), week, false);
    }

    // --- Sessions ---

    @Transactional
    public WorkoutApi.WorkoutView start(UUID userId, WorkoutApi.StartWorkoutRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        if (request.id() != null) {
            Optional<WorkoutSession> existing = sessions.findByIdAndUserId(request.id(), userId);
            if (existing.isPresent()) {
                return overview.view(userId, existing.get());
            }
        }
        sessions.findByUserIdAndStatus(userId, WorkoutStatus.ACTIVE).ifPresent(s -> {
            throw problem(HttpStatus.CONFLICT, "Finish or discard the session under way first.");
        });
        Instant startedAt = request.startedAt() == null ? clock.instant() : request.startedAt();
        if (startedAt.isAfter(clock.instant().plus(Duration.ofMinutes(5)))) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "A session can't start in the future.");
        }
        UUID id = request.id() == null ? UUID.randomUUID() : request.id();
        SessionTemplate template = null;
        Block block = null;
        if (request.sessionTemplateId() != null) {
            block = blocks.all(userId).stream()
                    .filter(b -> b.getSessions().stream()
                            .anyMatch(s -> Objects.equals(s.getId(), request.sessionTemplateId())))
                    .findFirst()
                    .orElseThrow(() -> notFound("session template"));
            template = block.getSessions().stream()
                    .filter(s -> Objects.equals(s.getId(), request.sessionTemplateId()))
                    .findFirst()
                    .orElseThrow();
        } else if (request.name() == null || request.name().isBlank()) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "Name a session that isn't from your block.");
        }
        String name = request.name() != null && !request.name().isBlank()
                ? request.name().strip()
                : template.getName();
        WorkoutSession session = new WorkoutSession(id, userId, name, startedAt, calendar.dateOf(userId, startedAt));
        // Its type: the one picked, its template's, or what Train always was (FR-TRN-39).
        session.setSessionTypeId(
                energy.typeFor(userId, request.sessionTypeId(), template == null ? null : template.getSessionTypeId()));
        if (template != null) {
            Integer week = request.weekNo();
            if (week == null) {
                week = block.getStatus() == BlockStatus.ACTIVE
                        ? Math.min(cursor(userId, block).weekNo(), block.getWeeks())
                        : 1;
            }
            if (week > block.getWeeks()) {
                throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "That block has " + block.getWeeks() + " weeks.");
            }
            session.planFrom(block.getId(), week, template.getId());
        }
        sessions.saveAndFlush(session);
        if (template != null) {
            Map<UUID, Exercise> library = exercises.byId(
                    userId,
                    template.getExercises().stream()
                            .map(TemplateExercise::getExerciseId)
                            .toList());
            Map<UUID, LearnedDefaults.Learned> learnt = overview.learn(userId, library.keySet(), startedAt, id);
            List<UUID> ids = request.exerciseIds();
            if (ids != null && ids.size() != template.getExercises().size()) {
                throw problem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "Give one id for each of the session's "
                                + template.getExercises().size() + " exercises.");
            }
            List<WorkoutExercise> planned = new ArrayList<>();
            int position = 0;
            for (TemplateExercise t : template.getExercises()) {
                UUID exerciseId = ids == null ? UUID.randomUUID() : ids.get(position);
                position++;
                WorkoutExercise we = new WorkoutExercise(exerciseId, userId, id);
                int rest = t.getRestSeconds() != null
                        ? t.getRestSeconds()
                        : library.get(t.getExerciseId()).getDefaultRestSeconds();
                we.set(
                        t.getOrd(),
                        t.getExerciseId(),
                        t.getId(),
                        plannedSets(t.getSets(), learnt.get(t.getExerciseId())),
                        t.getRepMin(),
                        t.getRepMax(),
                        rest,
                        t.isSupersetWithNext());
                we.setRestAfter(t.isRestAfter());
                planned.add(we);
            }
            workoutExercises.saveAllAndFlush(planned);
        }
        return overview.view(userId, session);
    }

    @Transactional(readOnly = true)
    public WorkoutApi.WorkoutView get(UUID userId, UUID workoutId) {
        rowLevelSecurity.bindUser(userId);
        return overview.view(userId, load(userId, workoutId));
    }

    /** Sessions newest first, optionally between two dates. */
    @Transactional(readOnly = true)
    public WorkoutApi.WorkoutsResponse list(UUID userId, LocalDate from, LocalDate to) {
        rowLevelSecurity.bindUser(userId);
        List<WorkoutSession> found = from == null && to == null
                ? sessions.findByUserIdAndStatusOrderByStartedAtDesc(userId, WorkoutStatus.FINISHED)
                : sessions.findByUserIdAndStatusAndOccurredOnBetweenOrderByStartedAtAsc(
                                userId,
                                WorkoutStatus.FINISHED,
                                from == null ? LocalDate.of(1900, 1, 1) : from,
                                to == null ? LocalDate.of(9999, 12, 31) : to)
                        .reversed();
        List<WorkoutApi.WorkoutItem> items = new ArrayList<>();
        UUID untyped = energy.trainDefault(userId);
        sessions.findByUserIdAndStatus(userId, WorkoutStatus.ACTIVE).ifPresent(s -> items.add(item(s, untyped)));
        found.forEach(s -> items.add(item(s, untyped)));
        return new WorkoutApi.WorkoutsResponse(items);
    }

    @Transactional
    public WorkoutApi.WorkoutView update(UUID userId, UUID workoutId, WorkoutApi.UpdateWorkoutRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        WorkoutSession session = load(userId, workoutId);
        if (request.name() != null) {
            session.setName(request.name().strip());
        }
        if (request.notes() != null) {
            session.setNotes(request.notes().strip());
        }
        boolean retyped =
                request.sessionTypeId() != null && !request.sessionTypeId().equals(session.getSessionTypeId());
        if (retyped) {
            // Its energy and counting follow the new type: its day is worked out again (FR-TRN-41).
            session.setSessionTypeId(energy.typeFor(userId, request.sessionTypeId(), null));
            session.markKcalStale();
        }
        Instant movedFrom = null;
        if (request.startedAt() != null || request.endedAt() != null) {
            Instant start = request.startedAt() == null ? session.getStartedAt() : request.startedAt();
            Instant end = request.endedAt() == null ? session.getEndedAt() : request.endedAt();
            if (end != null && end.isBefore(start)) {
                throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "A session ends after it starts.");
            }
            if (end != null && !session.isFinished() && request.endedAt() != null) {
                throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "Finish the session to set when it ended.");
            }
            movedFrom = start.isBefore(session.getStartedAt()) ? start : session.getStartedAt();
            boolean resized = end != null
                    && session.getEndedAt() != null
                    && !Duration.between(start, end)
                            .equals(Duration.between(session.getStartedAt(), session.getEndedAt()));
            session.setTimes(start, end, calendar.dateOf(userId, start));
            if (resized) {
                // The coach's burn estimate reads how long the session took.
                session.markKcalStale();
            }
        }
        sessions.saveAndFlush(session);
        if (session.isFinished()) {
            if (movedFrom != null) {
                // Later sessions' previous session and records depend on this one's time, and
                // its activity entry carries its day and length (FR-TRN-14).
                refreshFrom(userId, movedFrom);
                recordCalories(userId, session);
            } else if (retyped) {
                refresh(userId, session);
                recordCalories(userId, session);
            } else {
                refresh(userId, session);
            }
        }
        return overview.view(userId, session);
    }

    // --- Units (FR-TRN-49) ---

    /**
     * Relabels an exercise's sets as typed in {@code request.unit()}: the numbers stay. Each set's
     * counted load follows, and the sessions they're in, and every later one, are worked out again,
     * as after any change to a set (FR-TRN-48).
     */
    @Transactional
    public ExerciseApi.RelabelSetsResponse relabelSets(
            UUID userId, UUID exerciseId, ExerciseApi.RelabelSetsRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        Exercise exercise = exercises.load(userId, exerciseId);
        WeightUnit to = request.unit();
        WeightUnit from = to == WeightUnit.KG ? WeightUnit.LB : WeightUnit.KG;
        Set<UUID> only = request.setIds() == null ? null : Set.copyOf(request.setIds());
        List<SetEntry> relabelled = sets.findByUserIdAndExerciseId(userId, exerciseId).stream()
                .filter(s -> s.loadEnteredOrNull() != null && s.getEnteredUnit() == from)
                .filter(s -> only == null || only.contains(s.getId()))
                .toList();
        for (SetEntry set : relabelled) {
            set.relabel(to);
            set.recount(set.getWeightRule(), recounted(exercise, set));
        }
        sets.saveAllAndFlush(relabelled);
        Set<UUID> touched = relabelled.stream().map(SetEntry::getSessionId).collect(Collectors.toSet());
        List<WorkoutSession> edited = sessions.findByUserIdAndIdIn(userId, touched).stream()
                .filter(WorkoutSession::isFinished)
                .toList();
        // Their burns read the volume, so the coach's estimates are asked for again (FR-TRN-14).
        edited.forEach(WorkoutSession::markKcalStale);
        sessions.saveAllAndFlush(edited);
        edited.stream()
                .map(WorkoutSession::getStartedAt)
                .min(Comparator.naturalOrder())
                .ifPresent(earliest -> refreshFrom(userId, earliest));
        return new ExerciseApi.RelabelSetsResponse(
                relabelled.stream().map(SetEntry::getId).toList(), to, from);
    }

    // --- Changes made from the Log (FR-TRN-14, FR-HIST-02) ---

    /**
     * The session's activity entry moved in the Log, to another day or time: the session, its sets
     * and records move with it. Previous sessions and records are worked out again from the
     * earlier of the two times, since they depend on what came before.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    void movedInLog(UUID userId, UUID activityEntryId, Duration shift) {
        sessions.findByUserIdAndActivityEntryId(userId, activityEntryId)
                .filter(WorkoutSession::isFinished)
                .ifPresent(session -> {
                    Instant from = session.getStartedAt();
                    Instant start = from.plus(shift);
                    Instant end = session.getEndedAt() == null
                            ? null
                            : session.getEndedAt().plus(shift);
                    session.setTimes(start, end, calendar.dateOf(userId, start));
                    sessions.saveAndFlush(session);
                    List<SetEntry> logged = sets.findBySessionIdOrderBySetNoAsc(session.getId());
                    logged.forEach(set -> set.shift(shift));
                    sets.saveAllAndFlush(logged);
                    refreshFrom(userId, from.isBefore(start) ? from : start);
                });
    }

    /** The session's activity entry was deleted in the Log: the session goes too, kept to restore. */
    @Transactional(propagation = Propagation.MANDATORY)
    void removedFromLog(UUID userId, UUID activityEntryId) {
        sessions.findByUserIdAndActivityEntryId(userId, activityEntryId).ifPresent(session -> {
            Instant from = session.getStartedAt();
            sessions.flush();
            removed.keep(userId, session.getId());
            sessions.delete(session);
            sessions.flush();
            refreshFrom(userId, from);
        });
    }

    /** The session's activity entry was restored, or its delete undone: the session comes back. */
    @Transactional(propagation = Propagation.MANDATORY)
    void restoredToLog(UUID userId, UUID activityEntryId) {
        sessions.flush();
        removed.restore(userId, activityEntryId)
                .flatMap(id -> sessions.findByIdAndUserId(id, userId))
                .ifPresent(session -> refreshFrom(userId, session.getStartedAt()));
    }

    // --- Past training loaded from a file (FR-TRN-26); the caller's transaction is bound to the user. ---

    /**
     * Sessions added from past training: works out the previous session and records of every
     * finished session from the earliest of them on, and records each one's calories.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    void addedFromHistory(UUID userId, List<WorkoutSession> added) {
        if (added.isEmpty()) {
            return;
        }
        sessions.flush();
        sets.flush();
        Instant from = added.stream()
                .map(WorkoutSession::getStartedAt)
                .min(Comparator.naturalOrder())
                .orElseThrow();
        refreshFrom(userId, from);
        for (WorkoutSession session : added) {
            recordCalories(userId, session);
        }
    }

    /**
     * Gives a finished session a length, from its start, with its sets spread evenly through it in
     * the order they were done. For sessions logged after the fact in a few minutes. The coach's
     * burn estimate is asked for again, since it reads the set times.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    void lengthen(UUID userId, WorkoutSession session, Duration length) {
        Instant start = session.getStartedAt();
        List<SetEntry> logged = new ArrayList<>(sets.findBySessionIdOrderBySetNoAsc(session.getId()));
        logged.sort(Comparator.comparing(SetEntry::getCompletedAt));
        List<Instant> times = spread(start, length, logged.size());
        for (int i = 0; i < logged.size(); i++) {
            SetEntry set = logged.get(i);
            set.shift(Duration.between(set.getCompletedAt(), times.get(i)));
        }
        sets.saveAllAndFlush(logged);
        session.setTimes(start, start.plus(length), session.getOccurredOn());
        session.markKcalStale();
        sessions.saveAndFlush(session);
        refresh(userId, session);
        recordCalories(userId, session);
    }

    /**
     * When each of a session's sets was done, spread evenly through it: the first a slot in, the last
     * a minute or two before the end.
     */
    static List<Instant> spread(Instant start, Duration length, int sets) {
        List<Instant> times = new ArrayList<>();
        if (sets == 0) {
            return times;
        }
        long usable = Math.max(sets, length.toSeconds() - 120);
        long slot = usable / sets;
        for (int i = 1; i <= sets; i++) {
            times.add(start.plusSeconds(slot * i));
        }
        return times;
    }

    /** Works out again the previous session and records of every finished session from a time on. */
    void recordsFrom(UUID userId, Instant from) {
        refreshFrom(userId, from);
    }

    private void refreshFrom(UUID userId, Instant from) {
        for (WorkoutSession session : sessions.findByUserIdAndStatusAndStartedAtGreaterThanEqualOrderByStartedAtAsc(
                userId, WorkoutStatus.FINISHED, from)) {
            refresh(userId, session);
        }
    }

    /** Discards a session and everything logged in it, with its activity entry. */
    @Transactional
    public void discard(UUID userId, UUID workoutId) {
        rowLevelSecurity.bindUser(userId);
        WorkoutSession session = load(userId, workoutId);
        if (session.getActivityEntryId() != null) {
            activities.remove(userId, session.getId(), session.getActivityEntryId());
        }
        sessions.delete(session);
        sessions.flush();
    }

    // --- Sets (FR-TRN-08, FR-TRN-12) ---

    @Transactional
    public WorkoutApi.WorkoutView logSet(UUID userId, UUID workoutId, WorkoutApi.LogSetRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        WorkoutSession session = load(userId, workoutId);
        WorkoutExercise we = workoutExercise(userId, session, request.workoutExerciseId());
        SetEntry set = null;
        if (request.id() != null) {
            set = sets.findByIdAndUserId(request.id(), userId).orElse(null);
            if (set != null && !set.getSessionId().equals(session.getId())) {
                throw problem(HttpStatus.CONFLICT, "That set belongs to another session.");
            }
        }
        List<SetEntry> here = sets.findBySessionIdOrderBySetNoAsc(session.getId());
        final SetEntry current = set;
        boolean taken = here.stream()
                .anyMatch(s -> s.getWorkoutExerciseId().equals(we.getId())
                        && s.getSetNo() == request.setNo()
                        && (current == null || !Objects.equals(s.getId(), current.getId())));
        if (taken) {
            throw problem(HttpStatus.CONFLICT, "That set is already logged; change it instead.");
        }
        boolean isNew = set == null;
        if (isNew) {
            WorkoutApi.SuggestionView suggestion = suggestionFor(userId, session, we.getId(), request.setNo());
            set = new SetEntry(request.id() == null ? UUID.randomUUID() : request.id(), userId, session.getId());
            set.suggested(suggestion == null ? null : suggestion.load(), suggestion == null ? null : suggestion.reps());
        }
        Exercise exercise = exercises.load(userId, we.getExerciseId());
        set.placeIn(we, request.setNo());
        record(
                userId,
                session,
                exercise,
                set,
                new Quantities(
                        request.loadEntered(),
                        request.unit() == null ? WeightUnit.KG : request.unit(),
                        request.reps(),
                        request.durationSeconds(),
                        request.distanceMeters(),
                        request.count(),
                        request.value()),
                request.bodyweightKg(),
                isNew ? null : set.getBodyweightUsed(),
                request.kind() == null ? SetKind.WORKING : request.kind(),
                request.rpe(),
                request.completedAt() == null ? clock.instant() : request.completedAt(),
                request.restSecondsActual(),
                request.notes() == null ? "" : request.notes().strip());
        set.restOff(Boolean.TRUE.equals(request.restOff()));
        // The watch app's heart rate stays when the set is logged again without it (FR-WATCH-08).
        if (request.heartRateAvg() != null || request.heartRateMax() != null) {
            set.heartRate(request.heartRateAvg(), request.heartRateMax());
        }
        if (request.setNo() > we.getPlannedSets()) {
            we.setPlannedSets(Math.min(12, request.setNo()));
            workoutExercises.save(we);
        }
        sets.saveAndFlush(set);
        if (session.isFinished()) {
            refreshEdited(userId, session);
        }
        return overview.view(userId, session);
    }

    @Transactional
    public WorkoutApi.WorkoutView updateSet(UUID userId, UUID setId, WorkoutApi.UpdateSetRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        SetEntry set = sets.findByIdAndUserId(setId, userId).orElseThrow(() -> notFound("set"));
        WorkoutSession session = load(userId, set.getSessionId());
        Exercise exercise = exercises.load(userId, set.getExerciseId());
        record(
                userId,
                session,
                exercise,
                set,
                new Quantities(
                        // A unit alone relabels: the number stays (FR-TRN-49).
                        request.loadEntered() == null ? set.enteredAmountOrNull() : request.loadEntered(),
                        request.unit() == null ? set.getEnteredUnit() : request.unit(),
                        request.reps() == null ? set.repsOrNull() : request.reps(),
                        request.durationSeconds() == null ? set.getDurationSeconds() : request.durationSeconds(),
                        request.distanceMeters() == null ? set.getDistanceMeters() : request.distanceMeters(),
                        request.count() == null ? set.getCount() : request.count(),
                        request.value() == null ? set.getValue() : request.value()),
                request.bodyweightKg(),
                set.getBodyweightUsed(),
                request.kind() == null ? set.getKind() : request.kind(),
                Boolean.TRUE.equals(request.clearRpe()) ? null : request.rpe() == null ? set.getRpe() : request.rpe(),
                set.getCompletedAt(),
                request.restSecondsActual() == null ? set.getRestSecondsActual() : request.restSecondsActual(),
                request.notes() == null ? set.getNotes() : request.notes().strip());
        sets.saveAndFlush(set);
        if (session.isFinished()) {
            refreshEdited(userId, session);
        }
        return overview.view(userId, session);
    }

    /** What a set holds, as given, before it's checked against what its exercise records. */
    private record Quantities(
            BigDecimal loadEntered,
            WeightUnit unit,
            Integer reps,
            Integer durationSeconds,
            BigDecimal distanceMeters,
            Integer count,
            BigDecimal value) {}

    /**
     * Records a set's quantities: those its exercise records, each required, and nothing else
     * (FR-TRN-40). A set that records only that it was done needs none.
     */
    private void record(
            UUID userId,
            WorkoutSession session,
            Exercise exercise,
            SetEntry set,
            Quantities q,
            BigDecimal bodyweightKg,
            BigDecimal bodyweightBefore,
            SetKind kind,
            BigDecimal rpe,
            Instant completedAt,
            Integer restSecondsActual,
            String notes) {
        List<SetRecord> records = exercise.getRecords();
        List<String> missing = new ArrayList<>();
        require(records, SetRecord.WEIGHT, q.loadEntered(), "the weight", missing);
        require(records, SetRecord.REPS, q.reps(), "the reps", missing);
        require(records, SetRecord.TIME, q.durationSeconds(), "the time", missing);
        require(records, SetRecord.DISTANCE, q.distanceMeters(), "the distance", missing);
        require(records, SetRecord.COUNT, q.count(), "the count", missing);
        require(records, SetRecord.NUMBER, q.value(), "the number", missing);
        if (!missing.isEmpty()) {
            throw problem(
                    HttpStatus.UNPROCESSABLE_CONTENT,
                    "This exercise's sets record " + String.join(", ", missing) + ".");
        }
        boolean weight = records.contains(SetRecord.WEIGHT);
        BigDecimal bodyweight =
                weight ? bodyweightFor(userId, session, exercise, bodyweightKg, bodyweightBefore) : null;
        set.record(
                kind,
                weight ? q.loadEntered() : null,
                q.unit(),
                weight ? exercise.counted(q.unit().toKg(q.loadEntered()), bodyweight) : null,
                bodyweight,
                exercise.getWeightRule(),
                records.contains(SetRecord.REPS) ? q.reps() : null,
                rpe,
                completedAt,
                restSecondsActual,
                notes);
        set.quantities(
                records.contains(SetRecord.TIME) ? q.durationSeconds() : null,
                records.contains(SetRecord.DISTANCE) ? q.distanceMeters() : null,
                records.contains(SetRecord.COUNT) ? q.count() : null,
                records.contains(SetRecord.NUMBER) ? q.value() : null);
    }

    private static void require(
            List<SetRecord> records, SetRecord quantity, Object given, String name, List<String> missing) {
        if (records.contains(quantity) && given == null) {
            missing.add(name);
        }
    }

    @Transactional
    public WorkoutApi.WorkoutView deleteSet(UUID userId, UUID setId) {
        rowLevelSecurity.bindUser(userId);
        SetEntry set = sets.findByIdAndUserId(setId, userId).orElseThrow(() -> notFound("set"));
        WorkoutSession session = load(userId, set.getSessionId());
        sets.delete(set);
        sets.flush();
        if (session.isFinished()) {
            refreshEdited(userId, session);
        }
        return overview.view(userId, session);
    }

    // --- Exercises within a session (FR-TRN-12) ---

    @Transactional
    public WorkoutApi.WorkoutView addExercise(
            UUID userId, UUID workoutId, WorkoutApi.AddWorkoutExerciseRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        WorkoutSession session = load(userId, workoutId);
        if (request.id() != null
                && workoutExercises.findByIdAndUserId(request.id(), userId).isPresent()) {
            return overview.view(userId, session);
        }
        Exercise exercise = exercises.load(userId, request.exerciseId());
        List<WorkoutExercise> current = new ArrayList<>(workoutExercises.findBySessionIdOrderByOrdAsc(session.getId()));
        if (current.size() >= 50) {
            throw problem(HttpStatus.CONFLICT, "A session can have at most 50 exercises.");
        }
        int repMin = request.repMin() == null ? 8 : request.repMin();
        int repMax = request.repMax() == null ? Math.max(repMin, 12) : request.repMax();
        if (repMin > repMax) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "A rep range runs from the lower number to the higher.");
        }
        WorkoutExercise added =
                new WorkoutExercise(request.id() == null ? UUID.randomUUID() : request.id(), userId, session.getId());
        added.set(
                0,
                exercise.getId(),
                null,
                request.sets() != null
                        ? request.sets()
                        : plannedSets(
                                3,
                                overview.learn(
                                                userId,
                                                Set.of(exercise.getId()),
                                                session.getStartedAt(),
                                                session.getId())
                                        .get(exercise.getId())),
                repMin,
                repMax,
                request.restSeconds() == null ? exercise.getDefaultRestSeconds() : request.restSeconds(),
                false);
        int at = request.ord() == null ? current.size() : Math.min(request.ord(), current.size());
        current.add(at, added);
        renumber(current);
        workoutExercises.saveAllAndFlush(current);
        return overview.view(userId, session);
    }

    @Transactional
    public WorkoutApi.WorkoutView updateExercise(
            UUID userId, UUID workoutId, UUID workoutExerciseId, WorkoutApi.UpdateWorkoutExerciseRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        WorkoutSession session = load(userId, workoutId);
        WorkoutExercise we = workoutExercise(userId, session, workoutExerciseId);
        if (request.exerciseId() != null && !request.exerciseId().equals(we.getExerciseId())) {
            Exercise swapTo = exercises.load(userId, request.exerciseId());
            we.swapTo(swapTo.getId());
            List<SetEntry> logged = sets.findBySessionIdOrderBySetNoAsc(session.getId()).stream()
                    .filter(s -> s.getWorkoutExerciseId().equals(we.getId()))
                    .toList();
            for (SetEntry s : logged) {
                s.moveTo(swapTo.getId());
                s.recount(swapTo.getWeightRule(), recounted(swapTo, s));
            }
            sets.saveAll(logged);
        }
        if (request.plannedSets() != null) {
            we.setPlannedSets(request.plannedSets());
            // Fewer sets than warm-ups planned leaves only warm-ups.
            we.setWarmupSets(Math.min(we.getWarmupSets(), request.plannedSets()));
        }
        if (request.warmupSets() != null) {
            if (request.warmupSets() > we.getPlannedSets()) {
                throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "There can't be more warm-ups than sets.");
            }
            we.setWarmupSets(request.warmupSets());
        }
        if (request.repMin() != null || request.repMax() != null) {
            int min = request.repMin() == null ? we.getRepMin() : request.repMin();
            int max = request.repMax() == null ? we.getRepMax() : request.repMax();
            if (min > max) {
                throw problem(
                        HttpStatus.UNPROCESSABLE_CONTENT, "A rep range runs from the lower number to the higher.");
            }
            we.setRepRange(min, max);
        }
        if (request.restSeconds() != null) {
            we.setRestSeconds(request.restSeconds());
        }
        List<WorkoutExercise> all = new ArrayList<>(workoutExercises.findBySessionIdOrderByOrdAsc(session.getId()));
        if (request.ord() != null) {
            all.removeIf(w -> Objects.equals(w.getId(), we.getId()));
            all.add(Math.min(request.ord(), all.size()), we);
            renumber(all);
        }
        workoutExercises.saveAllAndFlush(all);
        sets.flush();
        if (session.isFinished()) {
            refreshEdited(userId, session);
        }
        return overview.view(userId, session);
    }

    @Transactional
    public WorkoutApi.WorkoutView removeExercise(UUID userId, UUID workoutId, UUID workoutExerciseId) {
        rowLevelSecurity.bindUser(userId);
        WorkoutSession session = load(userId, workoutId);
        WorkoutExercise we = workoutExercise(userId, session, workoutExerciseId);
        workoutExercises.delete(we);
        workoutExercises.flush();
        List<WorkoutExercise> rest = new ArrayList<>(workoutExercises.findBySessionIdOrderByOrdAsc(session.getId()));
        renumber(rest);
        workoutExercises.saveAllAndFlush(rest);
        if (session.isFinished()) {
            refreshEdited(userId, session);
        }
        return overview.view(userId, session);
    }

    // --- Finishing (FR-TRN-13, FR-TRN-14) ---

    @Transactional
    public WorkoutApi.WorkoutView finish(UUID userId, UUID workoutId, WorkoutApi.FinishWorkoutRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        WorkoutSession session = load(userId, workoutId);
        if (session.isFinished()) {
            return overview.view(userId, session);
        }
        Instant end = request == null || request.endedAt() == null ? clock.instant() : request.endedAt();
        if (end.isBefore(session.getStartedAt())) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "A session ends after it starts.");
        }
        session.finish(end);
        if (request != null) {
            session.setWorn(request.wearKcal(), request.heartRateAvg(), request.heartRateMax());
        }
        sessions.saveAndFlush(session);
        refresh(userId, session);
        recordCalories(userId, session);
        Map<String, BigDecimal> totals = request == null ? null : request.totals();
        if (totals != null && !totals.isEmpty()) {
            recordTotals(userId, session, totals);
        }
        if (session.getBlockId() != null) {
            blocks.active(userId)
                    .filter(b -> Objects.equals(b.getId(), session.getBlockId()))
                    .filter(b -> cursor(userId, b).complete())
                    .ifPresent(blocks::complete);
        }
        return overview.view(userId, session);
    }

    /** The figures the session recorded for its type's recorded totals (FR-TRN-39). */
    private void recordTotals(UUID userId, WorkoutSession session, Map<String, BigDecimal> totals) {
        SessionRegistry.Type type = energy.type(userId, session)
                .filter(t -> t.id() != null)
                .orElseThrow(
                        () -> problem(HttpStatus.UNPROCESSABLE_CONTENT, "Only a session with a type records totals."));
        UUID entry = session.getActivityEntryId();
        if (entry == null) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "This session has no entry to hold its totals.");
        }
        recordedTotals.record(userId, type, entry, session.getOccurredOn(), totals);
    }

    @Transactional(readOnly = true)
    public WorkoutApi.SuggestionsResponse suggestions(UUID userId, UUID workoutId) {
        rowLevelSecurity.bindUser(userId);
        WorkoutApi.WorkoutView view = overview.view(userId, load(userId, workoutId));
        List<WorkoutApi.SetSuggestion> pending = new ArrayList<>();
        for (WorkoutApi.ExerciseView e : view.exercises()) {
            for (WorkoutApi.SetView s : e.sets()) {
                if (!s.done() && s.suggestion() != null) {
                    pending.add(new WorkoutApi.SetSuggestion(e.id(), s.setNo(), s.suggestion()));
                }
            }
        }
        return new WorkoutApi.SuggestionsResponse(pending);
    }

    /** Recomputes a finished session's volume, its previous session and the records it set. */
    private void refresh(UUID userId, WorkoutSession session) {
        List<SetEntry> logged = sets.findBySessionIdOrderBySetNoAsc(session.getId());
        BigDecimal volume =
                TrainingMaths.volume(logged.stream().map(SetEntry::figures).toList());
        session.setVolume(TrainingMaths.kg(volume));
        Optional<WorkoutSession> previous =
                history.previousSame(userId, session.getName(), session.getStartedAt(), session.getId());
        session.setPrevious(
                previous.map(WorkoutSession::getId).orElse(null),
                previous.map(WorkoutSession::getVolume).orElse(null));
        sessions.saveAndFlush(session);

        records.deleteBySessionId(session.getId());
        records.flush();
        int maxReps = settings.value(userId, "training.e1rmMaxReps").intValue();
        // Records are of weight and reps (FR-TRN-40): a timed or counted set sets none.
        Set<UUID> exerciseIds = logged.stream()
                .filter(SetEntry::isWeightAndReps)
                .map(SetEntry::getExerciseId)
                .collect(Collectors.toCollection(HashSet::new));
        List<SetEntry> prior = history.priorSets(userId, exerciseIds, session.getStartedAt(), session.getId()).stream()
                .filter(SetEntry::isWeightAndReps)
                .toList();
        List<PersonalRecord> found = new ArrayList<>();
        for (UUID exerciseId : exerciseIds) {
            List<Records.Done> today = done(logged, exerciseId);
            List<SetEntry> before = prior.stream()
                    .filter(s -> s.getExerciseId().equals(exerciseId))
                    .toList();
            List<BigDecimal> priorVolumes = before.stream()
                    .collect(Collectors.groupingBy(
                            SetEntry::getSessionId,
                            Collectors.reducing(
                                    BigDecimal.ZERO, s -> s.figures().volume(), BigDecimal::add)))
                    .values()
                    .stream()
                    .toList();
            for (Records.Found f :
                    Records.forExercise(exerciseId, today, done(before, exerciseId), priorVolumes, maxReps)) {
                found.add(record(userId, session, f));
            }
        }
        List<BigDecimal> priorSessionVolumes =
                history.finishedBefore(userId, session.getStartedAt(), session.getId()).stream()
                        .filter(s ->
                                ExerciseService.normal(s.getName()).equals(ExerciseService.normal(session.getName())))
                        .map(WorkoutSession::getVolume)
                        .filter(Objects::nonNull)
                        .toList();
        // Where neither direction is better, there's nothing to beat and no record to set.
        boolean comparable = energy.type(userId, session)
                .map(t -> t.better() != SessionCatalog.Better.NEITHER)
                .orElse(true);
        if (comparable) {
            Records.forSession(volume, priorSessionVolumes).ifPresent(f -> found.add(record(userId, session, f)));
        }
        records.saveAllAndFlush(found);
    }

    private void recordCalories(UUID userId, WorkoutSession session) {
        recordCalories(userId, session, true);
    }

    /**
     * The session's active kcal (FR-TRN-14), as its activity entry for the day: the larger of the
     * largest burn a device measured for it and the coach's estimate from the sets. With neither
     * yet, a stand-in from its length until the coach's estimate arrives ({@link SessionBurns}).
     *
     * @param fromWatch false to leave the watch session out, when it was taken off
     */
    private void recordCalories(UUID userId, WorkoutSession session, boolean fromWatch) {
        Optional<Integer> watched = fromWatch
                ? watch.claim(userId, session.getId(), session.getStartedAt(), session.getEndedAt())
                : Optional.empty();
        session.setWatchKcal(largerDevice(watched.orElse(null), session.getWearKcal()));
        applyCalories(userId, session);
    }

    /**
     * The larger of two devices' measures of one session, never their sum: the watch app's own is
     * one more device, compared with the others (FR-WATCH-08, FR-TRN-14). Null when neither measured.
     */
    static Integer largerDevice(Integer measured, Integer worn) {
        if (measured == null) {
            return worn;
        }
        return worn == null ? measured : Math.max(measured, worn);
    }

    /**
     * Counts the larger of the session's watch and coach figures, or else a stand-in from its length.
     * A session whose type burns no energy counts nothing: its entry has its minutes only (FR-TRN-41).
     */
    // INTEGRATION(M12): turning a type's or category's burn on applies its sessions' calories again (slice 5).
    private void applyCalories(UUID userId, WorkoutSession session) {
        long minutes =
                Duration.between(session.getStartedAt(), session.getEndedAt()).toMinutes();
        if (!energy.burns(userId, session)) {
            saveCalories(userId, session, minutes, null, null, null);
            return;
        }
        Integer fromWatch = session.getWatchKcal();
        Integer fromCoach = session.getCoachKcal();
        if (fromWatch != null || fromCoach != null) {
            boolean watchWins = fromCoach == null || (fromWatch != null && fromWatch >= fromCoach);
            if (watchWins) {
                saveCalories(userId, session, minutes, fromWatch, KcalSource.WATCH, null);
            } else {
                saveCalories(userId, session, minutes, fromCoach, KcalSource.COACH, session.getCoachKcalBasis());
            }
            if (fromWatch != null) {
                // The watch's burn teaches a matching library activity its typical burn (FR-ACT-04).
                library.observeMatching(
                        userId,
                        session.getName(),
                        typeKey(userId, session),
                        BigDecimal.valueOf(fromWatch),
                        BigDecimal.valueOf(minutes),
                        true);
            }
            return;
        }
        BigDecimal learned = learnedRate(userId, session);
        KcalSource source = learned == null ? KcalSource.DEFAULT : KcalSource.LEARNED;
        BigDecimal rate = learned != null
                ? learned
                : settings.value(userId, "training.defaultKcalPerMin").decimalValue();
        saveCalories(userId, session, minutes, SessionCalories.estimate(minutes, rate), source, null);
    }

    /**
     * The kcal-per-minute rate the watch has shown for sessions of this name, or null with too few
     * (SPEC §5.6). Read inside a transaction bound to the user.
     */
    BigDecimal learnedRate(UUID userId, WorkoutSession session) {
        List<SessionCalories.Recorded> recorded =
                history.finishedBefore(userId, session.getStartedAt(), session.getId()).stream()
                        .filter(s -> s.getWatchKcal() != null && s.getEndedAt() != null)
                        .filter(s ->
                                ExerciseService.normal(s.getName()).equals(ExerciseService.normal(session.getName())))
                        .map(s -> new SessionCalories.Recorded(
                                Duration.between(s.getStartedAt(), s.getEndedAt())
                                        .toMinutes(),
                                s.getWatchKcal()))
                        .toList();
        return SessionCalories.learnedRate(recorded);
    }

    private void saveCalories(
            UUID userId, WorkoutSession session, long minutes, Integer kcal, KcalSource source, String basis) {
        UUID entry = activities
                .record(
                        userId,
                        new TrainingActivities.SessionActivity(
                                session.getId(),
                                typeKey(userId, session),
                                session.getOccurredOn(),
                                session.getStartedAt(),
                                (int) minutes,
                                session.getWeekNo() == null
                                        ? session.getName()
                                        : session.getName() + " · Week " + session.getWeekNo(),
                                kcal,
                                source,
                                basis,
                                distanceKm(session)))
                .orElse(null);
        session.setCalories(kcal, source, entry);
        sessions.saveAndFlush(session);
    }

    /**
     * A watch session synced after the workout finished, with the largest full burn any device
     * measured for it: the larger of that and the coach's counts.
     */
    void attachWatch(UUID userId, UUID workoutId, Double kcal) {
        WorkoutSession session = load(userId, workoutId);
        if (!session.isFinished() || kcal == null) {
            return;
        }
        session.setWatchKcal(largerDevice((int) Math.round(kcal), session.getWearKcal()));
        applyCalories(userId, session);
    }

    /** The watch session was deleted or its data removed: back to the coach's figure, or a stand-in. */
    void detachWatch(UUID userId, UUID workoutId) {
        sessions.findByIdAndUserId(workoutId, userId)
                .filter(WorkoutSession::isFinished)
                .ifPresent(session -> recordCalories(userId, session, false));
    }

    /**
     * The coach's estimate for a finished session arrived ({@link SessionBurns}): the larger of it
     * and the watch's counts. Ignored if the session has gone or isn't finished any more.
     */
    @Transactional
    public void saveCoachBurn(
            UUID userId, UUID workoutId, int kcal, int totalKcal, String basis, BurnFingerprint made, UUID scaledFrom) {
        rowLevelSecurity.bindUser(userId);
        sessions.findByIdAndUserId(workoutId, userId)
                .filter(WorkoutSession::isFinished)
                .ifPresent(session -> {
                    session.setCoachKcal(kcal, totalKcal, basis, made, scaledFrom);
                    applyCalories(userId, session);
                });
    }

    /** A finished session's sets changed: its volume and records again, and a fresh burn estimate. */
    private void refreshEdited(UUID userId, WorkoutSession session) {
        session.markKcalStale();
        sessions.saveAndFlush(session);
        // Later sessions compare against this one, so their previous session and records are
        // worked out again too (FR-TRN-48).
        refreshFrom(userId, session.getStartedAt());
    }

    /** The session's overview, as every call here returns it. */
    WorkoutApi.WorkoutView view(UUID userId, WorkoutSession session) {
        return overview.view(userId, session);
    }

    /**
     * The activity word the session's entry carries: its type's key (FR-TRN-39). A word nothing
     * means only when the person has no types at all, and then it's no session's word.
     */
    private String typeKey(UUID userId, WorkoutSession session) {
        return energy.type(userId, session).map(SessionRegistry.Type::key).orElse("session");
    }

    /** As many sets as last time (FR-TRN-27); the planned number only for an exercise never done. */
    static int plannedSets(int planned, LearnedDefaults.Learned known) {
        return known == null || known.sets() == null ? planned : Math.max(1, Math.min(12, known.sets()));
    }

    /** The distance the session's sets recorded, in km, or null if none did (FR-TRN-40). */
    private BigDecimal distanceKm(WorkoutSession session) {
        BigDecimal meters = SessionHeadlines.Totals.of(sets.findBySessionIdOrderBySetNoAsc(session.getId()))
                .meters();
        return meters.signum() == 0
                ? null
                : meters.divide(BigDecimal.valueOf(1000), 3, java.math.RoundingMode.HALF_EVEN);
    }

    private WorkoutApi.SuggestionView suggestionFor(UUID userId, WorkoutSession session, UUID weId, int setNo) {
        return overview.view(userId, session).exercises().stream()
                .filter(e -> e.id().equals(weId))
                .flatMap(e -> e.sets().stream())
                .filter(s -> s.setNo() == setNo)
                .map(WorkoutApi.SetView::suggestion)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private BigDecimal bodyweightFor(
            UUID userId, WorkoutSession session, Exercise exercise, BigDecimal given, BigDecimal kept) {
        if (!exercise.getWeightRule().needsBodyweight()) {
            return null;
        }
        if (given != null) {
            return TrainingMaths.kg(given);
        }
        if (kept != null) {
            return kept;
        }
        String source = settings.value(userId, "training.bodyweightSource").stringValue();
        return bodyweights
                .on(userId, session.getOccurredOn(), source)
                .map(TrainingMaths::kg)
                .orElseThrow(() -> problem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "This exercise counts your bodyweight. Weigh in, or enter your bodyweight with the set."));
    }

    private static BigDecimal recounted(Exercise exercise, SetEntry set) {
        if (exercise.getWeightRule().needsBodyweight() && set.getBodyweightUsed() == null) {
            return set.getLoadCounted();
        }
        return exercise.counted(set.getLoadEntered(), set.getBodyweightUsed());
    }

    private static List<Records.Done> done(List<SetEntry> of, UUID exerciseId) {
        return of.stream()
                .filter(s -> s.getExerciseId().equals(exerciseId) && s.getKind().counts())
                .map(s -> new Records.Done(s.getId(), s.getLoadCounted(), s.getReps()))
                .toList();
    }

    private PersonalRecord record(UUID userId, WorkoutSession session, Records.Found f) {
        return new PersonalRecord(
                UUID.randomUUID(),
                userId,
                session.getId(),
                f.exerciseId(),
                f.kind(),
                TrainingMaths.kg(f.value()),
                TrainingMaths.kg(f.atLoad()),
                TrainingMaths.kg(f.previous()),
                f.setId(),
                session.getEndedAt() == null ? clock.instant() : session.getEndedAt());
    }

    /** A session for the list; one from before session types is {@code untyped}. */
    private static WorkoutApi.WorkoutItem item(WorkoutSession s, UUID untyped) {
        return new WorkoutApi.WorkoutItem(
                s.getId(),
                s.getName(),
                s.getWeekNo(),
                s.getStatus(),
                s.getOccurredOn(),
                s.getStartedAt(),
                s.getEndedAt(),
                TrainingMaths.kg(s.getVolume()),
                TrainingMaths.kg(s.getPreviousVolume()),
                s.getActiveKcal(),
                s.getSessionTypeId() == null ? untyped : s.getSessionTypeId());
    }

    private static void renumber(List<WorkoutExercise> list) {
        for (int i = 0; i < list.size(); i++) {
            list.get(i).setOrd(i);
        }
    }

    private WorkoutExercise workoutExercise(UUID userId, WorkoutSession session, UUID id) {
        return workoutExercises
                .findByIdAndUserId(id, userId)
                .filter(we -> we.getSessionId().equals(session.getId()))
                .orElseThrow(() -> notFound("exercise in this session"));
    }

    WorkoutSession load(UUID userId, UUID workoutId) {
        return sessions.findByIdAndUserId(workoutId, userId).orElseThrow(() -> notFound("session"));
    }

    private void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw problem(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }
}
