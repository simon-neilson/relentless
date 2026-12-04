package app.relentless.training;

import static app.relentless.training.TrainingProblems.notFound;
import static app.relentless.training.TrainingProblems.problem;

import app.relentless.ai.AiSettingsService;
import app.relentless.ai.ContextSource;
import app.relentless.ai.TaskSettings;
import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.settings.SettingsService;
import app.relentless.training.BlockInterviewApi.BlockInterviewAnswer;
import app.relentless.training.BlockInterviewApi.BlockInterviewAnswerRequest;
import app.relentless.training.BlockInterviewApi.BlockInterviewDraft;
import app.relentless.training.BlockInterviewApi.BlockInterviewExercise;
import app.relentless.training.BlockInterviewApi.BlockInterviewGroupSets;
import app.relentless.training.BlockInterviewApi.BlockInterviewItem;
import app.relentless.training.BlockInterviewApi.BlockInterviewOption;
import app.relentless.training.BlockInterviewApi.BlockInterviewSession;
import app.relentless.training.BlockInterviewApi.BlockInterviewView;
import app.relentless.training.BlockInterviewState.Answer;
import app.relentless.training.BlockInterviewState.Draft;
import app.relentless.training.BlockInterviewState.DraftExercise;
import app.relentless.training.BlockInterviewState.DraftSession;
import app.relentless.training.BlockInterviewState.Item;
import app.relentless.training.BlockInterviewState.ItemKind;
import app.relentless.training.BlockInterviewState.Ref;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The block interview (FR-TRN-31 to FR-TRN-38): the coach states what it will go with, asks a few
 * questions, and drafts a block to review, refine and open in the builder. Nothing is saved as a
 * block here: {@link #use} hands back a {@link BlockApi.BlockDraft}, exactly like a split.
 *
 * <p>Claude is called outside any transaction; the state is read before and written after, with
 * the row's version guarding against a second tap that landed in between.
 */
@Service
public class BlockInterviewService {

    static final String STATE_FIELD = "block_interview.state";
    /** A session may run this much over the length chosen before it goes back to be trimmed. */
    static final double LENGTH_SLACK = 1.10;

    private final BlockInterviewRepository interviews;
    private final BlockInterviewBrief briefs;
    private final BlockInterviewAgent agent;
    private final BlockDefaults defaults;
    private final ExerciseService exercises;
    private final ExerciseRepository exerciseRows;
    private final ContextSource context;
    private final AiSettingsService aiSettings;
    private final SettingsService settings;
    private final UserCalendar calendar;
    private final ConsentService consents;
    private final FieldCipher cipher;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;
    private final GymUnits gymUnits;

    BlockInterviewService(
            BlockInterviewRepository interviews,
            BlockInterviewBrief briefs,
            BlockInterviewAgent agent,
            BlockDefaults defaults,
            ExerciseService exercises,
            ExerciseRepository exerciseRows,
            ContextSource context,
            AiSettingsService aiSettings,
            SettingsService settings,
            UserCalendar calendar,
            ConsentService consents,
            FieldCipher cipher,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json,
            GymUnits gymUnits) {
        this.gymUnits = gymUnits;
        this.interviews = interviews;
        this.briefs = briefs;
        this.agent = agent;
        this.defaults = defaults;
        this.exercises = exercises;
        this.exerciseRows = exerciseRows;
        this.context = context;
        this.aiSettings = aiSettings;
        this.settings = settings;
        this.calendar = calendar;
        this.consents = consents;
        this.cipher = cipher;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
    }

    // --- Starting and reading ---

    /**
     * Starts an interview: the brief is gathered, then the coach states its choices and questions.
     * Any interview still open is set aside, since one is open at a time.
     */
    public BlockInterviewView start(UUID userId, UUID fromBlockId) {
        record Begun(String reference, BlockInterviewBrief.Built built, int maxQuestions) {}
        Begun begun = inTransaction(userId, () -> {
            requireHealthDataConsent(userId);
            BlockInterviewBrief.Built built = briefs.build(userId, fromBlockId);
            TaskSettings task = aiSettings.settings(userId, BlockInterviewAgent.PLAN_TASK);
            String reference = contextText(userId, task) + "<brief>\n" + built.text() + "</brief>";
            return new Begun(
                    reference,
                    built,
                    settings.value(userId, "training.blockInterview.maxQuestions")
                            .intValue());
        });
        BlockApi.BlockItem base = begun.built().base();
        BlockInterviewAgent.Plan plan =
                agent.plan(userId, begun.reference(), base == null ? null : base.name(), begun.maxQuestions());
        if (plan.assumptions().isEmpty() && plan.questions().isEmpty()) {
            throw problem(HttpStatus.SERVICE_UNAVAILABLE, "The coach couldn't get started. Try again in a minute.");
        }
        List<Item> items = new ArrayList<>(plan.assumptions());
        items.addAll(plan.questions());
        BlockInterviewState state = new BlockInterviewState(
                base == null ? null : base.id(),
                base == null ? null : base.name(),
                begun.reference(),
                begun.built().refs(),
                begun.built().facts(),
                items,
                List.of());
        return inTransaction(userId, () -> {
            for (BlockInterview open :
                    interviews.findByUserIdAndStatusOrderByUpdatedAtDesc(userId, BlockInterview.Status.OPEN)) {
                open.setStatus(BlockInterview.Status.DISCARDED);
                interviews.save(open);
            }
            BlockInterview interview = new BlockInterview(UUID.randomUUID(), userId);
            store(interview, state);
            interviews.saveAndFlush(interview);
            return view(interview, state);
        });
    }

    /** The interview still open, to carry on with; null when there's none. */
    @Transactional(readOnly = true)
    public BlockInterviewApi.CurrentBlockInterviewResponse current(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return new BlockInterviewApi.CurrentBlockInterviewResponse(
                interviews.findByUserIdAndStatusOrderByUpdatedAtDesc(userId, BlockInterview.Status.OPEN).stream()
                        .findFirst()
                        .map(i -> view(i, read(i)))
                        .orElse(null));
    }

    @Transactional(readOnly = true)
    public BlockInterviewView get(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        BlockInterview interview = load(userId, id);
        return view(interview, read(interview));
    }

    // --- Answers ---

    /** Changes one of the coach's choices, or answers a question (FR-TRN-33). */
    @Transactional
    public BlockInterviewView answer(UUID userId, UUID id, BlockInterviewAnswerRequest request) {
        rowLevelSecurity.bindUser(userId);
        BlockInterview interview = loadOpen(userId, id);
        BlockInterviewState state = read(interview);
        int at = -1;
        for (int i = 0; i < state.items().size(); i++) {
            if (state.items().get(i).id().equals(request.itemId())) {
                at = i;
            }
        }
        if (at < 0) {
            throw notFound("question");
        }
        Item item = state.items().get(at);
        state.items().set(at, item.withAnswer(validAnswer(item, request)));
        store(interview, state);
        interviews.saveAndFlush(interview);
        return view(interview, state);
    }

    static Answer validAnswer(Item item, BlockInterviewAnswerRequest request) {
        String text = request.text() == null ? null : request.text().strip();
        if (text != null && text.isEmpty()) {
            text = null;
        }
        switch (item.type()) {
            case "single_choice", "multiple_choice" -> {
                List<String> picked = request.choices() == null ? List.of() : request.choices();
                for (String value : picked) {
                    if (item.options().stream().noneMatch(o -> o.value().equals(value))) {
                        throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "That isn't one of the options.");
                    }
                }
                if (item.type().equals("single_choice") && picked.size() > 1) {
                    throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "Pick one.");
                }
                if (picked.isEmpty() && text == null && item.type().equals("single_choice")) {
                    throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "Pick one, or tell the coach.");
                }
                return new Answer(text, List.copyOf(picked), null, null);
            }
            case "number" -> {
                if (request.number() == null) {
                    throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "Give a number.");
                }
                double n = request.number().doubleValue();
                if ((item.min() != null && n < item.min()) || (item.max() != null && n > item.max())) {
                    throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "That's out of range.");
                }
                return new Answer(null, List.of(), n, null);
            }
            case "yes_no" -> {
                if (request.yes() == null) {
                    throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "Answer yes or no.");
                }
                return new Answer(null, List.of(), null, request.yes());
            }
            default -> {
                return new Answer(text == null ? "" : text, List.of(), null, null);
            }
        }
    }

    // --- Drafts ---

    /**
     * Drafts the block from the choices and answers, with defaults for anything not answered: Next
     * on the last question, Build it now, and Start over all end here (FR-TRN-33, FR-TRN-35).
     */
    public BlockInterviewView draft(UUID userId, UUID id) {
        return newVersion(userId, id, null);
    }

    /** Changes the latest draft as the person asks (FR-TRN-36). */
    public BlockInterviewView refine(UUID userId, UUID id, String request) {
        return newVersion(userId, id, request.strip());
    }

    private BlockInterviewView newVersion(UUID userId, UUID id, String request) {
        record Loaded(int version, BlockInterviewState state, List<String> purposes) {}
        Loaded loaded = inTransaction(userId, () -> {
            requireHealthDataConsent(userId);
            BlockInterview interview = loadOpen(userId, id);
            BlockInterviewState state = read(interview);
            if (request != null && state.drafts().isEmpty()) {
                throw problem(HttpStatus.CONFLICT, "There's no block to change yet.");
            }
            return new Loaded(
                    interview.getVersion(),
                    state,
                    defaults.purposes().stream().map(BlockDefaults.Purpose::key).toList());
        });
        BlockInterviewState state = loaded.state();
        Draft current = request == null ? null : state.drafts().getLast();
        String answers = answers(state);
        String currentText = current == null ? null : describe(current, state);
        List<String> earlier = state.drafts().stream()
                .map(Draft::request)
                .filter(Objects::nonNull)
                .toList();
        int version = state.drafts().isEmpty() ? 1 : state.drafts().getLast().version() + 1;

        Draft draft = null;
        List<String> problems = List.of();
        boolean trimmed = false;
        for (int attempt = 0; attempt < 3; attempt++) {
            JsonNode answer = agent.draft(
                    userId, state.brief(), loaded.purposes(), answers, currentText, earlier, request, problems);
            Draft tried = BlockInterviewAgent.read(answer, version, request);
            problems = problems(tried, state);
            if (!problems.isEmpty()) {
                if (draft != null) {
                    // A trim that didn't check out: the block before it stands.
                    break;
                }
                if (attempt >= 1) {
                    throw problem(
                            HttpStatus.UNPROCESSABLE_CONTENT,
                            "The coach's block didn't check out: " + problems.getFirst() + " Try Start over.");
                }
                continue;
            }
            draft = tried;
            List<String> tooLong = trimmed ? List.of() : tooLong(tried, state);
            if (tooLong.isEmpty()) {
                break;
            }
            // One more go to trim, and whatever comes back is used if it checks out.
            trimmed = true;
            problems = tooLong;
        }
        if (draft == null) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "The coach's block didn't check out. Try Start over.");
        }
        Draft accepted = draft;
        return inTransaction(userId, () -> {
            BlockInterview interview = loadOpen(userId, id);
            if (interview.getVersion() != loaded.version()) {
                throw problem(HttpStatus.CONFLICT, "The interview changed meanwhile. Try again.");
            }
            BlockInterviewState now = read(interview);
            now.drafts().add(accepted);
            store(interview, now);
            interviews.saveAndFlush(interview);
            return view(interview, now);
        });
    }

    /** Goes back to the version before the latest (FR-TRN-36). */
    @Transactional
    public BlockInterviewView undo(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        BlockInterview interview = loadOpen(userId, id);
        BlockInterviewState state = read(interview);
        if (state.drafts().size() < 2) {
            throw problem(HttpStatus.CONFLICT, "There's no earlier version.");
        }
        state.drafts().removeLast();
        store(interview, state);
        interviews.saveAndFlush(interview);
        return view(interview, state);
    }

    /**
     * The latest draft as a block for the builder, unsaved (FR-TRN-35). Starter exercises in it join
     * the library now, as they do for a split. The interview is done.
     */
    /**
     * Puts the clinician's sessions of the block this builds on into [sessions] exactly as they are,
     * in place of any the coach drafted under the same name (FR-TRN-43). Only the person changes
     * them, in the builder.
     */
    private void keepClinicianSessions(UUID userId, UUID fromBlockId, List<BlockApi.BlockDraftSession> sessions) {
        for (BlockApi.SessionItem kept : briefs.clinicianSessions(userId, fromBlockId)) {
            sessions.removeIf(s -> s.name().strip().equalsIgnoreCase(kept.name().strip()));
            sessions.add(new BlockApi.BlockDraftSession(
                    kept.name(),
                    kept.exercises().stream()
                            .map(e -> new BlockApi.BlockDraftExercise(
                                    e.exerciseId(),
                                    e.exerciseName(),
                                    e.weightRule(),
                                    e.weightStep(),
                                    e.restSeconds(),
                                    e.sets(),
                                    e.repMin(),
                                    e.repMax(),
                                    e.restIsDefault() ? null : e.restSeconds(),
                                    e.startLoad(),
                                    e.notes(),
                                    e.targetSeconds(),
                                    e.targetMeters(),
                                    e.targetCount(),
                                    e.weightUnit()))
                            .toList(),
                    kept.sessionTypeId(),
                    kept.clinicianPlan()));
        }
    }

    @Transactional
    public BlockApi.BlockDraft use(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        BlockInterview interview = loadOpen(userId, id);
        BlockInterviewState state = read(interview);
        if (state.drafts().isEmpty()) {
            throw problem(HttpStatus.CONFLICT, "There's no block to use yet.");
        }
        Draft draft = state.drafts().getLast();
        Map<String, Ref> refs = refs(state);
        List<String> starterKeys = draft.sessions().stream()
                .flatMap(s -> s.exercises().stream())
                .map(e -> refs.get(e.ref()))
                .filter(r -> r != null && r.exerciseId() == null)
                .map(Ref::catalogKey)
                .distinct()
                .toList();
        Map<String, Exercise> adopted =
                starterKeys.isEmpty() ? Map.of() : exercises.adopt(userId, starterKeys, exercises.lookup());
        List<UUID> ownIds = refs.values().stream()
                .map(Ref::exerciseId)
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, Exercise> own = exerciseRows.findByUserIdAndIdIn(userId, ownIds).stream()
                .filter(e -> e.getArchivedAt() == null)
                .collect(Collectors.toMap(Exercise::getId, Function.identity()));
        List<BlockApi.BlockDraftSession> sessions = new ArrayList<>();
        for (DraftSession s : draft.sessions()) {
            List<BlockApi.BlockDraftExercise> list = new ArrayList<>();
            for (DraftExercise e : s.exercises()) {
                Ref ref = refs.get(e.ref());
                Exercise exercise = ref == null
                        ? null
                        : ref.exerciseId() != null ? own.get(ref.exerciseId()) : adopted.get(ref.catalogKey());
                if (exercise == null) {
                    continue;
                }
                Resolved rx = resolve(draft.purpose(), e, ref);
                list.add(new BlockApi.BlockDraftExercise(
                        exercise.getId(),
                        exercise.getName(),
                        exercise.getWeightRule(),
                        exercise.stepIn(gymUnits.of(userId, exercise)),
                        exercise.getDefaultRestSeconds(),
                        rx.sets(),
                        rx.repMin(),
                        rx.repMax(),
                        rx.restFromRole() ? rx.restSeconds() : null,
                        gymUnits.of(userId, exercise)));
            }
            sessions.add(new BlockApi.BlockDraftSession(s.name(), list));
        }
        keepClinicianSessions(userId, state.fromBlockId(), sessions);
        interview.setStatus(BlockInterview.Status.USED);
        interviews.saveAndFlush(interview);
        return new BlockApi.BlockDraft(draft.name(), draft.weeks(), sessions);
    }

    @Transactional
    public void discard(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        BlockInterview interview = load(userId, id);
        if (interview.getStatus() == BlockInterview.Status.OPEN) {
            interview.setStatus(BlockInterview.Status.DISCARDED);
            interviews.saveAndFlush(interview);
        }
    }

    /** Every block interview with its state in the clear, for the data export (FR-DATA-01). */
    List<ExportedBlockInterview> export(UUID userId) {
        return interviews.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .map(i -> {
                    BlockInterviewState s = read(i);
                    return new ExportedBlockInterview(
                            i.getId(), i.getStatus(), s.items(), s.drafts(), i.getCreatedAt());
                })
                .toList();
    }

    record ExportedBlockInterview(
            UUID id, BlockInterview.Status status, List<Item> items, List<Draft> drafts, java.time.Instant startedAt) {}

    // --- Checks (FR-TRN-38) ---

    /** What's wrong with a draft, in words the coach can act on; empty when it checks out. */
    List<String> problems(Draft draft, BlockInterviewState state) {
        List<String> out = new ArrayList<>();
        Map<String, Ref> refs = refs(state);
        if (!defaults.isPurpose(draft.purpose())) {
            out.add("The purpose must be one of the purposes listed.");
        }
        if (draft.name().isBlank()) {
            out.add("The block needs a name.");
        }
        if (draft.weeks() < 1 || draft.weeks() > 12) {
            out.add("A block runs 1 to 12 weeks.");
        }
        if (draft.sessions().isEmpty() || draft.sessions().size() > 7) {
            out.add("A block has 1 to 7 sessions.");
        }
        for (DraftSession s : draft.sessions()) {
            String name = s.name().isBlank() ? "A session" : s.name();
            if (s.name().isBlank()) {
                out.add("Every session needs a name.");
            }
            if (s.exercises().isEmpty() || s.exercises().size() > 30) {
                out.add(name + " needs 1 to 30 exercises.");
            }
            for (DraftExercise e : s.exercises()) {
                if (!refs.containsKey(e.ref())) {
                    out.add(name + " uses \"" + BlockInterviewAgent.clip(e.ref(), 40)
                            + "\", which isn't a ref from your_exercises or starter_exercises.");
                    continue;
                }
                try {
                    BlockDefaults.Role.of(e.role());
                } catch (IllegalArgumentException ex) {
                    out.add(name + " gives an exercise an unknown role.");
                    continue;
                }
                if (e.sets() != 0 && (e.sets() < 1 || e.sets() > 6)) {
                    out.add(name + ": sets are 1 to 6, or 0 for the role's.");
                }
                boolean reps = e.repMin() != 0 || e.repMax() != 0;
                if (reps && (e.repMin() < 1 || e.repMax() < e.repMin() || e.repMax() > 100)) {
                    out.add(name + ": reps are 1 to 100 with the low end first, or both 0 for the role's.");
                }
                if (e.restSeconds() != -1 && (e.restSeconds() < 0 || e.restSeconds() > 900)) {
                    out.add(name + ": rest is 0 to 900 seconds, or -1 for the role's.");
                }
            }
        }
        return out.stream().distinct().toList();
    }

    /** Sessions running more than 10% over the length chosen, as a request to trim them. */
    List<String> tooLong(Draft draft, BlockInterviewState state) {
        Integer chosen = chosenMinutes(state);
        if (chosen == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (DraftSession s : draft.sessions()) {
            int minutes = minutes(draft.purpose(), s, state);
            if (minutes > chosen * LENGTH_SLACK) {
                out.add(s.name() + " takes about " + minutes + " min, over the " + chosen
                        + " min chosen. Trim it to fit, keeping the main lifts.");
            }
        }
        return out;
    }

    // --- Working out (P2) ---

    record Resolved(int sets, int repMin, int repMax, int restSeconds, boolean restFromRole) {}

    /** An exercise's sets, reps and rest: the coach's numbers where it gave them, else its role's. */
    Resolved resolve(String purpose, DraftExercise e, Ref ref) {
        BlockDefaults.Prescription rx = defaults.prescribe(purpose, BlockDefaults.Role.of(e.role()));
        int sets = e.sets() > 0 ? e.sets() : rx.sets();
        boolean reps = e.repMin() > 0 && e.repMax() >= e.repMin();
        int rest;
        boolean fromRole = true;
        if (e.restSeconds() >= 0) {
            rest = e.restSeconds();
        } else if (rx.restSeconds() != null) {
            rest = rx.restSeconds();
        } else {
            rest = ref.defaultRestSeconds();
            fromRole = false;
        }
        return new Resolved(sets, reps ? e.repMin() : rx.repMin(), reps ? e.repMax() : rx.repMax(), rest, fromRole);
    }

    /** A session's length: every set takes a set's time plus its rest (FR-TRN-34). */
    int minutes(String purpose, DraftSession session, BlockInterviewState state) {
        Map<String, Ref> refs = refs(state);
        int seconds = 0;
        for (DraftExercise e : session.exercises()) {
            Ref ref = refs.get(e.ref());
            if (ref == null) {
                continue;
            }
            Resolved rx = resolve(purpose, e, ref);
            seconds += rx.sets() * (state.facts().setSeconds() + rx.restSeconds());
        }
        return (int) Math.round(seconds / 60.0);
    }

    /** Weekly sets by muscle group: every session once a week, secondary muscles at their weight. */
    List<BlockInterviewGroupSets> groups(Draft draft, BlockInterviewState state) {
        Map<String, Ref> refs = refs(state);
        Map<String, Double> sets = new LinkedHashMap<>();
        for (DraftSession s : draft.sessions()) {
            for (DraftExercise e : s.exercises()) {
                Ref ref = refs.get(e.ref());
                if (ref == null) {
                    continue;
                }
                int n = resolve(draft.purpose(), e, ref).sets();
                ref.groups().forEach((group, share) -> sets.merge(group, n * share, Double::sum));
            }
        }
        List<BlockInterviewGroupSets> out = new ArrayList<>();
        Map<String, String> names = state.facts().groupNames();
        Map<String, Double> last = state.facts().groupSets();
        for (Map.Entry<String, String> group : names.entrySet()) {
            double planned = BlockInterviewBrief.round1(sets.getOrDefault(group.getKey(), 0.0));
            Double before = last.get(group.getKey());
            if (planned > 0 || (before != null && before > 0)) {
                out.add(new BlockInterviewGroupSets(
                        group.getKey(), group.getValue(), planned, before == null || before == 0 ? null : before));
            }
        }
        return out;
    }

    private static Integer chosenMinutes(BlockInterviewState state) {
        return state.items().stream()
                .filter(i -> "minutes".equals(i.key()) && "number".equals(i.type()))
                .map(Item::effective)
                .map(Answer::number)
                .filter(n -> n != null && n > 0)
                .map(n -> (int) Math.round(n))
                .findFirst()
                .orElse(null);
    }

    // --- Words for the coach ---

    /** The choices and answers, as the coach reads them. */
    static String answers(BlockInterviewState state) {
        StringBuilder out = new StringBuilder();
        for (Item item : state.items()) {
            String what = item.kind() == ItemKind.ASSUMPTION ? item.label() : item.prompt();
            out.append("- ")
                    .append(item.key().isEmpty() ? "" : BlockInterviewBrief.esc(item.key()) + ": ")
                    .append(BlockInterviewBrief.esc(what))
                    .append(" → ")
                    .append(BlockInterviewAgent.data("answer", answerText(item, item.effective())))
                    .append(item.answer() == null ? " (the default)" : " (the person's answer)")
                    .append('\n');
        }
        return out.toString();
    }

    /** A version of the block, as the coach reads it to change it. */
    static String describe(Draft draft, BlockInterviewState state) {
        StringBuilder out = new StringBuilder();
        out.append("Name: ")
                .append(BlockInterviewBrief.esc(draft.name()))
                .append("\nPurpose: ")
                .append(draft.purpose())
                .append("\nWeeks: ")
                .append(draft.weeks())
                .append('\n');
        Map<String, Ref> refs = refs(state);
        for (DraftSession s : draft.sessions()) {
            out.append("Session ").append(BlockInterviewBrief.esc(s.name())).append(":\n");
            for (DraftExercise e : s.exercises()) {
                Ref ref = refs.get(e.ref());
                out.append("- ")
                        .append(e.ref())
                        .append(" ")
                        .append(ref == null ? "?" : BlockInterviewBrief.esc(ref.name()))
                        .append(", ")
                        .append(e.role())
                        .append(", sets ")
                        .append(e.sets())
                        .append(", reps ")
                        .append(e.repMin())
                        .append("–")
                        .append(e.repMax())
                        .append(", rest ")
                        .append(e.restSeconds())
                        .append(e.note().isEmpty() ? "" : ", note " + BlockInterviewBrief.esc(e.note()))
                        .append('\n');
            }
        }
        for (String why : draft.why()) {
            out.append("Why: ").append(BlockInterviewBrief.esc(why)).append('\n');
        }
        return out.toString();
    }

    /** An answer in words, as the card shows it. */
    static String answerText(Item item, Answer answer) {
        if (answer == null) {
            return "";
        }
        switch (item.type()) {
            case "single_choice", "multiple_choice" -> {
                List<String> labels = answer.choices().stream()
                        .map(v -> item.options().stream()
                                .filter(o -> o.value().equals(v))
                                .map(BlockInterviewState.Option::label)
                                .findFirst()
                                .orElse(v))
                        .collect(Collectors.toCollection(ArrayList::new));
                if (answer.text() != null && !answer.text().isBlank()) {
                    labels.add(answer.text());
                }
                return String.join(", ", labels);
            }
            case "number" -> {
                if (answer.number() == null) {
                    return "";
                }
                double n = answer.number();
                String num = n == Math.rint(n) ? String.valueOf((long) n) : String.valueOf(n);
                return item.unit() == null || item.unit().isEmpty() ? num : num + " " + item.unit();
            }
            case "yes_no" -> {
                return Boolean.TRUE.equals(answer.yes()) ? "Yes" : "No";
            }
            default -> {
                return answer.text() == null ? "" : answer.text();
            }
        }
    }

    // --- The view ---

    BlockInterviewView view(BlockInterview interview, BlockInterviewState state) {
        List<BlockInterviewItem> assumptions = new ArrayList<>();
        List<BlockInterviewItem> questions = new ArrayList<>();
        String next = null;
        for (Item item : state.items()) {
            BlockInterviewItem v = itemView(item);
            if (item.kind() == ItemKind.ASSUMPTION) {
                assumptions.add(v);
            } else {
                questions.add(v);
                if (next == null && item.answer() == null) {
                    next = item.id();
                }
            }
        }
        return new BlockInterviewView(
                interview.getId(),
                interview.getStatus().name(),
                state.fromBlockName(),
                assumptions,
                questions,
                next,
                state.drafts().isEmpty() ? null : draftView(state.drafts().getLast(), state),
                state.drafts().size() > 1,
                interview.getUpdatedAt());
    }

    private static BlockInterviewItem itemView(Item item) {
        Answer answer = item.effective();
        return new BlockInterviewItem(
                item.id(),
                item.kind().name(),
                item.label(),
                item.prompt(),
                item.why(),
                item.source(),
                item.type(),
                item.options().stream()
                        .map(o -> new BlockInterviewOption(o.value(), o.label()))
                        .toList(),
                item.unit(),
                item.min(),
                item.max(),
                item.optional(),
                new BlockInterviewAnswer(
                        answer == null ? null : answer.text(),
                        answer == null ? List.of() : answer.choices(),
                        answer == null ? null : answer.number(),
                        answer == null ? null : answer.yes()),
                answerText(item, answer),
                item.answer() != null);
    }

    private BlockInterviewDraft draftView(Draft draft, BlockInterviewState state) {
        Map<String, Ref> refs = refs(state);
        List<BlockInterviewSession> sessions = new ArrayList<>();
        for (DraftSession s : draft.sessions()) {
            List<BlockInterviewExercise> list = new ArrayList<>();
            for (DraftExercise e : s.exercises()) {
                Ref ref = refs.get(e.ref());
                if (ref == null) {
                    continue;
                }
                Resolved rx = resolve(draft.purpose(), e, ref);
                list.add(new BlockInterviewExercise(
                        ref.exerciseId(),
                        ref.name(),
                        e.role(),
                        rx.sets(),
                        rx.repMin(),
                        rx.repMax(),
                        rx.restSeconds(),
                        state.fromBlockId() != null && !ref.inLastBlock(),
                        e.note()));
            }
            sessions.add(new BlockInterviewSession(s.name(), minutes(draft.purpose(), s, state), list));
        }
        return new BlockInterviewDraft(
                draft.version(),
                draft.name(),
                draft.weeks(),
                draft.purpose(),
                sessions,
                draft.why(),
                draft.changed(),
                draft.question(),
                draft.request() == null ? "" : draft.request(),
                groups(draft, state));
    }

    // --- Storage ---

    private static Map<String, Ref> refs(BlockInterviewState state) {
        Map<String, Ref> out = new LinkedHashMap<>();
        state.refs().forEach(r -> out.put(r.ref(), r));
        return out;
    }

    private String contextText(UUID userId, TaskSettings task) {
        LocalDate today = calendar.today(userId);
        StringBuilder out = new StringBuilder();
        for (ContextSource.ContextBlock block : context.sectionsFor(userId, task.task(), task.contextScope(), today)) {
            if (out.isEmpty()) {
                out.append("<context>\n");
            }
            out.append("## ")
                    .append(BlockInterviewBrief.esc(block.title()))
                    .append('\n')
                    .append(BlockInterviewBrief.esc(block.bodyMd().strip()))
                    .append("\n\n");
        }
        if (!out.isEmpty()) {
            out.append("</context>\n\n");
        }
        return out.toString();
    }

    private BlockInterview load(UUID userId, UUID id) {
        return interviews.findByIdAndUserId(id, userId).orElseThrow(() -> notFound("block interview"));
    }

    private BlockInterview loadOpen(UUID userId, UUID id) {
        BlockInterview interview = load(userId, id);
        if (interview.getStatus() != BlockInterview.Status.OPEN) {
            throw problem(HttpStatus.CONFLICT, "This interview has finished. Start a new one.");
        }
        return interview;
    }

    BlockInterviewState read(BlockInterview interview) {
        String text = cipher.decrypt(interview.getUserId(), STATE_FIELD, interview.getState());
        return json.readValue(text, BlockInterviewState.class);
    }

    private void store(BlockInterview interview, BlockInterviewState state) {
        interview.setState(cipher.encrypt(interview.getUserId(), STATE_FIELD, json.writeValueAsString(state)));
    }

    private void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw problem(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }

    private <T> T inTransaction(UUID userId, Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }
}
