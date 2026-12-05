package app.relentless.training;

import static app.relentless.training.TrainingProblems.notFound;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.settings.SettingsService;
import app.relentless.training.ReportApi.CellStatus;
import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The block grid and the training reports (FR-TRN-16 to FR-TRN-19), worked out from logged sets
 * with the calculations of SPEC §5.6.
 */
@Service
public class ReportService {

    static final int MAX_WEEKS = 52;

    private final BlockService blocks;
    private final ExerciseService exercises;
    private final WorkoutSessionRepository sessions;
    private final SetEntryRepository sets;
    private final TrainingHistory history;
    private final UserCalendar calendar;
    private final SettingsService settings;
    private final RowLevelSecurity rowLevelSecurity;

    private final GymUnits gymUnits;

    ReportService(
            BlockService blocks,
            ExerciseService exercises,
            WorkoutSessionRepository sessions,
            SetEntryRepository sets,
            TrainingHistory history,
            UserCalendar calendar,
            SettingsService settings,
            RowLevelSecurity rowLevelSecurity,
            GymUnits gymUnits) {
        this.gymUnits = gymUnits;
        this.blocks = blocks;
        this.exercises = exercises;
        this.sessions = sessions;
        this.sets = sets;
        this.history = history;
        this.calendar = calendar;
        this.settings = settings;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    // --- Block grid (FR-TRN-16) ---

    /** The grid for a block: the one given, else the active one, else the latest. */
    @Transactional(readOnly = true)
    public ReportApi.BlockGrid blockGrid(UUID userId, UUID blockId) {
        rowLevelSecurity.bindUser(userId);
        return grid(userId, block(userId, blockId));
    }

    Block block(UUID userId, UUID blockId) {
        if (blockId != null) {
            return blocks.load(userId, blockId);
        }
        return blocks.active(userId)
                .or(() -> blocks.all(userId).stream().findFirst())
                .orElseThrow(() -> notFound("block"));
    }

    ReportApi.BlockGrid grid(UUID userId, Block block) {
        List<WorkoutSession> inBlock = new ArrayList<>();
        inBlock.addAll(sessions.findByUserIdAndBlockIdAndStatusOrderByStartedAtAsc(
                userId, block.getId(), WorkoutStatus.FINISHED));
        inBlock.addAll(sessions.findByUserIdAndBlockIdAndStatusOrderByStartedAtAsc(
                userId, block.getId(), WorkoutStatus.ACTIVE));
        Map<String, WorkoutSession> cells = new HashMap<>();
        for (WorkoutSession s : inBlock) {
            if (s.getSessionTemplateId() != null && s.getWeekNo() != null) {
                cells.put(s.getSessionTemplateId() + "/" + s.getWeekNo(), s);
            }
        }
        Map<UUID, WorkoutSession> previous = new HashMap<>();
        for (WorkoutSession s : cells.values()) {
            WorkoutSession p = s.isFinished() && s.getPreviousSessionId() != null
                    ? history.sessionsById(userId, Set.of(s.getPreviousSessionId()))
                            .get(s.getPreviousSessionId())
                    : history.previousSame(userId, s.getName(), s.getStartedAt(), s.getId())
                            .orElse(null);
            if (p != null) {
                previous.put(s.getId(), p);
            }
        }
        List<WorkoutSession> all = new ArrayList<>(cells.values());
        all.addAll(previous.values());
        Map<UUID, Map<UUID, List<SetEntry>>> setsOf = history.setsBySessionAndExercise(all);

        Set<UUID> exerciseIds = new HashSet<>();
        block.getSessions().forEach(t -> t.getExercises().forEach(e -> exerciseIds.add(e.getExerciseId())));
        cells.values()
                .forEach(s -> exerciseIds.addAll(
                        setsOf.getOrDefault(s.getId(), Map.of()).keySet()));
        Map<UUID, Exercise> library = exerciseIds.isEmpty() ? Map.of() : exercises.byId(userId, exerciseIds);

        List<ReportApi.GridSession> rows = new ArrayList<>();
        BigDecimal[] weekVolume = new BigDecimal[block.getWeeks() + 1];
        BigDecimal[] weekPrevious = new BigDecimal[block.getWeeks() + 1];
        int[] weekDone = new int[block.getWeeks() + 1];
        int done = 0;
        for (SessionTemplate template : block.getSessions()) {
            List<ReportApi.GridCell> sessionCells = new ArrayList<>();
            LinkedHashSet<UUID> order = new LinkedHashSet<>();
            template.getExercises().forEach(e -> order.add(e.getExerciseId()));
            for (int week = 1; week <= block.getWeeks(); week++) {
                WorkoutSession s = cells.get(template.getId() + "/" + week);
                if (s == null) {
                    sessionCells.add(
                            new ReportApi.GridCell(week, CellStatus.NOT_DONE, null, null, null, null, null, null));
                    continue;
                }
                order.addAll(setsOf.getOrDefault(s.getId(), Map.of()).keySet());
                BigDecimal volume = volume(setsOf.getOrDefault(s.getId(), Map.of()));
                WorkoutSession p = previous.get(s.getId());
                BigDecimal before = p == null ? null : TrainingMaths.kg(p.getVolume());
                weekVolume[week] = add(weekVolume[week], volume);
                if (before != null) {
                    weekPrevious[week] = add(weekPrevious[week], before);
                }
                if (s.isFinished()) {
                    weekDone[week]++;
                    done++;
                }
                sessionCells.add(new ReportApi.GridCell(
                        week,
                        s.isFinished() ? CellStatus.DONE : CellStatus.LIVE,
                        s.getId(),
                        s.getOccurredOn(),
                        volume,
                        before,
                        TrainingMaths.percent(TrainingMaths.change(volume, before)),
                        s.isFinished() || before == null || before.signum() == 0
                                ? null
                                : volume.divide(before, 4, RoundingMode.HALF_EVEN)
                                        .doubleValue()));
            }
            List<ReportApi.GridExercise> exerciseRows = new ArrayList<>();
            for (UUID exerciseId : order) {
                List<ReportApi.GridExerciseCell> exerciseCells = new ArrayList<>();
                for (int week = 1; week <= block.getWeeks(); week++) {
                    WorkoutSession s = cells.get(template.getId() + "/" + week);
                    List<SetEntry> mine = s == null
                            ? List.of()
                            : setsOf.getOrDefault(s.getId(), Map.of()).getOrDefault(exerciseId, List.of());
                    if (mine.isEmpty()) {
                        exerciseCells.add(new ReportApi.GridExerciseCell(week, List.of(), null, null, null));
                        continue;
                    }
                    BigDecimal volume = volume(mine);
                    WorkoutSession p = previous.get(s.getId());
                    List<SetEntry> theirs = p == null
                            ? List.of()
                            : setsOf.getOrDefault(p.getId(), Map.of()).getOrDefault(exerciseId, List.of());
                    BigDecimal before = theirs.isEmpty() ? null : volume(theirs);
                    exerciseCells.add(new ReportApi.GridExerciseCell(
                            week,
                            gridSets(mine),
                            volume,
                            before,
                            TrainingMaths.percent(TrainingMaths.change(volume, before))));
                }
                Exercise exercise = library.get(exerciseId);
                exerciseRows.add(new ReportApi.GridExercise(
                        exerciseId, exercise == null ? "" : exercise.getName(), exerciseCells));
            }
            rows.add(new ReportApi.GridSession(template.getId(), template.getName(), sessionCells, exerciseRows));
        }
        List<ReportApi.GridWeek> weeks = new ArrayList<>();
        BigDecimal blockVolume = BigDecimal.ZERO;
        for (int week = 1; week <= block.getWeeks(); week++) {
            BigDecimal volume = weekVolume[week] == null ? BigDecimal.ZERO : weekVolume[week];
            blockVolume = blockVolume.add(volume);
            weeks.add(new ReportApi.GridWeek(
                    week,
                    volume,
                    weekPrevious[week],
                    TrainingMaths.percent(TrainingMaths.change(weekVolume[week], weekPrevious[week])),
                    weekDone[week],
                    block.getSessions().size()));
        }
        Optional<Block> before = Optional.ofNullable(block.getCopiedFromBlockId())
                .flatMap(id -> blocks.all(userId).stream()
                        .filter(b -> Objects.equals(b.getId(), id))
                        .findFirst());
        BigDecimal previousBlockVolume = before.map(b -> totalVolume(userId, b)).orElse(null);
        return new ReportApi.BlockGrid(
                block.getId(),
                block.getName(),
                block.getWeeks(),
                block.getStatus(),
                rows,
                weeks,
                TrainingMaths.kg(blockVolume),
                before.map(Block::getId).orElse(null),
                previousBlockVolume,
                TrainingMaths.percent(TrainingMaths.change(blockVolume, previousBlockVolume)),
                done,
                block.getWeeks() * block.getSessions().size());
    }

    private BigDecimal totalVolume(UUID userId, Block block) {
        return TrainingMaths.kg(
                sessions
                        .findByUserIdAndBlockIdAndStatusOrderByStartedAtAsc(
                                userId, block.getId(), WorkoutStatus.FINISHED)
                        .stream()
                        .map(WorkoutSession::getVolume)
                        .filter(Objects::nonNull)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    // --- By exercise (FR-TRN-17) ---

    @Transactional(readOnly = true)
    public ReportApi.ExerciseReport exercise(UUID userId, UUID exerciseId, LocalDate from, LocalDate to) {
        rowLevelSecurity.bindUser(userId);
        return exerciseDetail(userId, exerciseId, from, to, null).report();
    }

    /**
     * An exercise's report from sessions of these types alone, for what a person shares (FR-SHR-05).
     * In the caller's transaction, under the binding it has: a manager's read keeps its share
     * (FR-SHR-07).
     */
    ReportApi.ExerciseReport exercise(UUID userId, UUID exerciseId, Set<UUID> typeIds) {
        return exerciseDetail(userId, exerciseId, null, null, typeIds).report();
    }

    /** An exercise's report, with its latest session's best set for stalls. */
    private record ExerciseDetail(ReportApi.ExerciseReport report, ReportApi.BestSet latest, int maxReps) {}

    /** @param typeIds only sessions of these types; null for every session */
    private ExerciseDetail exerciseDetail(
            UUID userId, UUID exerciseId, LocalDate from, LocalDate to, Set<UUID> typeIds) {
        Exercise exercise = exercises.load(userId, exerciseId);
        int maxReps = settings.value(userId, "training.e1rmMaxReps").intValue();
        // Every set done shows, so each can be opened and changed (FR-TRN-48); the figures and
        // records cover counted sets of weight and reps (FR-TRN-40).
        List<SetEntry> all = sets.findByUserIdAndExerciseId(userId, exerciseId);
        Map<UUID, WorkoutSession> byId = history.sessionsById(
                userId, all.stream().map(SetEntry::getSessionId).collect(Collectors.toSet()));
        List<WorkoutSession> done = byId.values().stream()
                .filter(WorkoutSession::isFinished)
                .filter(s -> typeIds == null || typeIds.contains(s.getSessionTypeId()))
                .filter(s -> (from == null || !s.getOccurredOn().isBefore(from))
                        && (to == null || !s.getOccurredOn().isAfter(to)))
                .sorted(Comparator.comparing(WorkoutSession::getStartedAt))
                .toList();
        Map<UUID, List<SetEntry>> bySession = all.stream()
                .collect(Collectors.groupingBy(SetEntry::getSessionId, LinkedHashMap::new, Collectors.toList()));

        List<ReportApi.ExerciseSession> historyRows = new ArrayList<>();
        List<ReportApi.BestSet> candidates = new ArrayList<>();
        TreeMap<BigDecimal, ReportApi.RepsAtLoad> repsAtLoad = new TreeMap<>(Comparator.reverseOrder());
        BigDecimal heaviest = null;
        BigDecimal bestE1rm = null;
        BigDecimal bestVolume = null;
        ReportApi.BestSet heaviestSet = null;
        ReportApi.BestSet bestE1rmSet = null;
        WorkoutSession bestVolumeSession = null;
        DayOfWeek weekStart = calendar.weekStart(userId);
        TreeMap<LocalDate, Stalls.Week> weekly = new TreeMap<>();
        ReportApi.BestSet latest = null;
        for (WorkoutSession s : done) {
            latest = null;
            List<SetEntry> shown = bySession.get(s.getId()).stream()
                    .sorted(Comparator.comparing(SetEntry::getSetNo))
                    .toList();
            List<SetEntry> mine = shown.stream()
                    .filter(e -> e.getKind().counts() && e.isWeightAndReps())
                    .toList();
            BigDecimal top = mine.stream()
                    .map(SetEntry::getLoadCounted)
                    .max(Comparator.naturalOrder())
                    .orElse(BigDecimal.ZERO);
            BigDecimal e1rm = mine.stream()
                    .map(e -> TrainingMaths.e1rm(e.getLoadCounted(), e.getReps(), maxReps))
                    .filter(Objects::nonNull)
                    .max(Comparator.naturalOrder())
                    .orElse(null);
            BigDecimal volume = volume(mine);
            historyRows.add(new ReportApi.ExerciseSession(
                    s.getId(), s.getOccurredOn(), s.getName(), s.getWeekNo(), historySets(shown), top, e1rm, volume));
            if (mine.isEmpty()) {
                continue;
            }
            heaviest = max(heaviest, top);
            bestE1rm = max(bestE1rm, e1rm);
            if (bestVolume == null || volume.compareTo(bestVolume) >= 0) {
                bestVolume = volume;
                bestVolumeSession = s;
            }
            for (SetEntry e : mine) {
                if (e.getReps() < 1) {
                    continue;
                }
                ReportApi.BestSet candidate = bestSet(s, e, maxReps);
                candidates.add(candidate);
                if (latest == null || BEST_SET.compare(candidate, latest) > 0) {
                    latest = candidate;
                }
                // The latest set to reach a record is the one shown (sessions are oldest first).
                if (heaviestSet == null || candidate.loadCounted().compareTo(heaviestSet.loadCounted()) >= 0) {
                    heaviestSet = candidate;
                }
                if (candidate.e1rm() != null
                        && (bestE1rmSet == null || candidate.e1rm().compareTo(bestE1rmSet.e1rm()) >= 0)) {
                    bestE1rmSet = candidate;
                }
                ReportApi.RepsAtLoad best = repsAtLoad.get(e.getLoadCounted());
                if (best == null || e.getReps() > best.reps()) {
                    repsAtLoad.put(
                            e.getLoadCounted(),
                            new ReportApi.RepsAtLoad(
                                    e.getLoadCounted(), e.getReps(), s.getOccurredOn(), e.getId(), s.getId()));
                }
            }
            LocalDate week = s.getOccurredOn().with(TemporalAdjusters.previousOrSame(weekStart));
            Stalls.Week was = weekly.get(week);
            weekly.put(
                    week,
                    new Stalls.Week(
                            was == null ? e1rm : max(was.bestE1rm(), e1rm),
                            was == null ? volume : max(was.volume(), volume)));
        }
        List<ReportApi.BestSet> bestSets =
                candidates.stream().sorted(BEST_SET.reversed()).limit(5).toList();
        ReportApi.ExerciseReport report = new ReportApi.ExerciseReport(
                exercise.getId(),
                exercise.getName(),
                exercise.getWeightRule(),
                exercise.getRecords(),
                historyRows,
                bestSets,
                new ReportApi.ExerciseRecords(
                        heaviest,
                        bestE1rm,
                        bestVolume,
                        repsAtLoad.values().stream().limit(8).toList(),
                        heaviestSet,
                        bestE1rmSet,
                        bestVolumeSession == null ? null : bestVolumeSession.getId(),
                        bestVolumeSession == null ? null : bestVolumeSession.getOccurredOn()),
                Stalls.weeksWithoutImprovement(List.copyOf(weekly.values())),
                gymUnits.of(userId, exercise),
                exercise.getWeightUnit(),
                typedIn(all, WeightUnit.KG),
                typedIn(all, WeightUnit.LB));
        return new ExerciseDetail(report, latest, maxReps);
    }

    /** How many of the sets have a weight typed in {@code unit}. */
    private static int typedIn(List<SetEntry> of, WeightUnit unit) {
        return (int) of.stream()
                .filter(s -> s.loadEnteredOrNull() != null && s.getEnteredUnit() == unit)
                .count();
    }

    private static ReportApi.BestSet bestSet(WorkoutSession session, SetEntry e, int maxReps) {
        return new ReportApi.BestSet(
                session.getOccurredOn(),
                e.getLoadEntered(),
                e.getLoadCounted(),
                e.getReps(),
                TrainingMaths.e1rm(e.getLoadCounted(), e.getReps(), maxReps),
                e.getId(),
                session.getId(),
                e.enteredAmountOrNull(),
                e.getEnteredUnit());
    }

    // --- The exercises list (FR-TRN-47) ---

    /**
     * What each exercise's history comes to: sessions, sets, the first and last day done, the best
     * set last time and the heaviest load. Only exercises with a set in a finished session.
     */
    @Transactional(readOnly = true)
    public ReportApi.ExerciseSummaries exerciseSummaries(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return exerciseSummaries(userId, null);
    }

    /**
     * As {@link #exerciseSummaries(UUID)}, from sessions of these types alone (FR-SHR-05); null for
     * every session. In the caller's transaction, under the binding it has: a manager's read keeps
     * its share (FR-SHR-07).
     */
    ReportApi.ExerciseSummaries exerciseSummaries(UUID userId, Set<UUID> typeIds) {
        int maxReps = settings.value(userId, "training.e1rmMaxReps").intValue();
        List<SetEntry> all = sets.findByUserId(userId);
        Map<UUID, WorkoutSession> byId = history.sessionsById(
                userId, all.stream().map(SetEntry::getSessionId).collect(Collectors.toSet()));
        Map<UUID, List<SetEntry>> byExercise = all.stream()
                .filter(e -> byId.containsKey(e.getSessionId())
                        && byId.get(e.getSessionId()).isFinished()
                        && (typeIds == null
                                || typeIds.contains(byId.get(e.getSessionId()).getSessionTypeId())))
                .collect(Collectors.groupingBy(SetEntry::getExerciseId));
        List<ReportApi.ExerciseSummary> result = new ArrayList<>();
        for (Map.Entry<UUID, List<SetEntry>> entry : byExercise.entrySet()) {
            List<SetEntry> done = entry.getValue();
            Map<UUID, List<SetEntry>> bySession = done.stream().collect(Collectors.groupingBy(SetEntry::getSessionId));
            List<WorkoutSession> sessionsDone = bySession.keySet().stream()
                    .map(byId::get)
                    .sorted(Comparator.comparing(WorkoutSession::getStartedAt))
                    .toList();
            WorkoutSession last = sessionsDone.getLast();
            ReportApi.BestSet lastBest = bySession.get(last.getId()).stream()
                    .filter(e -> e.getKind().counts() && e.isWeightAndReps() && e.getReps() > 0)
                    .map(e -> bestSet(last, e, maxReps))
                    .max(BEST_SET)
                    .orElse(null);
            BigDecimal heaviest = done.stream()
                    .filter(e -> e.getKind().counts() && e.isWeightAndReps())
                    .map(SetEntry::getLoadCounted)
                    .filter(Objects::nonNull)
                    .max(Comparator.naturalOrder())
                    .orElse(null);
            result.add(new ReportApi.ExerciseSummary(
                    entry.getKey(),
                    sessionsDone.size(),
                    done.size(),
                    sessionsDone.getFirst().getOccurredOn(),
                    last.getOccurredOn(),
                    lastBest,
                    heaviest));
        }
        result.sort(Comparator.comparing(ReportApi.ExerciseSummary::lastDone).reversed());
        return new ReportApi.ExerciseSummaries(result);
    }

    /** Best estimated one-rep max first, then the heavier load. */
    private static final Comparator<ReportApi.BestSet> BEST_SET = Comparator.comparing(
                    (ReportApi.BestSet b) -> b.e1rm() == null ? BigDecimal.ZERO : b.e1rm())
            .thenComparing(ReportApi.BestSet::loadCounted);

    /**
     * A set that beats {@code best}'s estimated one-rep max: the fewest reps at the latest load, or
     * one more rep at the best's own load. Null when neither stays within {@code maxReps}.
     */
    static ReportApi.StallTarget stallTarget(ReportApi.BestSet best, ReportApi.BestSet latest, int maxReps) {
        if (best == null || best.e1rm() == null) {
            return null;
        }
        if (latest != null && latest.loadCounted().signum() > 0) {
            for (int reps = Math.max(1, latest.reps() + 1); reps <= maxReps; reps++) {
                BigDecimal e1rm = TrainingMaths.e1rm(latest.loadCounted(), reps, maxReps);
                if (e1rm != null && e1rm.compareTo(best.e1rm()) > 0) {
                    return new ReportApi.StallTarget(
                            latest.loadEntered(), reps, latest.enteredAmount(), latest.enteredUnit());
                }
            }
        }
        return best.reps() + 1 <= maxReps
                ? new ReportApi.StallTarget(
                        best.loadEntered(), best.reps() + 1, best.enteredAmount(), best.enteredUnit())
                : null;
    }

    // --- By muscle and group (FR-TRN-18) ---

    /**
     * @param byGroup by muscle group rather than muscle
     * @param weeks how many weeks, ending with this one
     */
    @Transactional(readOnly = true)
    public ReportApi.MuscleReport muscles(UUID userId, boolean byGroup, int weeks, LocalDate until) {
        rowLevelSecurity.bindUser(userId);
        int span = Math.max(1, Math.min(MAX_WEEKS, weeks));
        DayOfWeek weekStart = calendar.weekStart(userId);
        LocalDate last =
                (until == null ? calendar.today(userId) : until).with(TemporalAdjusters.previousOrSame(weekStart));
        LocalDate first = last.minusWeeks(span - 1L);
        List<LocalDate> starts = new ArrayList<>();
        for (int i = 0; i < span; i++) {
            starts.add(first.plusWeeks(i));
        }
        BigDecimal secondary =
                settings.value(userId, "training.secondaryMuscleWeight").decimalValue();
        ExerciseService.Lookup lookup = exercises.lookup();
        List<WorkoutSession> done = sessions.findByUserIdAndStatusAndOccurredOnBetweenOrderByStartedAtAsc(
                userId, WorkoutStatus.FINISHED, first, last.plusDays(6));
        Map<UUID, Map<UUID, List<SetEntry>>> setsOf = history.setsBySessionAndExercise(done);
        Set<UUID> exerciseIds =
                setsOf.values().stream().flatMap(m -> m.keySet().stream()).collect(Collectors.toSet());
        Map<UUID, Exercise> library = exerciseIds.isEmpty() ? Map.of() : exercises.byId(userId, exerciseIds);

        Map<UUID, MuscleAttribution.Credit[]> perMuscle = new HashMap<>();
        for (WorkoutSession s : done) {
            int index = (int) java.time.temporal.ChronoUnit.WEEKS.between(
                    first, s.getOccurredOn().with(TemporalAdjusters.previousOrSame(weekStart)));
            for (Map.Entry<UUID, List<SetEntry>> e :
                    setsOf.getOrDefault(s.getId(), Map.of()).entrySet()) {
                Exercise exercise = library.get(e.getKey());
                if (exercise == null) {
                    continue;
                }
                for (SetEntry set : e.getValue()) {
                    // The muscle map covers sets of weight and reps (FR-TRN-40).
                    if (!set.getKind().counts() || !set.isWeightAndReps()) {
                        continue;
                    }
                    MuscleAttribution.credit(
                                    exercise.getMuscles(), set.figures().volume(), secondary)
                            .forEach((muscleId, credit) -> {
                                MuscleAttribution.Credit[] row = perMuscle.computeIfAbsent(muscleId, k -> empty(span));
                                row[index] = row[index].plus(credit);
                            });
                }
            }
        }
        List<ReportApi.MuscleRow> rows = new ArrayList<>();
        if (byGroup) {
            for (MuscleGroup group : lookup.groups().values()) {
                MuscleAttribution.Credit[] sum = empty(span);
                lookup.muscles().values().stream()
                        .filter(m -> m.getGroupId().equals(group.getId()))
                        .map(m -> perMuscle.get(m.getId()))
                        .filter(Objects::nonNull)
                        .forEach(row -> {
                            for (int i = 0; i < span; i++) {
                                sum[i] = sum[i].plus(row[i]);
                            }
                        });
                rows.add(row(group.getKey(), group.getName(), group.getKey(), sum));
            }
        } else {
            for (Muscle m : lookup.muscles().values()) {
                rows.add(row(
                        m.getKey(),
                        m.getName(),
                        lookup.groupKey(m.getGroupId()),
                        perMuscle.getOrDefault(m.getId(), empty(span))));
            }
        }
        List<ReportApi.MuscleRow> muscleRows = byGroup
                ? lookup.muscles().values().stream()
                        .map(m -> row(
                                m.getKey(),
                                m.getName(),
                                lookup.groupKey(m.getGroupId()),
                                perMuscle.getOrDefault(m.getId(), empty(span))))
                        .toList()
                : rows;
        BigDecimal busiest = muscleRows.stream()
                .map(ReportApi.MuscleRow::averageWeeklyVolume)
                .max(Comparator.naturalOrder())
                .orElse(BigDecimal.ZERO);
        List<ReportApi.BodyMapShade> map = muscleRows.stream()
                .map(r -> new ReportApi.BodyMapShade(
                        r.key(),
                        busiest.signum() == 0
                                ? 0
                                : r.averageWeeklyVolume()
                                        .divide(busiest, 4, RoundingMode.HALF_EVEN)
                                        .doubleValue()))
                .toList();
        return new ReportApi.MuscleReport(byGroup ? "group" : "muscle", starts, rows, map, secondary);
    }

    private static MuscleAttribution.Credit[] empty(int span) {
        MuscleAttribution.Credit[] row = new MuscleAttribution.Credit[span];
        java.util.Arrays.fill(row, MuscleAttribution.Credit.NONE);
        return row;
    }

    private static ReportApi.MuscleRow row(String key, String name, String groupKey, MuscleAttribution.Credit[] weeks) {
        List<BigDecimal> setCounts = new ArrayList<>();
        List<BigDecimal> volumes = new ArrayList<>();
        BigDecimal totalSets = BigDecimal.ZERO;
        BigDecimal totalVolume = BigDecimal.ZERO;
        for (MuscleAttribution.Credit c : weeks) {
            setCounts.add(c.sets().setScale(1, RoundingMode.HALF_EVEN));
            volumes.add(TrainingMaths.kg(c.volume()));
            totalSets = totalSets.add(c.sets());
            totalVolume = totalVolume.add(c.volume());
        }
        BigDecimal n = BigDecimal.valueOf(weeks.length);
        return new ReportApi.MuscleRow(
                key,
                name,
                groupKey,
                setCounts,
                volumes,
                totalSets.divide(n, 1, RoundingMode.HALF_EVEN),
                totalVolume.divide(n, 2, RoundingMode.HALF_EVEN));
    }

    // --- By session and block (FR-TRN-19) ---

    /** @param stallWeeks weeks without improvement that count as a stall; the Training context sets it */
    @Transactional(readOnly = true)
    public ReportApi.SessionReport sessions(UUID userId, UUID blockId, int stallWeeks) {
        rowLevelSecurity.bindUser(userId);
        Block block = block(userId, blockId);
        ReportApi.BlockGrid grid = grid(userId, block);
        List<ReportApi.SessionSeries> series = grid.sessions().stream()
                .map(s -> new ReportApi.SessionSeries(
                        s.name(),
                        s.cells().stream()
                                .map(c -> new ReportApi.SeriesWeek(c.week(), c.volume(), c.percentChange()))
                                .toList()))
                .toList();
        List<ReportApi.Stall> stalls = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (ReportApi.GridSession s : grid.sessions()) {
            for (ReportApi.GridExercise e : s.exercises()) {
                if (seen.add(e.exerciseId())) {
                    ExerciseDetail detail = exerciseDetail(userId, e.exerciseId(), null, null, null);
                    int weeks = detail.report().stallWeeks();
                    if (weeks >= stallWeeks) {
                        ReportApi.BestSet best = detail.report().bestSets().isEmpty()
                                ? null
                                : detail.report().bestSets().getFirst();
                        stalls.add(new ReportApi.Stall(
                                e.exerciseId(),
                                e.name(),
                                weeks,
                                best,
                                detail.latest(),
                                stallTarget(best, detail.latest(), detail.maxReps())));
                    }
                }
            }
        }
        // The longest first: they need attention most.
        stalls.sort(Comparator.comparingInt(ReportApi.Stall::weeks).reversed());
        String previousName = grid.previousBlockId() == null
                ? null
                : blocks.all(userId).stream()
                        .filter(b -> Objects.equals(b.getId(), grid.previousBlockId()))
                        .map(Block::getName)
                        .findFirst()
                        .orElse(null);
        return new ReportApi.SessionReport(
                grid.blockId(),
                grid.name(),
                series,
                grid.blockVolume(),
                grid.previousBlockId(),
                previousName,
                grid.previousBlockVolume(),
                grid.blockPercentChange(),
                grid.sessionsDone(),
                grid.sessionsPlanned(),
                stallWeeks,
                stalls);
    }

    // --- Helpers ---

    private static BigDecimal volume(Map<UUID, List<SetEntry>> byExercise) {
        return TrainingMaths.kg(TrainingMaths.volume(byExercise.values().stream()
                .flatMap(List::stream)
                .map(SetEntry::figures)
                .toList()));
    }

    private static BigDecimal volume(List<SetEntry> of) {
        return TrainingMaths.kg(
                TrainingMaths.volume(of.stream().map(SetEntry::figures).toList()));
    }

    private static List<ReportApi.HistorySet> historySets(List<SetEntry> of) {
        return of.stream()
                .map(s -> new ReportApi.HistorySet(
                        s.getId(),
                        s.getWorkoutExerciseId(),
                        s.getSetNo(),
                        s.getKind(),
                        s.loadEnteredOrNull(),
                        s.loadCountedOrNull(),
                        s.repsOrNull(),
                        s.getDurationSeconds(),
                        s.getDistanceMeters(),
                        s.getCount(),
                        s.getValue(),
                        s.getRpe(),
                        s.enteredAmountOrNull(),
                        s.getEnteredUnit(),
                        s.getVersion()))
                .toList();
    }

    private static List<ReportApi.GridSet> gridSets(List<SetEntry> of) {
        // The block grid covers sets of weight and reps (FR-TRN-40).
        return of.stream()
                .filter(SetEntry::isWeightAndReps)
                .map(s -> new ReportApi.GridSet(
                        s.getLoadEntered(), s.getReps(), s.getKind(), s.enteredAmountOrNull(), s.getEnteredUnit()))
                .toList();
    }

    private static BigDecimal add(BigDecimal a, BigDecimal b) {
        return a == null ? b : a.add(b);
    }

    private static BigDecimal max(BigDecimal a, BigDecimal b) {
        if (a == null) {
            return b;
        }
        return b == null || a.compareTo(b) >= 0 ? a : b;
    }
}
