package app.relentless.training;

import static app.relentless.training.TrainingProblems.notFound;
import static app.relentless.training.TrainingProblems.problem;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.library.LibraryService;
import app.relentless.sessions.SessionCatalog;
import app.relentless.sessions.SessionCatalog.SetRecord;
import app.relentless.sessions.SessionRegistry;
import app.relentless.settings.SettingsService;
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
    private final TemplateExerciseRepository templateExercises;
    private final ExerciseService exercises;
    private final BlockService blocks;
    private final TrainingHistory history;
    private final LearnedDefaults learned;
    private final UserCalendar calendar;
    private final List<Progression> progressions;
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

    WorkoutService(
            WorkoutSessionRepository sessions,
            WorkoutExerciseRepository workoutExercises,
            SetEntryRepository sets,
            PersonalRecordRepository records,
            TemplateExerciseRepository templateExercises,
            ExerciseService exercises,
            BlockService blocks,
            TrainingHistory history,
            LearnedDefaults learned,
            UserCalendar calendar,
            List<Progression> progressions,
            Bodyweights bodyweights,
            WatchSessions watch,
            TrainingActivities activities,
            RemovedWorkouts removed,
            LibraryService library,
            SettingsService settings,
            ConsentService consents,
            RowLevelSecurity rowLevelSecurity,
            Clock clock,
            SessionEnergy energy) {
        this.sessions = sessions;
        this.workoutExercises = workoutExercises;
        this.sets = sets;
        this.records = records;
        this.templateExercises = templateExercises;
        this.exercises = exercises;
        this.blocks = blocks;
        this.history = history;
        this.learned = learned;
        this.calendar = calendar;
        this.progressions = progressions;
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
                latest.stream().map(s -> view(userId, s)).toList());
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
        Map<UUID, LearnedDefaults.Learned> learnt = learn(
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
                return view(userId, existing.get());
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
            Map<UUID, LearnedDefaults.Learned> learnt = learn(userId, library.keySet(), startedAt, id);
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
                planned.add(we);
            }
            workoutExercises.saveAllAndFlush(planned);
        }
        return view(userId, session);
    }

    @Transactional(readOnly = true)
    public WorkoutApi.WorkoutView get(UUID userId, UUID workoutId) {
        rowLevelSecurity.bindUser(userId);
        return view(userId, load(userId, workoutId));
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
        return view(userId, session);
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
        if (request.setNo() > we.getPlannedSets()) {
            we.setPlannedSets(Math.min(12, request.setNo()));
            workoutExercises.save(we);
        }
        sets.saveAndFlush(set);
        if (session.isFinished()) {
            refreshEdited(userId, session);
        }
        return view(userId, session);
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
                        request.loadEntered() == null ? set.loadEnteredOrNull() : request.loadEntered(),
                        request.reps() == null ? set.repsOrNull() : request.reps(),
                        request.durationSeconds() == null ? set.getDurationSeconds() : request.durationSeconds(),
                        request.distanceMeters() == null ? set.getDistanceMeters() : request.distanceMeters(),
                        request.count() == null ? set.getCount() : request.count(),
                        request.value() == null ? set.getValue() : request.value()),
                request.bodyweightKg(),
                set.getBodyweightUsed(),
                request.kind() == null ? set.getKind() : request.kind(),
                request.rpe() == null ? set.getRpe() : request.rpe(),
                set.getCompletedAt(),
                request.restSecondsActual() == null ? set.getRestSecondsActual() : request.restSecondsActual(),
                request.notes() == null ? set.getNotes() : request.notes().strip());
        sets.saveAndFlush(set);
        if (session.isFinished()) {
            refreshEdited(userId, session);
        }
        return view(userId, session);
    }

    /** What a set holds, as given, before it's checked against what its exercise records. */
    private record Quantities(
            BigDecimal loadEntered,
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
                weight ? TrainingMaths.kg(q.loadEntered()) : null,
                weight ? TrainingMaths.kg(exercise.counted(q.loadEntered(), bodyweight)) : null,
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
        return view(userId, session);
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
            return view(userId, session);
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
                                learn(userId, Set.of(exercise.getId()), session.getStartedAt(), session.getId())
                                        .get(exercise.getId())),
                repMin,
                repMax,
                request.restSeconds() == null ? exercise.getDefaultRestSeconds() : request.restSeconds(),
                false);
        int at = request.ord() == null ? current.size() : Math.min(request.ord(), current.size());
        current.add(at, added);
        renumber(current);
        workoutExercises.saveAllAndFlush(current);
        return view(userId, session);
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
        return view(userId, session);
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
        return view(userId, session);
    }

    // --- Finishing (FR-TRN-13, FR-TRN-14) ---

    @Transactional
    public WorkoutApi.WorkoutView finish(UUID userId, UUID workoutId, WorkoutApi.FinishWorkoutRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        WorkoutSession session = load(userId, workoutId);
        if (session.isFinished()) {
            return view(userId, session);
        }
        Instant end = request == null || request.endedAt() == null ? clock.instant() : request.endedAt();
        if (end.isBefore(session.getStartedAt())) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "A session ends after it starts.");
        }
        session.finish(end);
        sessions.saveAndFlush(session);
        refresh(userId, session);
        recordCalories(userId, session);
        if (session.getBlockId() != null) {
            blocks.active(userId)
                    .filter(b -> Objects.equals(b.getId(), session.getBlockId()))
                    .filter(b -> cursor(userId, b).complete())
                    .ifPresent(blocks::complete);
        }
        return view(userId, session);
    }

    @Transactional(readOnly = true)
    public WorkoutApi.SuggestionsResponse suggestions(UUID userId, UUID workoutId) {
        rowLevelSecurity.bindUser(userId);
        WorkoutApi.WorkoutView view = view(userId, load(userId, workoutId));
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
     * overlapping watch session's and the coach's estimate from the sets. With neither yet, a
     * stand-in from its length until the coach's estimate arrives ({@link SessionBurns}).
     *
     * @param fromWatch false to leave the watch out, when its session was taken off
     */
    private void recordCalories(UUID userId, WorkoutSession session, boolean fromWatch) {
        Optional<Integer> watched = fromWatch
                ? watch.claim(userId, session.getId(), session.getStartedAt(), session.getEndedAt())
                : Optional.empty();
        session.setWatchKcal(watched.orElse(null));
        applyCalories(userId, session);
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
        session.setWatchKcal((int) Math.round(kcal));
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
        refresh(userId, session);
        session.markKcalStale();
        sessions.saveAndFlush(session);
    }

    // --- The overview ---

    WorkoutApi.WorkoutView view(UUID userId, WorkoutSession session) {
        List<WorkoutExercise> wes = workoutExercises.findBySessionIdOrderByOrdAsc(session.getId());
        List<SetEntry> logged = sets.findBySessionIdOrderBySetNoAsc(session.getId());
        Set<UUID> exerciseIds = wes.stream().map(WorkoutExercise::getExerciseId).collect(Collectors.toSet());
        Map<UUID, Exercise> library = exercises.byId(userId, exerciseIds);
        ExerciseService.Lookup lookup = exercises.lookup();
        WorkoutSession previous = previousOf(userId, session);
        Map<UUID, TrainingHistory.Occurrence> last =
                history.lastOccurrences(userId, exerciseIds, session.getStartedAt(), session.getId(), previous);
        Map<UUID, TemplateExercise> templates = templateExercises
                .findAllById(wes.stream()
                        .map(WorkoutExercise::getTemplateExerciseId)
                        .filter(Objects::nonNull)
                        .toList())
                .stream()
                .collect(Collectors.toMap(TemplateExercise::getId, t -> t));
        Map<UUID, LearnedDefaults.Learned> learnt = learn(userId, exerciseIds, session.getStartedAt(), session.getId());
        Progression progression = progression(userId);
        int dropReps = settings.value(userId, "training.dropRepsThreshold").intValue();
        int fatigue = settings.value(userId, "training.fatigueRepDrop").intValue();

        List<WorkoutApi.ExerciseView> cards = new ArrayList<>();
        List<TrainingMaths.Pair> headerPairs = new ArrayList<>();
        int setsDone = 0;
        int setsPlanned = 0;
        for (WorkoutExercise we : wes) {
            Exercise exercise = library.get(we.getExerciseId());
            TemplateExercise template =
                    we.getTemplateExerciseId() == null ? null : templates.get(we.getTemplateExerciseId());
            TrainingHistory.Occurrence occurrence = last.get(we.getExerciseId());
            boolean fromPrevious = occurrence != null
                    && previous != null
                    && Objects.equals(occurrence.session().getId(), previous.getId());
            List<SetEntry> lastWorking = occurrence == null ? List.of() : occurrence.working();
            LearnedDefaults.Learned known = learnt.getOrDefault(we.getExerciseId(), LearnedDefaults.Learned.NONE);
            BigDecimal step = known.step() != null ? known.step() : exercise.getWeightStep();
            List<SetEntry> mine = logged.stream()
                    .filter(s -> s.getWorkoutExerciseId().equals(we.getId()))
                    .toList();
            int slots = Math.max(
                    we.getPlannedSets(),
                    mine.stream().mapToInt(SetEntry::getSetNo).max().orElse(0));
            List<WorkoutApi.SetView> rows = new ArrayList<>();
            List<TrainingMaths.Pair> pairs = new ArrayList<>();
            int working = 0;
            Progression.Done earlier = null;
            Progression.Suggestion earlierSuggested = null;
            // Set 1 rests for the planned rest; each later set as long as the set before it.
            int rest = we.getRestSeconds();
            for (int n = 1; n <= slots; n++) {
                final int setNo = n;
                SetEntry s = mine.stream()
                        .filter(e -> e.getSetNo() == setNo)
                        .findFirst()
                        .orElse(null);
                rest = restAfter(s == null ? null : s.getRestSecondsActual(), rest);
                boolean warm = s != null && !s.getKind().counts();
                SetEntry counterpart = warm || working >= lastWorking.size() ? null : lastWorking.get(working);
                SetEntry basis = counterpart != null
                        ? counterpart
                        : (warm || lastWorking.isEmpty() ? null : lastWorking.getLast());
                Progression.Suggestion suggestion;
                if (s != null && s.getSuggestedLoad() != null) {
                    suggestion = new Progression.Suggestion(s.getSuggestedLoad(), s.getSuggestedReps(), "LAST_TIME");
                } else if (warm || !exercise.isWeightAndReps()) {
                    // Only weight and reps are suggested (FR-TRN-40); other sets aim for their targets.
                    suggestion = null;
                } else {
                    suggestion = progression.suggest(new Progression.Input(
                            basis == null ? null : new Progression.Done(basis.getLoadEntered(), basis.getReps()),
                            earlier,
                            earlierSuggested,
                            step,
                            we.getRepMin(),
                            we.getRepMax(),
                            template == null ? null : template.getStartLoad(),
                            exercise.getWeightRule() == WeightRule.BODYWEIGHT_MINUS,
                            dropReps,
                            fatigue));
                }
                if (!warm) {
                    working++;
                }
                BigDecimal change = null;
                if (s != null && !warm && counterpart != null) {
                    pairs.add(new TrainingMaths.Pair(s.figures(), counterpart.figures()));
                    if (fromPrevious) {
                        headerPairs.add(new TrainingMaths.Pair(s.figures(), counterpart.figures()));
                    }
                    change = TrainingMaths.kg(
                            s.figures().volume().subtract(counterpart.figures().volume()));
                }
                if (s != null && !warm) {
                    earlier = new Progression.Done(s.getLoadEntered(), s.getReps());
                    earlierSuggested = suggestion;
                    setsDone++;
                }
                rows.add(new WorkoutApi.SetView(
                        n,
                        s == null ? null : s.getId(),
                        s != null,
                        s == null ? null : s.getKind(),
                        s == null ? null : s.loadEnteredOrNull(),
                        s == null ? null : s.loadCountedOrNull(),
                        s == null ? null : s.getBodyweightUsed(),
                        s == null ? null : s.repsOrNull(),
                        s == null ? null : s.getRpe(),
                        s == null ? "" : s.getNotes(),
                        s == null ? null : s.getCompletedAt(),
                        rest,
                        counterpart == null ? null : lastSet(working, counterpart),
                        change,
                        suggestion == null
                                ? null
                                : new WorkoutApi.SuggestionView(
                                        TrainingMaths.kg(suggestion.load()), suggestion.reps(), suggestion.basis()),
                        s == null ? null : s.getDurationSeconds(),
                        s == null ? null : s.getDistanceMeters(),
                        s == null ? null : s.getCount(),
                        s == null ? null : s.getValue()));
            }
            setsPlanned += Math.max(we.getPlannedSets(), (int)
                    mine.stream().filter(e -> e.getKind().counts()).count());
            TrainingMaths.Pace pace = TrainingMaths.pace(pairs);
            List<WorkoutApi.LastSet> lastTime = new ArrayList<>();
            if (occurrence != null) {
                int i = 0;
                for (SetEntry e : occurrence.sets()) {
                    lastTime.add(lastSet(++i, e));
                }
            }
            cards.add(new WorkoutApi.ExerciseView(
                    we.getId(),
                    we.getOrd(),
                    exercise.getId(),
                    exercise.getName(),
                    exercise.getEquipment(),
                    exercise.getWeightRule(),
                    exercise.getBaseLoad(),
                    TrainingMaths.kg(step),
                    known.step() != null,
                    exercise.getMuscles().stream()
                            .filter(m -> m.role() == MuscleRole.PRIMARY)
                            .map(m -> lookup.muscle(m.muscleId())
                                    .map(Muscle::getName)
                                    .orElse(null))
                            .filter(Objects::nonNull)
                            .sorted()
                            .toList(),
                    we.getRepMin(),
                    we.getRepMax(),
                    we.getRestSeconds(),
                    we.isSupersetWithNext(),
                    template != null && !template.getExerciseId().equals(we.getExerciseId()),
                    session.getSessionTemplateId() != null && we.getTemplateExerciseId() == null,
                    we.getPlannedSets(),
                    (int) mine.stream().filter(e -> e.getKind().counts()).count(),
                    TrainingMaths.kg(TrainingMaths.volume(
                            mine.stream().map(SetEntry::figures).toList())),
                    occurrence == null
                            ? null
                            : TrainingMaths.kg(TrainingMaths.volume(occurrence.sets().stream()
                                    .map(SetEntry::figures)
                                    .toList())),
                    pace(pace),
                    lastTime,
                    rows,
                    exercise.getRecords(),
                    exercise.getUnit(),
                    template == null ? null : template.getDurationSeconds(),
                    template == null ? null : template.getDistanceMeters(),
                    template == null ? null : template.getCount()));
        }
        BigDecimal volume = TrainingMaths.kg(
                TrainingMaths.volume(logged.stream().map(SetEntry::figures).toList()));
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
                pace(TrainingMaths.pace(headerPairs)),
                previousVolume != null && volume.compareTo(previousVolume) > 0,
                setsDone,
                setsPlanned,
                cards,
                session.isFinished() ? summary(userId, session, cards, previousVolume, volume, library) : null,
                // Shown while it runs (FR-NOT-05).
                session.isFinished() ? List.of() : energy.prompts(userId, session.getSessionTypeId()));
    }

    /**
     * The activity word the session's entry carries: its type's key (FR-TRN-39). A word nothing
     * means only when the person has no types at all, and then it's no session's word.
     */
    private String typeKey(UUID userId, WorkoutSession session) {
        return energy.type(userId, session).map(SessionRegistry.Type::key).orElse("session");
    }

    /** Each exercise's learned step, sets and rests (FR-TRN-27), from sessions before this one. */
    private Map<UUID, LearnedDefaults.Learned> learn(UUID userId, Set<UUID> exerciseIds, Instant before, UUID exclude) {
        return learned.learn(
                userId,
                exerciseIds,
                before,
                exclude,
                settings.value(userId, "training.learnStepMinSeen").intValue());
    }

    /** As many sets as last time (FR-TRN-27); the planned number only for an exercise never done. */
    static int plannedSets(int planned, LearnedDefaults.Learned known) {
        return known == null || known.sets() == null ? planned : Math.max(1, Math.min(12, known.sets()));
    }

    /**
     * The rest after a set (FR-TRN-27): the rest recorded with it, else the rest after the set before
     * it ({@code before}), which for set 1 is the session's planned rest from the block.
     */
    static int restAfter(Integer recorded, int before) {
        return recorded != null ? recorded : before;
    }

    private WorkoutApi.Summary summary(
            UUID userId,
            WorkoutSession session,
            List<WorkoutApi.ExerciseView> cards,
            BigDecimal previousVolume,
            BigDecimal volume,
            Map<UUID, Exercise> library) {
        Map<UUID, BigDecimal[]> byExercise = new LinkedHashMap<>();
        for (WorkoutApi.ExerciseView card : cards) {
            BigDecimal[] totals =
                    byExercise.computeIfAbsent(card.exerciseId(), k -> new BigDecimal[] {BigDecimal.ZERO, null});
            totals[0] = totals[0].add(card.volume());
            if (totals[1] == null) {
                totals[1] = card.previousVolume();
            }
        }
        List<WorkoutApi.ExerciseTotal> totals = byExercise.entrySet().stream()
                .map(e -> new WorkoutApi.ExerciseTotal(
                        e.getKey(),
                        library.get(e.getKey()).getName(),
                        e.getValue()[0],
                        e.getValue()[1],
                        TrainingMaths.percent(TrainingMaths.change(e.getValue()[0], e.getValue()[1]))))
                .toList();
        Map<UUID, Exercise> named = new LinkedHashMap<>(library);
        List<WorkoutApi.RecordView> found = records.findBySessionId(session.getId()).stream()
                .sorted((a, b) -> a.getKind().compareTo(b.getKind()))
                .map(r -> new WorkoutApi.RecordView(
                        r.getKind(),
                        r.getExerciseId(),
                        r.getExerciseId() == null || !named.containsKey(r.getExerciseId())
                                ? null
                                : named.get(r.getExerciseId()).getName(),
                        TrainingMaths.kg(r.getValue()),
                        TrainingMaths.kg(r.getAtLoad()),
                        TrainingMaths.kg(r.getPreviousValue()),
                        r.getSetEntryId(),
                        r.getAchievedAt()))
                .toList();
        boolean blockComplete = session.getBlockId() != null
                && blocks.all(userId).stream()
                        .filter(b -> Objects.equals(b.getId(), session.getBlockId()))
                        .anyMatch(b -> b.getStatus() == BlockStatus.COMPLETED
                                && Objects.equals(
                                        sessions.findByUserIdAndBlockIdAndStatusOrderByStartedAtAsc(
                                                        userId, b.getId(), WorkoutStatus.FINISHED)
                                                .getLast()
                                                .getId(),
                                        session.getId()));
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
                totals,
                found,
                session.getActiveKcal(),
                session.getKcalSource(),
                session.getActivityEntryId(),
                blockComplete,
                new WorkoutApi.SetTotals(
                        quantities.seconds(), TrainingMaths.kg(quantities.meters()), quantities.count()),
                headline(userId, session, type, logged, minutes, comparable));
    }

    /** The distance the session's sets recorded, in km, or null if none did (FR-TRN-40). */
    private BigDecimal distanceKm(WorkoutSession session) {
        BigDecimal meters = SessionHeadlines.Totals.of(sets.findBySessionIdOrderBySetNoAsc(session.getId()))
                .meters();
        return meters.signum() == 0
                ? null
                : meters.divide(BigDecimal.valueOf(1000), 3, java.math.RoundingMode.HALF_EVEN);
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

    private WorkoutApi.SuggestionView suggestionFor(UUID userId, WorkoutSession session, UUID weId, int setNo) {
        return view(userId, session).exercises().stream()
                .filter(e -> e.id().equals(weId))
                .flatMap(e -> e.sets().stream())
                .filter(s -> s.setNo() == setNo)
                .map(WorkoutApi.SetView::suggestion)
                .filter(Objects::nonNull)
                .findFirst()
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
        return TrainingMaths.kg(exercise.counted(set.getLoadEntered(), set.getBodyweightUsed()));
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
                e.getValue());
    }

    private static WorkoutApi.Pace pace(TrainingMaths.Pace pace) {
        return new WorkoutApi.Pace(
                TrainingMaths.kg(pace.today()), TrainingMaths.kg(pace.last()), TrainingMaths.percent(pace.change()));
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
