package app.relentless.context.interview;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.context.ChangedBy;
import app.relentless.context.ContextService;
import app.relentless.context.ContextService.SectionRef;
import app.relentless.context.ContextService.SectionText;
import app.relentless.context.CoverageApi;
import app.relentless.context.CoverageService;
import app.relentless.context.CoverageStatus;
import app.relentless.context.interview.InterviewAgent.ItemUpdate;
import app.relentless.context.interview.InterviewAgent.Step;
import app.relentless.context.interview.InterviewApi.Control;
import app.relentless.context.interview.InterviewState.AnswerKind;
import app.relentless.context.interview.InterviewState.Draft;
import app.relentless.context.interview.InterviewState.Question;
import app.relentless.context.interview.InterviewState.Turn;
import app.relentless.context.targets.TargetOrigin;
import app.relentless.context.targets.TargetProposal;
import app.relentless.context.targets.TargetService;
import app.relentless.settings.SettingsService;
import app.relentless.stats.YourFigures;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * The guided context interview (FR-INT-02 to FR-INT-09).
 *
 * <p>It works through one section at a time, one question at a time, aiming to cover every core
 * checklist item. Coverage updates as it goes (FR-INT-05). Skip, Not relevant, That's enough, Back
 * and Pause are always there (FR-INT-04). At the end Claude drafts the section text from the
 * person's answers, and it's saved and made active straight away; the version before it stays in
 * the history, to review, edit or restore (FR-INT-06, FR-CTX-04). The targets it implies are added
 * as proposals to confirm (FR-CTX-06). One item can be re-interviewed on its own (FR-INT-09), and a
 * section can be cleared to build again from scratch.
 *
 * <p>Each step reads in one short transaction, asks Claude with no transaction open, then saves in
 * a second, checking nobody else moved the interview on in between. If Claude fails, nothing is
 * saved and the person can try the same answer again (§6.6).
 *
 * <p>Each step is one request through {@link app.relentless.context.ai.ContextModel}, so it's in the
 * usage ledger and the budget like any other call. Running the steps on {@code ai.AgentLoop}, with
 * {@code ask_user} and {@code update_coverage} tools and each question streamed over SSE (§6.4,
 * §6.6), is deferred: see docs/history/integration-pass.md.
 */
@Service
public class InterviewService {

    static final String FOLLOW_UP_SETTING = "interview.followUpBudget";
    private static final String STATE_FIELD = "interview.state";
    private static final Set<InterviewStatus> OPEN =
            EnumSet.of(InterviewStatus.ACTIVE, InterviewStatus.PAUSED, InterviewStatus.REVIEW);

    /** The section goals are set in, which starts them from the person's figures (FR-GOAL-14). */
    static final String GOALS_SECTION = "goals_phases";

    private final InterviewRepository interviews;
    private final InterviewAgent agent;
    private final ContextService context;
    private final CoverageService coverage;
    private final TargetService targets;
    private final SettingsService settings;
    private final RowLevelSecurity rowLevelSecurity;
    private final FieldCipher cipher;
    private final TransactionTemplate transactions;
    private final JsonMapper json;
    private final YourFigures figures;

    InterviewService(
            InterviewRepository interviews,
            InterviewAgent agent,
            ContextService context,
            CoverageService coverage,
            TargetService targets,
            SettingsService settings,
            RowLevelSecurity rowLevelSecurity,
            FieldCipher cipher,
            TransactionTemplate transactions,
            JsonMapper json,
            YourFigures figures) {
        this.interviews = interviews;
        this.agent = agent;
        this.context = context;
        this.coverage = coverage;
        this.targets = targets;
        this.settings = settings;
        this.rowLevelSecurity = rowLevelSecurity;
        this.cipher = cipher;
        this.transactions = transactions;
        this.json = json;
        this.figures = figures;
    }

    /**
     * Starts an interview of a section, or of one item in it. If one is already open for the same
     * section and item, that one carries on instead; any other open one for the section is set aside.
     */
    public InterviewApi.InterviewView start(UUID userId, UUID sectionId, String itemKey) {
        Prepared prepared = tx(userId, () -> {
            context.requireHealthDataConsent(userId);
            SectionRef section = context.refBound(userId, sectionId);
            CoverageApi.SectionCoverage sectionCoverage = coverage.sectionBound(userId, sectionId);
            if (itemKey != null
                    && sectionCoverage.items().stream().noneMatch(i -> i.key().equals(itemKey))) {
                throw Problems.notFound("No such checklist item");
            }
            for (Interview open : interviews.findBySectionIdAndUserIdAndStatusIn(sectionId, userId, OPEN)) {
                if (Objects.equals(open.getFocusItemKey(), itemKey)) {
                    if (open.getStatus() == InterviewStatus.PAUSED) {
                        open.setStatus(InterviewStatus.ACTIVE);
                        interviews.saveAndFlush(open);
                    }
                    return new Prepared(null, 0, null, null, view(open, section));
                }
                open.setStatus(InterviewStatus.ABANDONED);
                interviews.save(open);
            }
            Interview fresh = new Interview(UUID.randomUUID(), userId, sectionId, itemKey);
            return new Prepared(
                    fresh, 0, InterviewState.empty(), contextFor(userId, fresh.getId(), sectionId, itemKey), null);
        });
        if (prepared.ready() != null) {
            return prepared.ready();
        }
        String event = prepared.context().section().bodyMd().isBlank()
                ? "The interview is starting. The section is empty."
                : "The interview is starting. The section already has text: ask about what it doesn't cover yet.";
        Step step = stepWithinBudget(prepared, prepared.state(), event);
        return tx(userId, () -> {
            Interview interview = prepared.interview();
            InterviewState state = applyStep(userId, sectionId, prepared.state(), step);
            store(interview, state, prepared.context().section().sensitive());
            interview = interviews.saveAndFlush(interview);
            return view(interview, context.refBound(userId, sectionId));
        });
    }

    /** Answers the pending question, and asks the next one. */
    public InterviewApi.InterviewView answer(UUID userId, UUID interviewId, InterviewApi.AnswerRequest request) {
        Prepared prepared = prepare(userId, interviewId, (interview, state) -> {
            Question pending = pendingFor(interview, state, request.questionId());
            String words = words(pending, request);
            List<Turn> turns = new ArrayList<>(state.turns());
            turns.add(new Turn(pending, AnswerKind.ANSWERED, words));
            return state.withTurns(turns).withPending(null, "", false);
        });
        Step step = stepWithinBudget(prepared, prepared.state(), "The person answered the last question.");
        return save(userId, prepared, step);
    }

    /** One of the controls that are always there (FR-INT-04). */
    public InterviewApi.InterviewView control(UUID userId, UUID interviewId, InterviewApi.ControlRequest request) {
        Control control = request.control();
        switch (control) {
            case PAUSE, RESUME, BACK -> {
                return tx(userId, () -> {
                    Interview interview = load(userId, interviewId);
                    InterviewState state = read(interview);
                    switch (control) {
                        case PAUSE -> {
                            if (interview.getStatus() == InterviewStatus.ACTIVE) {
                                interview.setStatus(InterviewStatus.PAUSED);
                            }
                        }
                        case RESUME -> {
                            if (interview.getStatus() == InterviewStatus.PAUSED) {
                                interview.setStatus(InterviewStatus.ACTIVE);
                            }
                        }
                        default -> {
                            requireOpen(interview);
                            if (state.turns().isEmpty()) {
                                throw Problems.conflict("There's no earlier answer to change.");
                            }
                            List<Turn> turns = new ArrayList<>(state.turns());
                            Turn last = turns.removeLast();
                            List<String> closed = new ArrayList<>(state.closedItems());
                            if (last.kind() != AnswerKind.ANSWERED
                                    && last.question().itemKey() != null) {
                                closed.remove(last.question().itemKey());
                            }
                            state = new InterviewState(turns, last.question(), "", closed, false, null);
                            interview.setStatus(InterviewStatus.ACTIVE);
                            store(interview, state, interview.isStateEncrypted());
                        }
                    }
                    interview = interviews.saveAndFlush(interview);
                    return view(interview, context.refBound(userId, interview.getSectionId()));
                });
            }
            default -> {
                Prepared prepared = prepare(userId, interviewId, (interview, state) -> {
                    Question pending = pendingFor(interview, state, request.questionId());
                    AnswerKind kind = switch (control) {
                        case SKIP -> AnswerKind.SKIPPED;
                        case NOT_RELEVANT -> AnswerKind.NOT_RELEVANT;
                        default -> AnswerKind.ENOUGH;
                    };
                    List<Turn> turns = new ArrayList<>(state.turns());
                    turns.add(new Turn(pending, kind, ""));
                    String item = pending.itemKey();
                    if (item != null) {
                        CoverageStatus now = statusOf(userId, interview.getSectionId(), item);
                        boolean answered = state.turns().stream()
                                .anyMatch(t -> item.equals(t.question().itemKey()) && t.kind() == AnswerKind.ANSWERED);
                        CoverageStatus wanted = switch (control) {
                            case NOT_RELEVANT -> CoverageStatus.NOT_RELEVANT;
                            case SKIP -> now == CoverageStatus.NOT_COVERED ? CoverageStatus.SKIPPED : null;
                            default ->
                                now == CoverageStatus.NOT_COVERED
                                        ? (answered ? CoverageStatus.PARTIAL : CoverageStatus.SKIPPED)
                                        : null;
                        };
                        if (wanted != null) {
                            // The person's own decision, so it's saved now and Claude sees it.
                            coverage.setItemBound(userId, interview.getSectionId(), item, wanted, null);
                        }
                    }
                    return state.withTurns(turns).withPending(null, "", false).withClosed(item);
                });
                String event = switch (control) {
                    case SKIP -> "The person skipped the last question. Don't ask about its item again for now.";
                    case NOT_RELEVANT -> "The person said the last question's item isn't relevant to them.";
                    default -> "The person said that's enough on the last question's item. Move on.";
                };
                Step step = stepWithinBudget(prepared, prepared.state(), event);
                return save(userId, prepared, step);
            }
        }
    }

    /**
     * Writes the section from the interview so far, and saves it and makes it active straight away,
     * as a new version (FR-INT-06). The targets the text implies are added as proposals to confirm
     * (FR-CTX-06). Nothing is saved when the draft comes back empty.
     */
    public InterviewApi.InterviewView finish(UUID userId, UUID interviewId) {
        Prepared prepared = prepare(userId, interviewId, (interview, state) -> {
            if (interview.getStatus() == InterviewStatus.REVIEW) {
                throw Problems.conflict("This interview's draft is waiting for you to save it.");
            }
            return state;
        });
        Draft draft = agent.draft(prepared.context(), prepared.state());
        return tx(userId, () -> {
            Interview interview = load(userId, interviewId);
            if (interview.getVersion() != prepared.version()) {
                throw moved();
            }
            UUID sectionId = interview.getSectionId();
            if (!draft.bodyMd().isBlank()) {
                context.replaceBodyBound(userId, sectionId, draft.bodyMd(), true, ChangedBy.INTERVIEW);
                targets.addProposalsBound(userId, sectionId, draft.targets(), TargetOrigin.COACH);
            }
            store(
                    interview,
                    prepared.state()
                            .withPending(null, prepared.state().message(), false)
                            .withDraft(draft),
                    interview.isStateEncrypted());
            interview.setStatus(InterviewStatus.FINISHED);
            interview = interviews.saveAndFlush(interview);
            return view(interview, context.refBound(userId, sectionId));
        });
    }

    /**
     * Empties a section so it can be built again from scratch: its text goes, as a new version (the
     * old one stays in the history), it becomes a draft, its checklist starts again, and any open
     * interview of it is set aside.
     */
    @Transactional
    public app.relentless.context.ContextApi.Section clear(UUID userId, UUID sectionId) {
        rowLevelSecurity.bindUser(userId);
        app.relentless.context.ContextApi.Section cleared = context.clearBound(userId, sectionId);
        coverage.clearBound(userId, sectionId);
        for (Interview open : interviews.findBySectionIdAndUserIdAndStatusIn(sectionId, userId, OPEN)) {
            open.setStatus(InterviewStatus.ABANDONED);
            interviews.save(open);
        }
        interviews.flush();
        return cleared;
    }

    /**
     * Saves the person's edited draft as the section's text, as a new version, and adds the targets
     * they kept as proposals (FR-CTX-06). Only for an interview drafted before drafts were saved
     * straight away, which still waits in review.
     */
    @Transactional
    public InterviewApi.InterviewView approve(UUID userId, UUID interviewId, InterviewApi.ApproveRequest request) {
        rowLevelSecurity.bindUser(userId);
        Interview interview = load(userId, interviewId);
        if (interview.getStatus() != InterviewStatus.REVIEW) {
            throw Problems.conflict("There's no draft to approve yet.");
        }
        InterviewState state = read(interview);
        context.replaceBodyBound(
                userId, interview.getSectionId(), request.bodyMd(), request.activate(), ChangedBy.USER);
        List<TargetProposal> proposed =
                state.draft() == null ? List.of() : state.draft().targets();
        List<TargetProposal> kept = new ArrayList<>();
        if (request.targets() != null) {
            request.targets().stream()
                    .distinct()
                    .filter(i -> i != null && i >= 0 && i < proposed.size())
                    .forEach(i -> kept.add(proposed.get(i)));
        }
        targets.addProposalsBound(userId, interview.getSectionId(), kept, TargetOrigin.COACH);
        interview.setStatus(InterviewStatus.FINISHED);
        interview = interviews.saveAndFlush(interview);
        return view(interview, context.refBound(userId, interview.getSectionId()));
    }

    /** Throws an open interview away. The section keeps the coverage it reached. */
    @Transactional
    public void discard(UUID userId, UUID interviewId) {
        rowLevelSecurity.bindUser(userId);
        Interview interview = load(userId, interviewId);
        if (interview.getStatus().isOpen()) {
            interview.setStatus(InterviewStatus.ABANDONED);
            interviews.save(interview);
        }
    }

    @Transactional
    public InterviewApi.InterviewView get(UUID userId, UUID interviewId) {
        rowLevelSecurity.bindUser(userId);
        Interview interview = load(userId, interviewId);
        return view(interview, context.refBound(userId, interview.getSectionId()));
    }

    /** Interviews still open, the most recently used first. */
    @Transactional
    public InterviewApi.InterviewsResponse open(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        List<InterviewApi.InterviewSummary> summaries = new ArrayList<>();
        for (Interview interview : interviews.findByUserIdAndStatusInOrderByUpdatedAtDesc(userId, OPEN)) {
            SectionRef section = context.refBound(userId, interview.getSectionId());
            InterviewState state = read(interview);
            summaries.add(new InterviewApi.InterviewSummary(
                    interview.getId(),
                    section.id(),
                    section.title(),
                    interview.getStatus(),
                    interview.getFocusItemKey(),
                    (int) state.turns().stream()
                            .filter(t -> t.kind() == AnswerKind.ANSWERED)
                            .count(),
                    interview.getUpdatedAt()));
        }
        return new InterviewApi.InterviewsResponse(summaries);
    }

    /** Every interview with its questions and answers in the clear, for the data export. */
    @Transactional
    public List<ExportedInterview> export(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return interviews.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .map(i -> new ExportedInterview(
                        i.getId(), i.getSectionId(), i.getStatus(), i.getFocusItemKey(), read(i), i.getCreatedAt()))
                .toList();
    }

    /**
     * Adds an interview from a profile data set (temporary testing tool, see {@code
     * app.relentless.dataset}), under an id made from the user's and the original's, so loading the
     * same data set twice adds it once. An open one arrives paused, and set aside when the section
     * already has an open interview. For callers already inside a transaction bound to the user.
     *
     * @return whether the interview was added
     */
    public boolean importBound(
            UUID userId,
            UUID sectionId,
            UUID sourceId,
            InterviewStatus status,
            String focusItemKey,
            InterviewState state) {
        UUID id = UUID.nameUUIDFromBytes((userId + "/" + sourceId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (interviews.findByIdAndUserId(id, userId).isPresent()) {
            return false;
        }
        SectionRef section = context.refBound(userId, sectionId);
        Interview interview = new Interview(id, userId, sectionId, focusItemKey);
        if (status.isOpen()) {
            boolean taken = !interviews
                    .findBySectionIdAndUserIdAndStatusIn(sectionId, userId, OPEN)
                    .isEmpty();
            interview.setStatus(
                    taken
                            ? InterviewStatus.ABANDONED
                            : status == InterviewStatus.REVIEW ? InterviewStatus.REVIEW : InterviewStatus.PAUSED);
        } else {
            interview.setStatus(status);
        }
        store(interview, state == null ? InterviewState.empty() : state, section.sensitive());
        interviews.saveAndFlush(interview);
        return true;
    }

    public record ExportedInterview(
            UUID id,
            UUID sectionId,
            InterviewStatus status,
            String focusItemKey,
            InterviewState state,
            java.time.Instant startedAt) {}

    // --- Steps ---

    /** What a step needs once its first transaction has closed. */
    private record Prepared(
            Interview interview,
            int version,
            InterviewState state,
            InterviewAgent.Context context,
            InterviewApi.InterviewView ready) {}

    private interface Change {
        InterviewState apply(Interview interview, InterviewState state);
    }

    private Prepared prepare(UUID userId, UUID interviewId, Change change) {
        return tx(userId, () -> {
            context.requireHealthDataConsent(userId);
            Interview interview = load(userId, interviewId);
            requireOpen(interview);
            InterviewState state = change.apply(interview, read(interview));
            return new Prepared(
                    null,
                    interview.getVersion(),
                    state,
                    contextFor(userId, interview.getId(), interview.getSectionId(), interview.getFocusItemKey()),
                    null);
        });
    }

    /**
     * The next step, held to the follow-up budget (FR-INT-03): a question about an item with none
     * left closes the item, and Claude is asked once more to move on.
     */
    private Step stepWithinBudget(Prepared prepared, InterviewState state, String event) {
        Step step = agent.next(prepared.context(), state, event);
        String item = step.question() == null ? null : step.question().itemKey();
        if (item != null && asked(state, item) > prepared.context().followUpBudget()) {
            InterviewState closed = state.withClosed(item);
            Step retry = agent.next(
                    prepared.context(),
                    closed,
                    event + " The follow-up budget for " + item + " has run out: move to another item.");
            List<ItemUpdate> updates = new ArrayList<>(step.updates());
            updates.addAll(retry.updates());
            Question question =
                    retry.question() != null && item.equals(retry.question().itemKey()) ? null : retry.question();
            return new Step(updates, retry.message(), question, item);
        }
        return step;
    }

    private static long asked(InterviewState state, String item) {
        return state.turns().stream()
                .filter(t -> item.equals(t.question().itemKey()))
                .count();
    }

    private InterviewApi.InterviewView save(UUID userId, Prepared prepared, Step step) {
        return tx(userId, () -> {
            Interview interview = load(userId, prepared.context().interviewId());
            if (interview.getVersion() != prepared.version()) {
                throw moved();
            }
            UUID sectionId = interview.getSectionId();
            InterviewState state = applyStep(userId, sectionId, prepared.state(), step);
            store(interview, state, interview.isStateEncrypted());
            interview.setStatus(InterviewStatus.ACTIVE);
            interview = interviews.saveAndFlush(interview);
            return view(interview, context.refBound(userId, sectionId));
        });
    }

    /** Records the coverage Claude reported, and the next question. */
    private InterviewState applyStep(UUID userId, UUID sectionId, InterviewState state, Step step) {
        for (ItemUpdate update : step.updates()) {
            coverage.setItemBound(
                    userId,
                    sectionId,
                    update.key(),
                    update.status(),
                    update.note().isBlank() ? null : update.note());
        }
        InterviewState next = state.withPending(step.question(), step.message(), step.question() == null);
        return step.closedItem() == null ? next : next.withClosed(step.closedItem());
    }

    // --- Helpers ---

    private InterviewAgent.Context contextFor(UUID userId, UUID interviewId, UUID sectionId, String focus) {
        SectionText section = context.textBound(userId, sectionId);
        SectionText profile = context.refsBound(userId).stream()
                .filter(s -> "profile".equals(s.type()) && !s.id().equals(sectionId))
                .findFirst()
                .map(s -> context.textBound(userId, s.id()))
                .orElse(null);
        int budget = settings.value(userId, FOLLOW_UP_SETTING).asInt(3);
        // Goals start from the person's own figures (FR-GOAL-14).
        List<YourFigures.YourFigure> own = GOALS_SECTION.equals(section.type()) ? figures.ofBound(userId) : List.of();
        return new InterviewAgent.Context(
                userId, interviewId, section, profile, coverage.sectionBound(userId, sectionId), focus, budget, own);
    }

    private CoverageStatus statusOf(UUID userId, UUID sectionId, String itemKey) {
        return coverage.sectionBound(userId, sectionId).items().stream()
                .filter(i -> i.key().equals(itemKey))
                .map(CoverageApi.CoverageItem::status)
                .findFirst()
                .orElse(CoverageStatus.NOT_COVERED);
    }

    private static Question pendingFor(Interview interview, InterviewState state, String questionId) {
        if (interview.getStatus() != InterviewStatus.ACTIVE) {
            throw Problems.conflict(
                    interview.getStatus() == InterviewStatus.PAUSED
                            ? "This interview is paused. Resume it first."
                            : "This interview isn't asking anything just now.");
        }
        Question pending = state.pending();
        if (pending == null || !pending.id().equals(questionId)) {
            throw Problems.conflict("That question has moved on. Load the interview again.");
        }
        return pending;
    }

    /** The answer in words, for the transcript and for Claude. */
    static String words(Question question, InterviewApi.AnswerRequest answer) {
        List<String> parts = new ArrayList<>();
        if (answer.choices() != null && !answer.choices().isEmpty()) {
            List<String> labels = answer.choices().stream()
                    .map(value -> question.options().stream()
                            .filter(o -> o.value().equals(value))
                            .map(InterviewState.Option::label)
                            .findFirst()
                            .orElse(value))
                    .toList();
            parts.add(String.join(", ", labels));
        }
        if (answer.yes() != null) {
            parts.add(answer.yes() ? "Yes" : "No");
        }
        if (answer.number() != null) {
            String unit = question.unit() == null || question.unit().isBlank() ? "" : " " + question.unit();
            parts.add(
                    answer.numberHigh() == null
                            ? plain(answer.number()) + unit
                            : plain(answer.number()) + " to " + plain(answer.numberHigh()) + unit);
        }
        if (answer.date() != null) {
            parts.add(answer.dateTo() == null ? answer.date().toString() : answer.date() + " to " + answer.dateTo());
        }
        if (answer.rows() != null && !answer.rows().isEmpty()) {
            parts.add(
                    String.join("; ", answer.rows().stream().map(String::strip).toList()));
        }
        if (answer.text() != null && !answer.text().isBlank()) {
            parts.add(answer.text().strip());
        }
        String words = String.join(". ", parts).strip();
        if (words.isEmpty()) {
            throw Problems.badRequest("Answer the question, or skip it.");
        }
        return words;
    }

    private static String plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return (stripped.scale() < 0 ? stripped.setScale(0) : stripped).toPlainString();
    }

    private InterviewApi.InterviewView view(Interview interview, SectionRef section) {
        InterviewState state = read(interview);
        CoverageApi.SectionCoverage sectionCoverage = coverage.sectionBound(interview.getUserId(), section.id());
        Function<String, String> label = key -> key == null
                ? null
                : sectionCoverage.items().stream()
                        .filter(i -> i.key().equals(key))
                        .map(CoverageApi.CoverageItem::label)
                        .findFirst()
                        .orElse(null);
        Question q = state.pending();
        InterviewApi.QuestionView question = q == null || interview.getStatus() == InterviewStatus.REVIEW
                ? null
                : new InterviewApi.QuestionView(
                        q.id(),
                        q.type(),
                        q.prompt(),
                        q.why() == null ? "" : q.why(),
                        q.itemKey(),
                        label.apply(q.itemKey()),
                        q.options().stream()
                                .map(o -> new InterviewApi.OptionView(o.value(), o.label()))
                                .toList(),
                        q.unit(),
                        q.min(),
                        q.max(),
                        q.fields(),
                        q.followUp());
        InterviewApi.InterviewDraft draft = null;
        if (state.draft() != null) {
            List<InterviewApi.DraftTarget> proposed = new ArrayList<>();
            List<TargetProposal> list = state.draft().targets();
            for (int i = 0; i < list.size(); i++) {
                TargetProposal t = list.get(i);
                proposed.add(new InterviewApi.DraftTarget(i, TargetService.summaryOf(t), t.rationale()));
            }
            draft = new InterviewApi.InterviewDraft(
                    state.draft().bodyMd(),
                    state.draft().covered(),
                    state.draft().missing(),
                    proposed);
        }
        int budget = settings.value(interview.getUserId(), FOLLOW_UP_SETTING).asInt(3);
        return new InterviewApi.InterviewView(
                interview.getId(),
                section.id(),
                section.title(),
                interview.getStatus(),
                interview.getFocusItemKey(),
                state.message() == null ? "" : state.message(),
                question,
                state.readyToDraft()
                        && (interview.getStatus() == InterviewStatus.ACTIVE
                                || interview.getStatus() == InterviewStatus.PAUSED),
                !state.turns().isEmpty() && interview.getStatus().isOpen(),
                state.turns().stream()
                        .map(t -> new InterviewApi.TurnView(
                                t.question().prompt(), t.question().itemKey(), t.kind(), t.answer()))
                        .toList(),
                sectionCoverage,
                draft,
                budget,
                interview.getUpdatedAt());
    }

    private InterviewState read(Interview interview) {
        if (interview.getState().isEmpty()) {
            return InterviewState.empty();
        }
        String text = interview.isStateEncrypted()
                ? cipher.decrypt(interview.getUserId(), STATE_FIELD, interview.getState())
                : interview.getState();
        return json.readValue(text, InterviewState.class);
    }

    private void store(Interview interview, InterviewState state, boolean encrypt) {
        String text = json.writeValueAsString(state);
        interview.setState(encrypt ? cipher.encrypt(interview.getUserId(), STATE_FIELD, text) : text, encrypt);
    }

    private Interview load(UUID userId, UUID interviewId) {
        return interviews
                .findByIdAndUserId(interviewId, userId)
                .orElseThrow(() -> Problems.notFound("No such interview"));
    }

    private static void requireOpen(Interview interview) {
        if (!interview.getStatus().isOpen()) {
            throw Problems.conflict("This interview has ended.");
        }
    }

    private static org.springframework.web.ErrorResponseException moved() {
        return Problems.conflict("This interview has moved on since. Load it again.");
    }

    private <T> T tx(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }
}
