package app.relentless.training;

import static app.relentless.training.TrainingProblems.notFound;
import static app.relentless.training.TrainingProblems.problem;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.user.WeightUnit;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Blocks and their session templates: the block builder (FR-TRN-04 to FR-TRN-06).
 *
 * <p>One block is active at a time. A new block becomes active when there is none; otherwise it is
 * planned, and activating it completes the current one. Ending a block early completes it too
 * (FR-TRN-21).
 */
@Service
public class BlockService {

    static final int MAX_BLOCKS = 100;

    /** The most sets of an exercise of weight and reps in a session (D19). */
    static final int MAX_WEIGHT_SETS = 6;

    private final BlockRepository blocks;
    private final SessionEnergy energy;
    private final ExerciseService exercises;
    private final SplitTemplates templates;
    private final UserCalendar calendar;
    private final RowLevelSecurity rowLevelSecurity;
    private final ConsentService consents;
    private final Clock clock;
    private final GymUnits gymUnits;

    BlockService(
            BlockRepository blocks,
            ExerciseService exercises,
            SplitTemplates templates,
            UserCalendar calendar,
            RowLevelSecurity rowLevelSecurity,
            ConsentService consents,
            Clock clock,
            SessionEnergy energy,
            GymUnits gymUnits) {
        this.gymUnits = gymUnits;
        this.energy = energy;
        this.blocks = blocks;
        this.exercises = exercises;
        this.templates = templates;
        this.calendar = calendar;
        this.rowLevelSecurity = rowLevelSecurity;
        this.consents = consents;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BlockApi.BlocksResponse list(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        // The running block, then planned ones, then finished ones by when they started: blocks
        // loaded from past training (FR-TRN-26) are made after the ones they came before.
        List<Block> all = blocks.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .sorted(Comparator.comparingInt((Block b) -> switch (b.getStatus()) {
                            case ACTIVE -> 0;
                            case PLANNED -> 1;
                            case COMPLETED -> 2;
                        })
                        .thenComparing(Block::getStartDate, Comparator.nullsFirst(Comparator.reverseOrder())))
                .toList();
        Map<UUID, Exercise> library = library(userId, all);
        return new BlockApi.BlocksResponse(
                all.stream().map(b -> toApi(b, library)).toList());
    }

    @Transactional(readOnly = true)
    public BlockApi.BlockItem get(UUID userId, UUID blockId) {
        rowLevelSecurity.bindUser(userId);
        Block block = load(userId, blockId);
        return toApi(block, library(userId, List.of(block)));
    }

    @Transactional
    public BlockApi.BlockItem create(UUID userId, BlockApi.SaveBlockRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        requireRoom(userId);
        UUID copiedFrom = request.copiedFromBlockId() == null
                ? null
                : load(userId, request.copiedFromBlockId()).getId();
        Optional<Block> running = blocks.findByUserIdAndStatus(userId, BlockStatus.ACTIVE);
        Block block = new Block(UUID.randomUUID(), userId, BlockStatus.PLANNED, copiedFrom);
        apply(userId, block, request);
        if (running.isEmpty() || Boolean.TRUE.equals(request.activate())) {
            running.ifPresent(current -> {
                current.complete(clock.instant());
                blocks.saveAndFlush(current);
            });
            block.activate(today(userId));
        }
        blocks.saveAndFlush(block);
        return toApi(block, library(userId, List.of(block)));
    }

    @Transactional
    public BlockApi.BlockItem update(UUID userId, UUID blockId, BlockApi.SaveBlockRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        Block block = load(userId, blockId);
        apply(userId, block, request);
        blocks.saveAndFlush(block);
        return toApi(block, library(userId, List.of(block)));
    }

    /** A copy of a block, planned, ready to start next (FR-TRN-06). */
    @Transactional
    public BlockApi.BlockItem copy(UUID userId, UUID blockId, BlockApi.CopyBlockRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        requireRoom(userId);
        Block source = load(userId, blockId);
        Block copy = new Block(UUID.randomUUID(), userId, BlockStatus.PLANNED, source.getId());
        copy.setName(
                request == null || request.name() == null || request.name().isBlank()
                        ? source.getName()
                        : request.name().strip());
        copy.setWeeks(source.getWeeks());
        copy.setStartDate(request == null ? null : request.startDate());
        for (SessionTemplate s : source.getSessions()) {
            SessionTemplate session = new SessionTemplate(UUID.randomUUID(), userId);
            session.set(s.getOrd(), s.getName());
            session.setSessionTypeId(s.getSessionTypeId());
            session.clinician(s.clinicianPlan());
            for (TemplateExercise e : s.getExercises()) {
                TemplateExercise item = new TemplateExercise(UUID.randomUUID(), userId);
                item.set(
                        e.getOrd(),
                        e.getExerciseId(),
                        e.getSets(),
                        e.getRepMin(),
                        e.getRepMax(),
                        e.getRestSeconds(),
                        e.getStartLoad(),
                        e.isSupersetWithNext(),
                        e.getNotes());
                item.target(e.getDurationSeconds(), e.getDistanceMeters(), e.getCount());
                item.setRestAfter(e.isRestAfter());
                session.getExercises().add(item);
            }
            copy.getSessions().add(session);
        }
        if (blocks.findByUserIdAndStatus(userId, BlockStatus.ACTIVE).isEmpty()) {
            copy.activate(today(userId));
        }
        blocks.saveAndFlush(copy);
        return toApi(copy, library(userId, List.of(copy)));
    }

    // --- Starting from a standard split (FR-TRN-23) ---

    /** The standard splits, with the exercises each session starts with. */
    public BlockApi.SplitTemplatesResponse templates() {
        return new BlockApi.SplitTemplatesResponse(templates.all().stream()
                .map(t -> new BlockApi.SplitTemplateItem(
                        t.key(),
                        t.name(),
                        t.description(),
                        t.weeks(),
                        t.sessions().stream()
                                .map(s -> new BlockApi.SplitTemplateSession(
                                        s.name(),
                                        s.exercises().stream()
                                                .map(i -> exercises.catalogName(i.exercise()))
                                                .toList()))
                                .toList()))
                .toList());
    }

    /**
     * A block filled in from a split, named after it, for the builder to edit. The split's exercises
     * come from your library: ones you already have, by name or alias, are used as they are, and the
     * rest are added from the starter library. The block itself isn't saved.
     */
    @Transactional
    public BlockApi.BlockDraft draft(UUID userId, String templateKey) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        SplitTemplates.Template template = templates.find(templateKey).orElseThrow(() -> notFound("split"));
        Map<String, Exercise> library = exercises.adopt(
                userId,
                template.sessions().stream()
                        .flatMap(s -> s.exercises().stream())
                        .map(SplitTemplates.Item::exercise)
                        .toList(),
                exercises.lookup());
        WeightUnit gymDefault = gymUnits.gymDefault(userId);
        return new BlockApi.BlockDraft(
                template.name(),
                template.weeks(),
                template.sessions().stream()
                        .map(s -> new BlockApi.BlockDraftSession(
                                s.name(),
                                s.exercises().stream()
                                        .map(i -> {
                                            Exercise e = library.get(i.exercise());
                                            return new BlockApi.BlockDraftExercise(
                                                    e.getId(),
                                                    e.getName(),
                                                    e.getWeightRule(),
                                                    e.stepIn(e.unit(gymDefault)),
                                                    e.getDefaultRestSeconds(),
                                                    i.sets(),
                                                    i.repMin(),
                                                    i.repMax(),
                                                    i.restSeconds(),
                                                    e.unit(gymDefault));
                                        })
                                        .toList()))
                        .toList());
    }

    /** Starts a block; the one running is completed. */
    @Transactional
    public BlockApi.BlockItem activate(UUID userId, UUID blockId) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        Block block = load(userId, blockId);
        if (block.getStatus() != BlockStatus.ACTIVE) {
            blocks.findByUserIdAndStatus(userId, BlockStatus.ACTIVE).ifPresent(current -> {
                current.complete(clock.instant());
                blocks.saveAndFlush(current);
            });
            block.activate(today(userId));
            blocks.saveAndFlush(block);
        }
        return toApi(block, library(userId, List.of(block)));
    }

    /** Ends a block, early or on time (FR-TRN-21). */
    @Transactional
    public BlockApi.BlockItem end(UUID userId, UUID blockId) {
        rowLevelSecurity.bindUser(userId);
        Block block = load(userId, blockId);
        if (block.getStatus() != BlockStatus.COMPLETED) {
            block.complete(clock.instant());
            blocks.saveAndFlush(block);
        }
        return toApi(block, library(userId, List.of(block)));
    }

    // --- For the rest of training; the caller's transaction is bound to the user. ---

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Optional<Block> active(UUID userId) {
        return blocks.findByUserIdAndStatus(userId, BlockStatus.ACTIVE);
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Optional<SessionTemplate> template(UUID userId, UUID templateId) {
        return blocks.template(templateId, userId);
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    List<Block> all(UUID userId) {
        return blocks.findByUserIdOrderByCreatedAtDesc(userId);
    }

    Block load(UUID userId, UUID blockId) {
        return blocks.findByIdAndUserId(blockId, userId).orElseThrow(() -> notFound("block"));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void complete(Block block) {
        block.complete(clock.instant());
        blocks.saveAndFlush(block);
    }

    LocalDate today(UUID userId) {
        return calendar.today(userId);
    }

    private void apply(UUID userId, Block block, BlockApi.SaveBlockRequest request) {
        Set<UUID> wanted = request.sessions().stream()
                .flatMap(s -> s.exercises() == null ? java.util.stream.Stream.empty() : s.exercises().stream())
                .map(BlockApi.TemplateExerciseInput::exerciseId)
                .collect(Collectors.toSet());
        Map<UUID, Exercise> library = exercises.byId(userId, wanted);
        WeightUnit gymDefault = gymUnits.gymDefault(userId);
        if (!library.keySet().containsAll(wanted)) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "No such exercise");
        }
        block.setName(request.name().strip());
        block.setWeeks(request.weeks());
        if (request.startDate() != null || block.getStatus() == BlockStatus.PLANNED) {
            block.setStartDate(request.startDate());
        }

        Map<UUID, SessionTemplate> existingSessions =
                block.getSessions().stream().collect(Collectors.toMap(SessionTemplate::getId, Function.identity()));
        Map<UUID, TemplateExercise> existingItems = block.getSessions().stream()
                .flatMap(s -> s.getExercises().stream())
                .collect(Collectors.toMap(TemplateExercise::getId, Function.identity()));
        Set<UUID> used = new HashSet<>();
        List<SessionTemplate> sessions = new java.util.ArrayList<>();
        int ord = 0;
        for (BlockApi.SessionInput input : request.sessions()) {
            SessionTemplate session =
                    input.id() != null && existingSessions.containsKey(input.id()) && used.add(input.id())
                            ? existingSessions.get(input.id())
                            : new SessionTemplate(UUID.randomUUID(), userId);
            session.set(ord++, input.name().strip());
            if (input.sessionTypeId() != null || session.getSessionTypeId() == null) {
                session.setSessionTypeId(energy.typeFor(userId, input.sessionTypeId(), null));
            }
            // Only you change a clinician's plan, here in the builder (FR-TRN-43).
            session.clinician(input.clinicianPlan());
            List<TemplateExercise> items = new java.util.ArrayList<>();
            int itemOrd = 0;
            for (BlockApi.TemplateExerciseInput e :
                    input.exercises() == null ? List.<BlockApi.TemplateExerciseInput>of() : input.exercises()) {
                if (e.repMin() > e.repMax()) {
                    throw problem(
                            HttpStatus.UNPROCESSABLE_CONTENT, "A rep range runs from the lower number to the higher.");
                }
                if (e.sets() > MAX_WEIGHT_SETS && library.get(e.exerciseId()).isWeightAndReps()) {
                    throw problem(
                            HttpStatus.UNPROCESSABLE_CONTENT,
                            "An exercise of weight and reps has 1 to " + MAX_WEIGHT_SETS + " sets.");
                }
                TemplateExercise item = e.id() != null && existingItems.containsKey(e.id()) && used.add(e.id())
                        ? existingItems.get(e.id())
                        : new TemplateExercise(UUID.randomUUID(), userId);
                item.set(
                        itemOrd++,
                        e.exerciseId(),
                        e.sets(),
                        e.repMin(),
                        e.repMax(),
                        e.restSeconds(),
                        // The builder's start load is in the exercise's unit (FR-TRN-49).
                        library.get(e.exerciseId()).unit(gymDefault).toKg(e.startLoad()),
                        Boolean.TRUE.equals(e.supersetWithNext()),
                        e.notes() == null ? "" : e.notes().strip());
                item.target(e.targetSeconds(), e.targetMeters(), e.targetCount());
                item.setRestAfter(!Boolean.FALSE.equals(e.restAfter()));
                items.add(item);
            }
            session.getExercises().clear();
            session.getExercises().addAll(items);
            sessions.add(session);
        }
        block.getSessions().clear();
        block.getSessions().addAll(sessions);
    }

    private Map<UUID, Exercise> library(UUID userId, List<Block> of) {
        Set<UUID> ids = of.stream()
                .flatMap(b -> b.getSessions().stream())
                .flatMap(s -> s.getExercises().stream())
                .map(TemplateExercise::getExerciseId)
                .collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : exercises.byId(userId, ids);
    }

    BlockApi.BlockItem toApi(Block block, Map<UUID, Exercise> library) {
        WeightUnit gymDefault = gymUnits.gymDefault(block.getUserId());
        return new BlockApi.BlockItem(
                block.getId(),
                block.getName(),
                block.getWeeks(),
                block.getStartDate(),
                block.getStatus(),
                block.getCopiedFromBlockId(),
                block.getEndedAt(),
                block.getSessions().stream()
                        .map(s -> new BlockApi.SessionItem(
                                s.getId(),
                                s.getOrd(),
                                s.getName(),
                                s.getSessionTypeId(),
                                s.getExercises().stream()
                                        .map(e -> item(e, library.get(e.getExerciseId()), gymDefault))
                                        .toList(),
                                s.clinicianPlan()))
                        .toList());
    }

    private static BlockApi.TemplateExerciseItem item(TemplateExercise e, Exercise exercise, WeightUnit gymDefault) {
        int rest = e.getRestSeconds() != null ? e.getRestSeconds() : exercise.getDefaultRestSeconds();
        WeightUnit unit = exercise.unit(gymDefault);
        return new BlockApi.TemplateExerciseItem(
                e.getId(),
                e.getOrd(),
                e.getExerciseId(),
                exercise.getName(),
                exercise.getWeightRule(),
                exercise.stepIn(unit),
                e.getSets(),
                e.getRepMin(),
                e.getRepMax(),
                rest,
                e.getRestSeconds() == null,
                unit.fromKg(e.getStartLoad(), 2),
                e.isSupersetWithNext(),
                e.getNotes(),
                e.getDurationSeconds(),
                e.getDistanceMeters(),
                e.getCount(),
                unit,
                e.isRestAfter());
    }

    private void requireRoom(UUID userId) {
        if (blocks.countByUserId(userId) >= MAX_BLOCKS) {
            throw problem(HttpStatus.CONFLICT, "You can keep at most " + MAX_BLOCKS + " blocks.");
        }
    }

    private void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw problem(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }
}
