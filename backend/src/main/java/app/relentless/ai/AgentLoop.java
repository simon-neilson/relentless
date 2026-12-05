package app.relentless.ai;

import app.relentless.ai.ConversationStore.Pending;
import app.relentless.ai.ConversationStore.PendingResult;
import app.relentless.ai.ConversationStore.Snapshot;
import app.relentless.ai.usage.UsageLedger;
import app.relentless.ai.usage.UsageRecord;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.logging.DayService;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.problems.ProblemReports;
import app.relentless.user.AppUserRepository;
import com.anthropic.core.JsonValue;
import com.anthropic.core.ObjectMappers;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.SseException;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.ToolResultBlockParam;
import com.anthropic.models.messages.ToolUseBlock;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The agent loop (SPEC §6.1, D4): the Messages API with tool use, run in the app so every tool and
 * all health data stay here.
 *
 * <p>Each turn appends the person's message and a mid-conversation system message with the local
 * time, then calls Claude and runs the tools it asks for until it ends its turn. Along the way:
 *
 * <ul>
 *   <li>The stop reason is checked before reading content (§6.6). A refusal, a cut-off answer, a
 *       tool input that fails validation twice, or Claude calling {@code escalate}, moves the rest
 *       of the turn to the task's escalation model, once (FR-AI-03). Sonnet and Opus also use
 *       Anthropic's server-side fallback on a refusal.
 *   <li>Each tool call is its own transaction bound to the user, with an idempotency key, so a
 *       retried loop never writes twice and a stuck one leaves nothing half-saved (§6.6).
 *   <li>A tool can pause the loop on a question or a confirmation; the answer becomes its result.
 *   <li>Every call goes in the usage ledger (§6.8), after the budget check (FR-SET-04).
 * </ul>
 *
 * Logs carry ids and counts only, never prompt or health content (NFR-OBS-01).
 */
@Service
public class AgentLoop {

    static final int MAX_STEPS = 12;
    private static final Logger log = LoggerFactory.getLogger(AgentLoop.class);
    private static final com.fasterxml.jackson.databind.json.JsonMapper SDK_JSON = ObjectMappers.jsonMapper();

    static final String FAILED =
            "Sorry, something went wrong on my side. Anything I hadn't saved wasn't saved;" + " try again in a moment.";

    /** The tasks whose turns see the log day's entries so far (FR-FOOD-10). */
    static final Set<String> DAY_LOG_TASKS = Set.of("assistant");

    /**
     * Heads the summary that seeds a conversation continuing an earlier one, so nothing in it is
     * done again: a weight logged after a failed turn mustn't log that turn's latte too.
     */
    static final String EARLIER_TODAY = "Earlier today, in a conversation that has ended. All of it has been"
            + " dealt with, and every \"Saved:\" line is already in their log. Don't log, change or redo"
            + " anything from it: act only on the message after this.";

    /** Lets a request drop thinking blocks written under an earlier system prompt instead of failing. */
    static final String THINKING_BINDING_BETA = "thinking-binding-controls-2026-08-01";

    static final String TOO_LONG = "That took too long, so I stopped. Anything already saved is in your history.";

    /**
     * Tells Claude that the app is showing a prompt to seek care for what the person wrote, so its
     * reply fits it (FR-COACH-09). {@code %s} is the signs.
     */
    static final String WARNING_SIGNS = " What they wrote mentions a possible warning sign (%s), and the app is"
            + " showing them a prompt to seek medical care with your reply. Still do what they asked. Then say"
            + " plainly, in a sentence, that this needs checking. Don't tell them it's probably nothing, and"
            + " don't diagnose.";

    static final String DECLINED = "I can't help with that one.";

    private final AiGateway claude;
    private final ConversationStore store;
    private final PromptAssembler prompts;
    private final ToolRegistry tools;
    private final AiSettingsService settings;
    private final ModelCatalogue models;
    private final UsageLedger ledger;
    private final ObjectProvider<BudgetGuard> budget;
    private final List<InputShortcut> shortcuts;
    private final PhotoStore photos;
    private final RedFlags redFlags;
    private final ConsentService consents;
    private final EntryService entries;
    private final DayService days;
    private final AppUserRepository users;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;
    private final Clock clock;
    private final ObjectProvider<ProblemReports> problems;

    /** How long a turn waits before asking Claude again after a call that failed for a passing reason. */
    static final Duration RETRY_PAUSE = Duration.ofSeconds(1);

    AgentLoop(
            AiGateway claude,
            ConversationStore store,
            PromptAssembler prompts,
            ToolRegistry tools,
            AiSettingsService settings,
            ModelCatalogue models,
            UsageLedger ledger,
            ObjectProvider<BudgetGuard> budget,
            List<InputShortcut> shortcuts,
            PhotoStore photos,
            RedFlags redFlags,
            ConsentService consents,
            EntryService entries,
            DayService days,
            AppUserRepository users,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json,
            Clock clock,
            ObjectProvider<ProblemReports> problems) {
        this.claude = claude;
        this.store = store;
        this.prompts = prompts;
        this.tools = tools;
        this.settings = settings;
        this.models = models;
        this.ledger = ledger;
        this.budget = budget;
        this.shortcuts = List.copyOf(shortcuts);
        this.photos = photos;
        this.redFlags = redFlags;
        this.consents = consents;
        this.entries = entries;
        this.days = days;
        this.users = users;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
        this.clock = clock;
        this.problems = problems;
    }

    // --- Starting ---

    /** The conversation for a task: today's open one, or a new one (§6.5). */
    public UUID start(UUID userId, String task, boolean fresh) {
        Turn turn = context(userId, task);
        Snapshot conversation = fresh || !"assistant".equals(task)
                ? store.create(userId, task, turn.day())
                : store.forDay(userId, task, turn.day());
        return conversation.id();
    }

    /**
     * Checks that a turn can run: AI consent (FR-DATA-04), the task is on, and the budget
     * (FR-SET-04). Throws a problem if not, before anything streams.
     */
    public void checkCanRun(UUID userId, UUID conversationId) {
        Snapshot conversation = store.load(userId, conversationId);
        context(userId, conversation.task());
        budget.ifAvailable(guard -> guard.check(userId));
    }

    // --- Turns ---

    /**
     * How a message reached the server (NFR-UX-06): its id made on the phone, so a message queued
     * offline and sent again after a dropped connection runs once, and when it was written.
     */
    public record Sent(UUID clientId, Instant saidAt) {

        /** Typed and sent now, with no id of its own. */
        public static final Sent NOW = new Sent(null, null);

        /** From multipart form fields; ones that can't be read are ignored. */
        public static Sent parse(String clientId, String saidAt) {
            UUID id = null;
            Instant at = null;
            try {
                id = clientId == null || clientId.isBlank() ? null : UUID.fromString(clientId.strip());
            } catch (IllegalArgumentException e) {
                throw Problems.badRequest("clientId isn't a UUID.");
            }
            try {
                at = saidAt == null || saidAt.isBlank() ? null : Instant.parse(saidAt.strip());
            } catch (java.time.format.DateTimeParseException e) {
                throw Problems.badRequest("saidAt isn't an ISO 8601 time.");
            }
            return new Sent(id, at);
        }
    }

    /** How long after it was written a message counts as sent late, from a queue. */
    static final Duration LATE = Duration.ofMinutes(2);

    /** Whether a message with this client id has already been received. */
    public boolean received(UUID userId, Sent sent) {
        return sent.clientId() != null && store.hasMessage(userId, sent.clientId());
    }

    /** Runs a turn for something the person typed or said. Events go to {@code sink} as they happen. */
    public void message(UUID userId, UUID requested, String text, JsonNode screen, Consumer<AgentEvent> sink) {
        message(userId, requested, text, screen, Sent.NOW, sink);
    }

    /** As above, for a message with its own id and the time it was written (NFR-UX-06). */
    public void message(
            UUID userId, UUID requested, String text, JsonNode screen, Sent sent, Consumer<AgentEvent> sink) {
        exclusive(requested, () -> {
            if (received(userId, sent)) {
                sink.accept(AgentEvent.duplicate());
                sink.accept(AgentEvent.done("ACTIVE"));
                return;
            }
            messageTurn(userId, usable(userId, requested, sink), text, screen, sent, sink);
        });
    }

    private void messageTurn(
            UUID userId, Snapshot conversation, String text, JsonNode screen, Sent sent, Consumer<AgentEvent> sink) {
        UUID conversationId = conversation.id();
        Turn turn = context(userId, conversation.task());
        Optional<Warning> warning = warning(conversation.task(), text);
        List<ContentBlockParam> content = new ArrayList<>();
        List<AgentEvent> pendingEvents = List.of();
        Pending pending = conversation.pending();
        if (pending != null) {
            // The person wrote instead of answering: close the open tool calls first.
            content.addAll(pendingResults(pending));
            content.add(toolResult(pending.toolUseId(), "The person didn't answer and wrote instead.", false));
            store.setState(userId, conversationId, Conversation.Status.ACTIVE, null);
            pendingEvents = pending.events();
        }
        // The prompt to seek care shows before anything else, and stays on the chat record.
        warning.ifPresent(w -> sink.accept(w.event()));
        if (pending == null) {
            Optional<InputShortcut.Handled> handled = bound(
                    userId,
                    () -> shortcuts.stream()
                            .map(s -> s.handle(userId, conversationId, conversation.task(), text, turn.day()))
                            .flatMap(Optional::stream)
                            .findFirst());
            if (handled.isPresent()) {
                // Kept in the history so Claude knows next time, as a note on the person's turn.
                store.append(
                        sent.clientId(),
                        userId,
                        conversationId,
                        ConversationMessage.Role.USER,
                        MessageParam.ofUser("(Logged again from a confirmed estimate, without you: " + text + ")"),
                        text,
                        withWarning(warning, handled.get().events()),
                        null);
                handled.get().events().forEach(sink);
                sink.accept(AgentEvent.done("ACTIVE"));
                return;
            }
        }
        String earlier = conversation.continues() != null
                        && store.history(userId, conversationId).isEmpty()
                ? store.summary(userId, conversation.continues())
                : "";
        if (!earlier.isBlank()) {
            content.add(ContentBlockParam.ofText(TextBlockParam.builder()
                    .text("<earlier_today>\n" + EARLIER_TODAY + "\n\n" + PromptAssembler.escape(earlier)
                            + "\n</earlier_today>")
                    .build()));
        }
        content.add(ContentBlockParam.ofText(TextBlockParam.builder().text(text).build()));
        store.append(
                sent.clientId(),
                userId,
                conversationId,
                ConversationMessage.Role.USER,
                MessageParam.ofUserOfContentBlockParams(content),
                text,
                withWarning(warning, pendingEvents),
                null);
        appendNow(userId, conversationId, turn, screen, sent, DAY_LOG_TASKS.contains(conversation.task()), warning);
        run(userId, conversation, turn, turn.settings().model(), false, screen, sink);
    }

    /**
     * Runs a turn for photos of a meal or a label, with or without a description (FR-FOOD-04). The
     * photos are sent with the text; the stored conversation keeps a placeholder for each.
     */
    public void photos(
            UUID userId, UUID requested, List<UUID> photoIds, String text, JsonNode screen, Consumer<AgentEvent> sink) {
        photos(userId, requested, photoIds, text, screen, Sent.NOW, sink);
    }

    /** As above, for photos with their own id and the time they were taken (NFR-UX-06). */
    public void photos(
            UUID userId,
            UUID requested,
            List<UUID> photoIds,
            String text,
            JsonNode screen,
            Sent sent,
            Consumer<AgentEvent> sink) {
        exclusive(requested, () -> {
            if (received(userId, sent)) {
                sink.accept(AgentEvent.duplicate());
                sink.accept(AgentEvent.done("ACTIVE"));
                return;
            }
            photosTurn(userId, usable(userId, requested, sink), photoIds, text, screen, sent, sink);
        });
    }

    private void photosTurn(
            UUID userId,
            Snapshot conversation,
            List<UUID> photoIds,
            String text,
            JsonNode screen,
            Sent sent,
            Consumer<AgentEvent> sink) {
        UUID conversationId = conversation.id();
        Turn turn = context(userId, conversation.task());
        if (!models.get(turn.settings().model()).images()) {
            throw Problems.conflict("This task's model doesn't read photos. Choose another in AI settings.");
        }
        if (conversation.pending() != null) {
            throw Problems.conflict("Answer the question first.");
        }
        Optional<Warning> warning = warning(conversation.task(), text);
        warning.ifPresent(w -> sink.accept(w.event()));
        List<ContentBlockParam> content = new ArrayList<>();
        for (UUID id : photoIds) {
            content.add(ContentBlockParam.ofText(
                    TextBlockParam.builder().text(PhotoStore.placeholder(id)).build()));
        }
        String said = text == null || text.isBlank() ? "(No description: just the photos.)" : text;
        content.add(ContentBlockParam.ofText(TextBlockParam.builder()
                .text("<person_said>\n" + PromptAssembler.escape(said) + "\n</person_said>")
                .build()));
        store.append(
                sent.clientId(),
                userId,
                conversationId,
                ConversationMessage.Role.USER,
                MessageParam.ofUserOfContentBlockParams(content),
                photoIds.size()
                        + (photoIds.size() == 1 ? " photo" : " photos")
                        + (text == null || text.isBlank() ? "" : ": " + text),
                withWarning(warning, List.of()),
                null);
        appendNow(userId, conversationId, turn, screen, sent, false, warning);
        run(userId, conversation, turn, turn.settings().model(), false, screen, sink);
    }

    /** Continues a paused turn with the person's answer, or their confirmation. */
    public void answer(
            UUID userId, UUID conversationId, ConversationsApi.AnswerRequest answer, Consumer<AgentEvent> sink) {
        exclusive(conversationId, () -> answerTurn(userId, conversationId, answer, sink));
    }

    private void answerTurn(
            UUID userId, UUID conversationId, ConversationsApi.AnswerRequest answer, Consumer<AgentEvent> sink) {
        Snapshot conversation = store.load(userId, conversationId);
        Pending pending = conversation.pending();
        if (conversation.status() != Conversation.Status.WAITING || pending == null) {
            throw Problems.conflict("Nothing is waiting for an answer.");
        }
        if (!pending.toolUseId().equals(answer.toolUseId())) {
            throw Problems.conflict("That question has already been answered.");
        }
        Turn turn = context(userId, conversation.task());
        List<ContentBlockParam> content = new ArrayList<>(pendingResults(pending));
        List<AgentEvent> events = new ArrayList<>(pending.events());
        Optional<Warning> warning = Optional.empty();
        String display;
        if ("confirm".equals(pending.question().type())) {
            if (Boolean.TRUE.equals(answer.confirmed())) {
                ToolResult result = runTool(
                        userId,
                        conversation,
                        turn,
                        pending.toolUseId(),
                        pending.toolName(),
                        pending.input(),
                        pending.screen(),
                        true);
                events.addAll(result.events());
                events.forEach(sink);
                content.add(toolResult(pending.toolUseId(), json.writeValueAsString(result.content()), result.error()));
                display = "Confirmed";
            } else {
                content.add(toolResult(pending.toolUseId(), "The person cancelled. Nothing was changed.", false));
                display = "Cancelled";
            }
        } else if (Boolean.TRUE.equals(answer.skipped())) {
            content.add(toolResult(pending.toolUseId(), "The person skipped this question.", false));
            display = "Skipped";
        } else {
            JsonNode value = answer.value() == null ? json.nullNode() : answer.value();
            content.add(
                    toolResult(pending.toolUseId(), json.writeValueAsString(java.util.Map.of("answer", value)), false));
            display = value.isString() ? value.asString() : value.toString();
            if (value.isString()) {
                // An answer in the person's own words is typed in Log too.
                warning = warning(conversation.task(), display);
                warning.ifPresent(w -> {
                    sink.accept(w.event());
                    events.add(w.event());
                });
            }
        }
        store.setState(userId, conversationId, Conversation.Status.ACTIVE, null);
        store.append(
                userId,
                conversationId,
                ConversationMessage.Role.USER,
                MessageParam.ofUserOfContentBlockParams(content),
                display,
                events,
                null);
        appendNow(userId, conversationId, turn, pending.screen(), Sent.NOW, false, warning);
        run(userId, conversation, turn, pending.model(), pending.escalated(), pending.screen(), sink);
    }

    /**
     * The reason on the 409 for a message sent while the conversation's last turn still runs. The app
     * reads it as "still working", not a refusal: what it sent waits and goes again (NFR-UX-06).
     */
    public static final String TURN_RUNNING = "TURN_RUNNING";

    /** Conversations with a turn running; a second message waits for the first to finish. */
    private final java.util.Set<UUID> running = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Whether a turn is running in the conversation now. */
    boolean running(UUID conversationId) {
        return running.contains(conversationId);
    }

    /** Removes the conversation's last turn, which got no reply, from the Log chat. */
    public void dismissFailure(UUID userId, UUID conversationId) {
        store.dismissFailure(userId, conversationId, this::running, clock.instant());
    }

    private void exclusive(UUID conversationId, Runnable turn) {
        if (!running.add(conversationId)) {
            throw Problems.conflict("Still working on your last message.", TURN_RUNNING);
        }
        try {
            turn.run();
        } finally {
            running.remove(conversationId);
        }
    }

    /**
     * The conversation a new message goes to. A conversation whose last turn ended without a reply
     * (a refusal, a failure or a timeout) can't take another message, because its history ends on
     * a system message. It continues in a new one, seeded with a summary, rather than having its
     * history edited (§6.5). The app hears of the new id in a STATUS event.
     */
    private Snapshot usable(UUID userId, UUID requested, Consumer<AgentEvent> sink) {
        Snapshot conversation = store.load(userId, requested);
        if (conversation.status() == Conversation.Status.CLOSED || store.endsWithoutReply(userId, requested)) {
            Snapshot next = store.continueFrom(userId, conversation);
            log.info("Conversation {} continues in {}", requested, next.id());
            sink.accept(AgentEvent.continued(next.id()));
            return next;
        }
        return conversation;
    }

    // --- The loop ---

    private void run(
            UUID userId,
            Snapshot conversation,
            Turn turn,
            String startModel,
            boolean startEscalated,
            JsonNode screen,
            Consumer<AgentEvent> sink) {
        TaskSettings s = turn.settings();
        Instant deadline = clock.instant().plusSeconds(s.timeoutSeconds());
        String model = startModel;
        boolean escalated = startEscalated;
        boolean retried = false;
        int validationFailures = 0;
        List<com.anthropic.models.messages.TextBlockParam> system =
                bound(userId, () -> prompts.system(userId, s, turn.day()));

        for (int step = 0; step < MAX_STEPS; step++) {
            Duration left = Duration.between(clock.instant(), deadline);
            if (left.isNegative() || left.isZero()) {
                finish(userId, conversation.id(), TOO_LONG, sink);
                return;
            }
            budget.ifAvailable(guard -> guard.check(userId));
            Message response;
            long started = System.nanoTime();
            boolean[] streamedAny = {false};
            try {
                MessageCreateParams request =
                        params(s, model, system, withPhotos(userId, store.history(userId, conversation.id())));
                // Text streams as it's written (NFR-UX-02), except on models with Anthropic's server-side
                // fallback: a stream refused part-way carries the partial and a fallback block that the
                // history would have to echo specially, while a plain call leaves the partial out.
                if (models.get(model).serverFallback()) {
                    response = claude.create(new AiCall(userId, s.task()), request, left);
                } else {
                    response = claude.stream(new AiCall(userId, s.task()), request, left, text -> {
                        streamedAny[0] = true;
                        sink.accept(AgentEvent.delta(text));
                    });
                }
            } catch (PersonalAiException e) {
                log.warn("Claude call failed for conversation {} on {}: {}", conversation.id(), model, describe(e));
                // The person's own AI says what failed and what to do, naming their provider (FR-OWN-05).
                finish(userId, conversation.id(), e.getMessage(), sink);
                return;
            } catch (RuntimeException e) {
                // A failed call wrote nothing, so asking again can't log anything twice (§6.6). The
                // SDK retries a failed request before any of the answer arrives; a stream cut off or
                // overloaded part-way isn't, and is asked once more here. After that, the task's
                // escalation model gets a go before the turn gives up (FR-AI-03).
                String cause = describe(e);
                log.warn("Claude call failed for conversation {} on {}: {}", conversation.id(), model, cause);
                if (streamedAny[0]) {
                    // What streamed came from a call that failed: it isn't the reply.
                    sink.accept(AgentEvent.reset());
                }
                if (!retried && passing(e)) {
                    retried = true;
                    pause();
                    continue;
                }
                if (!escalated && s.escalation() != null && !s.escalation().equals(model)) {
                    log.info("Escalating conversation {} from {} after a failed call", conversation.id(), model);
                    model = s.escalation();
                    escalated = true;
                    sink.accept(AgentEvent.status("escalated"));
                    continue;
                }
                failed(userId, s.task(), cause(e));
                finish(userId, conversation.id(), FAILED, sink);
                return;
            }
            boolean streamed = streamedAny[0];
            long latencyMs = (System.nanoTime() - started) / 1_000_000;
            StopReason stop = response.stopReason().orElse(StopReason.END_TURN);
            int reused = 0;

            // A refusal or a cut-off answer isn't kept: the request is retried once on the escalation model.
            if (stop.equals(StopReason.REFUSAL)
                    || stop.equals(StopReason.MAX_TOKENS)
                    || stop.equals(StopReason.MODEL_CONTEXT_WINDOW_EXCEEDED)) {
                record(userId, conversation, s, model, response, latencyMs, escalated, 0);
                if (!escalated && s.escalation() != null) {
                    log.info("Escalating conversation {} from {} after {}", conversation.id(), model, stop);
                    // "escalated" also tells the app to drop the text streamed so far.
                    model = s.escalation();
                    escalated = true;
                    sink.accept(AgentEvent.status("escalated"));
                    continue;
                }
                if (!stop.equals(StopReason.REFUSAL)) {
                    failed(userId, s.task(), "answer cut off · " + stop);
                }
                finish(userId, conversation.id(), stop.equals(StopReason.REFUSAL) ? DECLINED : FAILED, sink);
                return;
            }

            List<ToolUseBlock> calls = response.content().stream()
                    .flatMap(b -> b.toolUse().stream())
                    .toList();
            String reply = response.content().stream()
                    .flatMap(b -> b.text().stream())
                    .map(t -> t.text())
                    .collect(Collectors.joining("\n"))
                    .strip();
            boolean ends = calls.isEmpty() || !stop.equals(StopReason.TOOL_USE);
            store.append(
                    userId,
                    conversation.id(),
                    ConversationMessage.Role.ASSISTANT,
                    response.toParam(),
                    ends && !reply.isEmpty() ? reply : null,
                    null,
                    model);

            if (ends) {
                record(userId, conversation, s, model, response, latencyMs, escalated, 0);
                if (stop.equals(StopReason.PAUSE_TURN)) {
                    continue;
                }
                if (!reply.isEmpty()) {
                    sink.accept(AgentEvent.text(reply));
                }
                sink.accept(AgentEvent.done("ACTIVE"));
                return;
            }

            if (streamed) {
                // What streamed before the tool calls wasn't the reply.
                sink.accept(AgentEvent.reset());
            }

            // Run the tools: questions and confirmations last, and one at a time.
            List<ContentBlockParam> results = new ArrayList<>();
            List<AgentEvent> applied = new ArrayList<>();
            List<ToolUseBlock> ordered = new ArrayList<>(calls);
            ordered.sort((a, b) -> Boolean.compare(pauses(conversation.task(), a), pauses(conversation.task(), b)));
            Pending pause = null;
            boolean escalateNow = false;
            for (ToolUseBlock call : ordered) {
                if (pause != null) {
                    results.add(
                            toolResult(call.id(), "Ask one question at a time; ask this one after the answer.", true));
                    continue;
                }
                JsonNode input = input(call);
                ToolResult result = runTool(userId, conversation, turn, call.id(), call.name(), input, screen, false);
                reused += result.estimatesReused();
                if (result.pause() != null) {
                    pause = new Pending(
                            call.id(),
                            call.name(),
                            input,
                            result.pause(),
                            List.of(),
                            List.of(),
                            model,
                            escalated,
                            screen);
                    continue;
                }
                if (result.escalate()) {
                    escalateNow = true;
                }
                if (result.error() && result.content().path("invalid").asBoolean(false)) {
                    validationFailures++;
                }
                result.events().forEach(sink);
                applied.addAll(result.events());
                results.add(toolResult(call.id(), json.writeValueAsString(result.content()), result.error()));
            }
            record(userId, conversation, s, model, response, latencyMs, escalated, reused);

            if (pause != null) {
                List<PendingResult> done = new ArrayList<>();
                for (ContentBlockParam r : results) {
                    ToolResultBlockParam t = r.asToolResult();
                    done.add(new PendingResult(
                            t.toolUseId(),
                            t.content().map(c -> c.asString()).orElse(""),
                            t.isError().orElse(false)));
                }
                // What was done so far goes on the chat record with the answer, alongside these results.
                Pending waiting = new Pending(
                        pause.toolUseId(),
                        pause.toolName(),
                        pause.input(),
                        pause.question(),
                        done,
                        applied,
                        model,
                        escalated,
                        screen);
                store.setState(userId, conversation.id(), Conversation.Status.WAITING, waiting);
                sink.accept(AgentEvent.question(pause.question()));
                sink.accept(AgentEvent.done("WAITING"));
                return;
            }

            store.append(
                    userId,
                    conversation.id(),
                    ConversationMessage.Role.USER,
                    MessageParam.ofUserOfContentBlockParams(results),
                    null,
                    applied,
                    null);
            if ((escalateNow || validationFailures >= 2) && !escalated && s.escalation() != null) {
                log.info("Escalating conversation {} from {}", conversation.id(), model);
                model = s.escalation();
                escalated = true;
                sink.accept(AgentEvent.status("escalated"));
            }
        }
        finish(userId, conversation.id(), TOO_LONG, sink);
    }

    /** Runs one tool call in its own transaction bound to the user (§6.6). */
    private ToolResult runTool(
            UUID userId,
            Snapshot conversation,
            Turn turn,
            String toolUseId,
            String name,
            JsonNode input,
            JsonNode screen,
            boolean confirmed) {
        Optional<AiTool> tool = tools.find(conversation.task(), name);
        if (tool.isEmpty()) {
            return ToolResult.error("There's no tool called " + name + ".");
        }
        ToolCall call = new ToolCall(
                userId,
                conversation.id(),
                conversation.task(),
                toolUseId,
                input,
                turn.day(),
                turn.zone(),
                screen,
                confirmed);
        try {
            ToolCall prepared = tool.get().prepare(call);
            return transactions.execute(status -> {
                rowLevelSecurity.bindUser(userId);
                return tool.get().run(prepared);
            });
        } catch (ErrorResponseException e) {
            String detail = e.getBody().getDetail() == null
                    ? "That didn't work."
                    : e.getBody().getDetail();
            var content = ToolResult.message(detail);
            content.put("invalid", e.getStatusCode().value() == HttpStatus.BAD_REQUEST.value());
            return new ToolResult(content, true, List.of(), null, 0, false);
        } catch (RuntimeException e) {
            log.warn(
                    "Tool {} failed in conversation {}: {}",
                    name,
                    conversation.id(),
                    e.getClass().getSimpleName());
            return ToolResult.error("The tool failed. Tell the person it didn't work, and don't retry it.");
        }
    }

    /**
     * Puts each photo back in place of its placeholder. A photo no longer held (after {@link
     * PhotoStore#KEEP}) is sent as a note saying so.
     */
    private List<MessageParam> withPhotos(UUID userId, List<MessageParam> history) {
        List<MessageParam> out = new ArrayList<>(history.size());
        for (MessageParam message : history) {
            Optional<List<ContentBlockParam>> blocks =
                    message.user().flatMap(u -> u.content().contentBlockParams());
            if (blocks.isEmpty() || blocks.get().stream().noneMatch(AgentLoop::isPlaceholder)) {
                out.add(message);
                continue;
            }
            List<ContentBlockParam> expanded = new ArrayList<>();
            for (ContentBlockParam block : blocks.get()) {
                Optional<UUID> id = block.text().flatMap(t -> PhotoStore.fromPlaceholder(t.text()));
                if (id.isEmpty()) {
                    expanded.add(block);
                    continue;
                }
                expanded.add(photos.get(userId, id.get())
                        .map(p -> ContentBlockParam.ofImage(com.anthropic.models.messages.ImageBlockParam.builder()
                                .source(com.anthropic.models.messages.Base64ImageSource.builder()
                                        .data(p.base64Jpeg())
                                        .mediaType(com.anthropic.models.messages.Base64ImageSource.MediaType.IMAGE_JPEG)
                                        .build())
                                .build()))
                        .orElseGet(() -> ContentBlockParam.ofText(TextBlockParam.builder()
                                .text("(A photo was here; it's no longer kept.)")
                                .build())));
            }
            out.add(MessageParam.ofUserOfContentBlockParams(expanded));
        }
        return out;
    }

    private static boolean isPlaceholder(ContentBlockParam block) {
        return block.text().flatMap(t -> PhotoStore.fromPlaceholder(t.text())).isPresent();
    }

    private MessageCreateParams params(
            TaskSettings s, String model, List<TextBlockParam> system, List<MessageParam> history) {
        ModelCatalogue.Model info = models.get(model);
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(s.maxOutputTokens())
                .systemOfTextBlockParams(system)
                .tools(tools.sdkTools(s.task()))
                .messages(history);
        String effort = info.efforts().contains(s.effort()) ? s.effort() : null;
        if (effort != null) {
            params.outputConfig(OutputConfig.builder()
                    .effort(OutputConfig.Effort.of(effort))
                    .build());
        }
        // The system prompt carries the person's context sections and the day, so it changes between
        // turns of one conversation. Earlier thinking blocks are bound to the prompt they were written
        // under, and the API refuses the whole request when that prompt has changed. Dropping just
        // those blocks keeps the conversation going without the old reasoning (§6.5).
        params.putAdditionalBodyProperty(
                "thinking",
                JsonValue.from(
                        Map.of("type", "adaptive", "block_binding", Map.of("prefix_mismatch_behavior", "drop_block"))));
        List<String> betas = new ArrayList<>(List.of(THINKING_BINDING_BETA));
        if (info.serverFallback()) {
            betas.add("server-side-fallback-2026-07-01");
            params.putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
        }
        params.putAdditionalHeader("anthropic-beta", String.join(",", betas));
        return params.build();
    }

    private void record(
            UUID userId,
            Snapshot conversation,
            TaskSettings s,
            String model,
            Message response,
            long latencyMs,
            boolean escalated,
            int reused) {
        var usage = response.usage();
        ledger.record(new UsageRecord(
                userId,
                s.task(),
                PersonalAi.recordedModel(model, response),
                conversation.id(),
                usage.inputTokens(),
                usage.outputTokens(),
                usage.cacheReadInputTokens().orElse(0L),
                usage.cacheCreationInputTokens().orElse(0L),
                latencyMs,
                escalated,
                reused,
                response.stopReason().map(Object::toString).orElse(null)));
    }

    /**
     * What went wrong with a Claude call, for the logs: the exception, and for an API error its
     * status, error type and request id, so a failure can be traced in the Claude Console. The API's
     * message is left out, because it can quote the request (NFR-OBS-01).
     */
    static String describe(RuntimeException e) {
        if (e instanceof AnthropicServiceException api) {
            return e.getClass().getSimpleName()
                    + " status=" + api.statusCode()
                    + " type=" + api.errorType().map(Object::toString).orElse("none")
                    + " request=" + api.requestId().orElse("none");
        }
        return e.getClass().getSimpleName();
    }

    /**
     * Whether a failed Claude call is worth asking once more: the connection dropped, the stream was
     * cut off, or Claude was overloaded, rate limited or had a server error. A request Claude
     * refused as it was (a 4xx) would fail the same way again.
     */
    static boolean passing(RuntimeException e) {
        if (e instanceof SseException) {
            return true;
        }
        if (e instanceof AnthropicServiceException api) {
            int status = api.statusCode();
            return status == 408 || status == 429 || status >= 500;
        }
        // The connection, or a stream that ended before its last event.
        return e instanceof AnthropicIoException
                || e instanceof AnthropicRetryableException
                || !(e instanceof AnthropicException);
    }

    /**
     * What went wrong, for the owner's Problems list (FR-ADM-15): the kind of failure, the API's
     * error type and, for a request the API refused, which of the known refusals it was. Never
     * anything from the request or the answer: the API's message is only matched, never copied.
     */
    static String cause(RuntimeException e) {
        if (e instanceof AnthropicServiceException api) {
            return e.getClass().getSimpleName()
                    + api.errorType().map(t -> " · " + t).orElse("")
                    + refusal(api).map(r -> " · " + r).orElse("");
        }
        return e.getClass().getSimpleName();
    }

    /**
     * The API's messages for a refused request, as fixed labels. A 400 alone can't tell a broken
     * history from a usage limit, and the API's message, which can quote the request, mustn't be
     * kept, so it's matched against the refusals that are known and only the label is kept.
     */
    private static final List<Map.Entry<Pattern, String>> REFUSALS = List.of(
            Map.entry(Pattern.compile("tool_use.{0,40}without.{0,10}tool_result"), "tool call without its result"),
            Map.entry(Pattern.compile("tool_result.{0,80}tool_use"), "tool result without its call"),
            Map.entry(Pattern.compile("prompt is too long|too many tokens|context window"), "conversation too long"),
            Map.entry(Pattern.compile("must be non-empty|non-whitespace"), "empty message"),
            Map.entry(Pattern.compile("signature"), "thinking block not accepted"),
            Map.entry(Pattern.compile("roles must alternate|must use the .user. role"), "messages out of order"),
            Map.entry(Pattern.compile("credit balance|usage limit|spend limit"), "account limit"),
            Map.entry(Pattern.compile("image"), "image not accepted"),
            Map.entry(Pattern.compile("model"), "model not accepted"));

    static Optional<String> refusal(AnthropicServiceException api) {
        if (api.statusCode() != 400 && api.statusCode() != 413) {
            return Optional.empty();
        }
        String message = String.valueOf(api.getMessage()).toLowerCase(Locale.ROOT);
        return REFUSALS.stream()
                .filter(r -> r.getKey().matcher(message).find())
                .map(Map.Entry::getValue)
                .findFirst()
                .or(() -> Optional.of("other refusal"));
    }

    private void pause() {
        try {
            Thread.sleep(RETRY_PAUSE);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** A turn that ended without a reply, recorded as a problem; recording it never fails the turn. */
    private void failed(UUID userId, String task, String cause) {
        ProblemReports reports = problems.getIfAvailable();
        if (reports == null) {
            return;
        }
        try {
            reports.recordTurnFailure(userId, task, cause);
        } catch (RuntimeException e) {
            log.warn("Couldn't record a failed turn: {}", e.getClass().getSimpleName());
        }
    }

    private void finish(UUID userId, UUID conversationId, String message, Consumer<AgentEvent> sink) {
        sink.accept(AgentEvent.error(message));
        sink.accept(AgentEvent.done("ACTIVE"));
    }

    /**
     * Appends the mid-conversation note. With {@code withLog}, it also lists the log day's entries
     * as they stand, and those removed, so the assistant can tell a new entry from more of one
     * already there (FR-FOOD-10) without a call to read the day first, and doesn't go by what the
     * conversation says about entries since changed or removed in the app. With a {@code warning}, it says a prompt to seek care
     * is showing (FR-COACH-09).
     */
    private void appendNow(
            UUID userId,
            UUID conversationId,
            Turn turn,
            JsonNode screen,
            Sent sent,
            boolean withLog,
            Optional<Warning> warning) {
        Instant at = clock.instant();
        String now = prompts.now(at, turn.zone(), turn.day(), turn.dayStatus(), screen);
        if (sent.saidAt() != null && sent.saidAt().isBefore(at.minus(LATE))) {
            now += " " + prompts.queued(sent.saidAt(), turn.zone());
        }
        if (warning.isPresent()) {
            now += warning.get().note();
        }
        if (withLog) {
            now += prompts.dayLog(
                    turn.day(),
                    bound(
                            userId,
                            () -> entries.entriesBound(
                                    userId,
                                    turn.day(),
                                    turn.day(),
                                    EnumSet.of(EntryKind.FOOD, EntryKind.ACTIVITY),
                                    true)));
        }
        store.append(
                userId, conversationId, ConversationMessage.Role.SYSTEM, MessageParam.ofSystem(now), null, null, null);
    }

    /**
     * A warning sign in what the person wrote in the Log chat (FR-COACH-09): the prompt to seek
     * care that the app shows, and the note that tells Claude it's showing.
     */
    private record Warning(AgentEvent event, String note) {}

    private Optional<Warning> warning(String task, String text) {
        if (!ConversationStore.IN_THE_LOG_CHAT.contains(task)) {
            return Optional.empty();
        }
        List<RedFlags.Sign> signs = redFlags.scan(text);
        return redFlags.alert(signs)
                .map(alert -> new Warning(AgentEvent.alert(alert), WARNING_SIGNS.formatted(RedFlags.names(signs))));
    }

    /** The events kept with what the person said: the prompt to seek care first, if there is one. */
    private static List<AgentEvent> withWarning(Optional<Warning> warning, List<AgentEvent> events) {
        if (warning.isEmpty()) {
            return events;
        }
        List<AgentEvent> all = new ArrayList<>();
        all.add(warning.get().event());
        all.addAll(events);
        return all;
    }

    private boolean pauses(String task, ToolUseBlock call) {
        return tools.find(task, call.name()).map(t -> t instanceof PausingTool).orElse(false);
    }

    private static List<ContentBlockParam> pendingResults(Pending pending) {
        return pending.results().stream()
                .map(r -> toolResult(r.toolUseId(), r.content(), r.error()))
                .toList();
    }

    private static ContentBlockParam toolResult(String toolUseId, String content, boolean error) {
        return ContentBlockParam.ofToolResult(ToolResultBlockParam.builder()
                .toolUseId(toolUseId)
                .content(content)
                .isError(error)
                .build());
    }

    private JsonNode input(ToolUseBlock call) {
        try {
            return json.readTree(SDK_JSON.writeValueAsString(call._input()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return json.createObjectNode();
        }
    }

    /** What a turn needs to know: the task's settings, the person's timezone and current day. */
    private record Turn(TaskSettings settings, ZoneId zone, LocalDate day, String dayStatus) {}

    private Turn context(UUID userId, String task) {
        return bound(userId, () -> {
            if (!consents.isCurrent(userId, ConsentKind.AI_PROCESSING)) {
                throw Problems.of(HttpStatus.FORBIDDEN, "AI features are off because AI processing isn't agreed to.");
            }
            TaskSettings s;
            try {
                s = settings.settings(userId, task);
            } catch (IllegalArgumentException e) {
                throw Problems.notFound("No such task");
            }
            if (!s.enabled()) {
                throw Problems.conflict("That AI task is turned off in your settings.");
            }
            ZoneId zone = ZoneId.of(users.findById(userId).orElseThrow().getTimezone());
            LocalDate day = entries.currentDay(userId);
            String status = days.statuses(userId, day, day).get(day).name();
            return new Turn(s, zone, day, status);
        });
    }

    private <T> T bound(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }
}
