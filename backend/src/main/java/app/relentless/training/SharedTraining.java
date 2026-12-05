package app.relentless.training;

import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only training figures for what a person shares with a manager (SPEC FR-SHR-05, FR-SHR-06).
 * Every method takes the session types the share covers, holding null when sessions without a type
 * are covered, and returns nothing outside them, and runs
 * in the caller's transaction, bound to the person after the share was checked (FR-SHR-07). Nothing
 * here returns calories or heart rate.
 */
@Service
public class SharedTraining {

    private static final Set<WeightRule> BODYWEIGHT =
            EnumSet.of(WeightRule.BODYWEIGHT_MINUS, WeightRule.BODYWEIGHT_PLUS);

    private final WorkoutSessionRepository sessions;
    private final PersonalRecordRepository records;
    private final UserCalendar calendar;
    private final SetEntryRepository sets;
    private final ExerciseRepository exercises;
    private final ExerciseLookup lookup;
    private final WorkoutOverview overview;
    private final ReportService reports;
    private final BlockService blocks;
    private final GymUnits gymUnits;

    SharedTraining(
            WorkoutSessionRepository sessions,
            PersonalRecordRepository records,
            UserCalendar calendar,
            SetEntryRepository sets,
            ExerciseRepository exercises,
            ExerciseLookup lookup,
            WorkoutOverview overview,
            ReportService reports,
            BlockService blocks,
            GymUnits gymUnits) {
        this.sessions = sessions;
        this.records = records;
        this.calendar = calendar;
        this.sets = sets;
        this.exercises = exercises;
        this.lookup = lookup;
        this.overview = overview;
        this.reports = reports;
        this.blocks = blocks;
        this.gymUnits = gymUnits;
    }

    /** The unit the person's gym weights are in, unless an exercise has its own (FR-TRN-49). */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public WeightUnit gymUnit(UUID personId) {
        return gymUnits.gymDefault(personId);
    }

    /**
     * A finished session for a manager's list (FR-SHR-06), with no calories.
     *
     * @param volume its volume; without the exercises that count bodyweight when {@code
     *     bodyweightLeftOut}
     * @param previousVolume the previous same session's; null when bodyweight was left out
     * @param bodyweightLeftOut it has sets that count bodyweight, left out of its volume because body
     *     measurements aren't shared (FR-SHR-05)
     */
    public record SharedSession(
            UUID id,
            LocalDate day,
            String name,
            @Nullable Instant startedAt,
            @Nullable Instant endedAt,
            @Nullable Integer weekNo,
            @Nullable UUID typeId,
            @Nullable BigDecimal volume,
            @Nullable BigDecimal previousVolume,
            boolean bodyweightLeftOut) {}

    /**
     * A personal record from a shared session (§5.6).
     *
     * @param exerciseId null for a session's volume
     * @param bodyweight the figure counts bodyweight: an exercise that counts it, or a session's
     *     volume with such sets
     * @param weightUnit the unit to show it in: its exercise's, else the gym default (FR-TRN-49)
     */
    public record SharedRecord(
            RecordKind kind,
            @Nullable UUID exerciseId,
            @Nullable String exerciseName,
            BigDecimal value,
            @Nullable BigDecimal atLoad,
            @Nullable BigDecimal previousValue,
            Instant achievedAt,
            UUID sessionId,
            boolean bodyweight,
            WeightUnit weightUnit) {}

    /** One finished session, as a manager may see it in a list. */
    public record SharedSessionLine(
            UUID id,
            LocalDate day,
            String name,
            @Nullable Instant startedAt,
            @Nullable UUID typeId) {}

    /** The person's week so far: its first day and today, in their own calendar. */
    public record Week(LocalDate start, LocalDate today) {}

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Week thisWeek(UUID personId) {
        LocalDate today = calendar.today(personId);
        DayOfWeek start = calendar.weekStart(personId);
        return new Week(today.with(TemporalAdjusters.previousOrSame(start)), today);
    }

    /** The latest finished session of these types. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<SharedSessionLine> lastSession(UUID personId, Set<UUID> typeIds) {
        if (typeIds.isEmpty()) {
            return Optional.empty();
        }
        return sessions.findTop50ByUserIdAndStatusOrderByStartedAtDesc(personId, WorkoutStatus.FINISHED).stream()
                .filter(s -> typeIds.contains(s.getSessionTypeId()))
                .findFirst()
                .map(SharedTraining::line);
    }

    /** Finished sessions of these types on days from {@code from} to {@code to}, newest first. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<SharedSessionLine> sessions(UUID personId, Set<UUID> typeIds, LocalDate from, LocalDate to) {
        if (typeIds.isEmpty()) {
            return List.of();
        }
        return sessions
                .findByUserIdAndStatusAndOccurredOnBetweenOrderByStartedAtAsc(
                        personId, WorkoutStatus.FINISHED, from, to)
                .stream()
                .filter(s -> typeIds.contains(s.getSessionTypeId()))
                .map(SharedTraining::line)
                .toList()
                .reversed();
    }

    /** How many personal records sessions of these types set from the start of a day, in the person's zone. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public int recordsSince(UUID personId, Set<UUID> typeIds, LocalDate day) {
        if (typeIds.isEmpty()) {
            return 0;
        }
        Instant since = day.atStartOfDay(calendar.zone(personId)).toInstant();
        List<WorkoutSession> recent = sessions.findByUserIdAndStatusAndStartedAtGreaterThanEqualOrderByStartedAtAsc(
                personId, WorkoutStatus.FINISHED, since);
        Collection<UUID> ids = recent.stream()
                .filter(s -> typeIds.contains(s.getSessionTypeId()))
                .map(WorkoutSession::getId)
                .toList();
        int count = 0;
        for (UUID id : ids) {
            count += records.findBySessionId(id).size();
        }
        return count;
    }

    /**
     * Finished sessions of these types on days from {@code from} to {@code to}, newest first, with
     * their volumes. Without {@code body}, sets that count bodyweight are left out of each volume.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<SharedSession> sessionList(
            UUID personId, Set<UUID> typeIds, LocalDate from, LocalDate to, boolean body) {
        if (typeIds.isEmpty()) {
            return List.of();
        }
        List<WorkoutSession> found = sessions
                .findByUserIdAndStatusAndOccurredOnBetweenOrderByStartedAtAsc(
                        personId, WorkoutStatus.FINISHED, from, to)
                .stream()
                .filter(s -> typeIds.contains(s.getSessionTypeId()))
                .toList()
                .reversed();
        Map<UUID, BigDecimal> without = body ? Map.of() : volumesWithoutBodyweight(found);
        return found.stream()
                .map(s -> {
                    BigDecimal less = without.get(s.getId());
                    return new SharedSession(
                            s.getId(),
                            s.getOccurredOn(),
                            s.getName(),
                            s.getStartedAt(),
                            s.getEndedAt(),
                            s.getWeekNo(),
                            s.getSessionTypeId(),
                            less == null ? s.getVolume() : less,
                            less == null ? s.getPreviousVolume() : null,
                            less != null);
                })
                .toList();
    }

    /** One finished session of these types, as its owner's summary shows it; empty for any other. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<WorkoutApi.WorkoutView> session(UUID personId, UUID sessionId, Set<UUID> typeIds) {
        return sessions.findByIdAndUserId(sessionId, personId)
                .filter(WorkoutSession::isFinished)
                .filter(s -> typeIds.contains(s.getSessionTypeId()))
                .map(s -> overview.view(personId, s));
    }

    /** The exercises done in sessions of these types, with their history from those sessions alone. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public ReportApi.ExerciseSummaries exercises(UUID personId, Set<UUID> typeIds) {
        if (typeIds.isEmpty()) {
            return new ReportApi.ExerciseSummaries(List.of());
        }
        return reports.exerciseSummaries(personId, typeIds);
    }

    /** An exercise's page from sessions of these types alone; empty if it wasn't done in one. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<ReportApi.ExerciseReport> exercise(UUID personId, UUID exerciseId, Set<UUID> typeIds) {
        boolean done = exercises(personId, typeIds).exercises().stream()
                .anyMatch(e -> e.exerciseId().equals(exerciseId));
        return done ? Optional.of(reports.exercise(personId, exerciseId, typeIds)) : Optional.empty();
    }

    /** The exercises' names and weight rules, by id. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<UUID, ExerciseRef> exerciseRefs(UUID personId, Collection<UUID> exerciseIds) {
        if (exerciseIds.isEmpty()) {
            return Map.of();
        }
        WeightUnit gym = gymUnits.gymDefault(personId);
        return exercises.findByUserIdAndIdIn(personId, Set.copyOf(exerciseIds)).stream()
                .collect(Collectors.toMap(
                        Exercise::getId, e -> new ExerciseRef(e.getId(), e.getName(), e.getWeightRule(), e.unit(gym))));
    }

    /** An exercise's name, whether its load counts bodyweight, and the unit its weights are in. */
    public record ExerciseRef(UUID id, String name, WeightRule weightRule, WeightUnit weightUnit) {

        public boolean countsBodyweight() {
            return weightRule.needsBodyweight();
        }
    }

    /**
     * The active block's grid, with only the sessions of these types (FR-TRN-16); empty without an
     * active block or with none of its sessions of these types.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<ReportApi.BlockGrid> plan(UUID personId, Set<UUID> typeIds) {
        Optional<Block> active = blocks.active(personId);
        if (active.isEmpty()) {
            return Optional.empty();
        }
        Set<UUID> kept = active.get().getSessions().stream()
                .filter(t -> typeIds.contains(t.getSessionTypeId()))
                .map(SessionTemplate::getId)
                .collect(Collectors.toSet());
        if (kept.isEmpty()) {
            return Optional.empty();
        }
        ReportApi.BlockGrid grid = reports.grid(personId, active.get());
        return Optional.of(new ReportApi.BlockGrid(
                grid.blockId(),
                grid.name(),
                grid.weeks(),
                grid.status(),
                grid.sessions().stream()
                        .filter(s -> kept.contains(s.sessionTemplateId()))
                        .toList(),
                grid.weekTotals(),
                grid.blockVolume(),
                grid.previousBlockId(),
                grid.previousBlockVolume(),
                grid.blockPercentChange(),
                grid.sessionsDone(),
                grid.sessionsPlanned()));
    }

    /** The latest personal records set in sessions of these types, newest first. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<SharedRecord> latestRecords(UUID personId, Set<UUID> typeIds, int limit) {
        if (typeIds.isEmpty()) {
            return List.of();
        }
        List<WorkoutSession> recent =
                sessions.findTop50ByUserIdAndStatusOrderByStartedAtDesc(personId, WorkoutStatus.FINISHED).stream()
                        .filter(s -> typeIds.contains(s.getSessionTypeId()))
                        .toList();
        List<PersonalRecord> found = new ArrayList<>();
        for (WorkoutSession s : recent) {
            found.addAll(records.findBySessionId(s.getId()));
            if (found.size() >= limit) {
                break;
            }
        }
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, ExerciseRef> refs = exerciseRefs(
                personId,
                found.stream()
                        .map(PersonalRecord::getExerciseId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet()));
        Set<UUID> withBodyweight = sessionsWithBodyweight(
                found.stream().map(PersonalRecord::getSessionId).collect(Collectors.toSet()));
        WeightUnit gym = gymUnits.gymDefault(personId);
        return found.stream()
                .sorted((a, b) -> b.getAchievedAt().compareTo(a.getAchievedAt()))
                .limit(limit)
                .map(r -> {
                    ExerciseRef ref = r.getExerciseId() == null ? null : refs.get(r.getExerciseId());
                    boolean bodyweight =
                            ref == null ? withBodyweight.contains(r.getSessionId()) : ref.countsBodyweight();
                    return new SharedRecord(
                            r.getKind(),
                            r.getExerciseId(),
                            ref == null ? null : ref.name(),
                            r.getValue(),
                            r.getAtLoad(),
                            r.getPreviousValue(),
                            r.getAchievedAt(),
                            r.getSessionId(),
                            bodyweight,
                            ref == null ? gym : ref.weightUnit());
                })
                .toList();
    }

    /**
     * Whether a {@code training.*} figure reads only what this share covers (FR-SHR-05): every
     * session with weight and reps is of these types, and, without body measurements, no figure it
     * reads counts bodyweight.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public boolean trainingMetricShared(UUID personId, String metric, Set<UUID> typeIds, boolean body) {
        List<UUID> types = sets.findTypesWithWeightAndReps(personId);
        if (types.stream().anyMatch(t -> !typeIds.contains(t))) {
            return false;
        }
        if (body) {
            return true;
        }
        if (metric.startsWith(TrainingMetrics.E1RM)) {
            try {
                UUID id = lookup.resolve(
                        personId,
                        metric.substring(TrainingMetrics.E1RM.length())
                                .replace('_', ' ')
                                .strip());
                return exercises
                        .findByIdAndUserId(id, personId)
                        .map(e -> !e.getWeightRule().needsBodyweight())
                        .orElse(false);
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        return !sets.existsByUserIdAndWeightRuleIn(personId, BODYWEIGHT);
    }

    /** For each session with a set that counts bodyweight, its volume without those sets. */
    private Map<UUID, BigDecimal> volumesWithoutBodyweight(List<WorkoutSession> of) {
        if (of.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<SetEntry>> bySession =
                sets
                        .findBySessionIdInOrderBySetNoAsc(
                                of.stream().map(WorkoutSession::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(SetEntry::getSessionId));
        Map<UUID, BigDecimal> out = new HashMap<>();
        for (Map.Entry<UUID, List<SetEntry>> e : bySession.entrySet()) {
            if (e.getValue().stream().anyMatch(SharedTraining::countsBodyweight)) {
                out.put(
                        e.getKey(),
                        TrainingMaths.kg(TrainingMaths.volume(e.getValue().stream()
                                .filter(s -> s.isWeightAndReps() && !countsBodyweight(s))
                                .map(SetEntry::figures)
                                .toList())));
            }
        }
        return out;
    }

    private Set<UUID> sessionsWithBodyweight(Collection<UUID> sessionIds) {
        Set<UUID> out = new HashSet<>();
        for (SetEntry s : sets.findBySessionIdInOrderBySetNoAsc(sessionIds)) {
            if (countsBodyweight(s)) {
                out.add(s.getSessionId());
            }
        }
        return out;
    }

    private static boolean countsBodyweight(SetEntry s) {
        return s.getWeightRule() != null && s.getWeightRule().needsBodyweight();
    }

    private static SharedSessionLine line(WorkoutSession s) {
        return new SharedSessionLine(s.getId(), s.getOccurredOn(), s.getName(), s.getStartedAt(), s.getSessionTypeId());
    }
}
