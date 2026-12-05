package app.relentless.ai;

import app.relentless.ai.ConversationStore.Pending;
import app.relentless.ai.ConversationStore.Snapshot;
import app.relentless.common.web.Problems;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.TextBlockParam;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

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
 *
 * <p>This class takes the person's messages, photos and answers in. {@link TurnSetup} and {@link
 * TurnNotes} prepare a turn, {@link AgentRun} runs the loop with {@link ClaudeRequests} and {@link
 * ToolExecutor}, and {@link AnswerTurns} continues a paused one.
 */
@Service
public class AgentLoop {

    private static final Logger log = LoggerFactory.getLogger(AgentLoop.class);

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

    private final ConversationStore store;
    private final TurnSetup setup;
    private final TurnNotes notes;
    private final List<InputShortcut> shortcuts;
    private final AgentRun runner;
    private final AnswerTurns answers;
    private final ObjectProvider<BudgetGuard> budget;
    private final Clock clock;

    AgentLoop(
            ConversationStore store,
            TurnSetup setup,
            TurnNotes notes,
            List<InputShortcut> shortcuts,
            AgentRun runner,
            AnswerTurns answers,
            ObjectProvider<BudgetGuard> budget,
            Clock clock) {
        this.store = store;
        this.setup = setup;
        this.notes = notes;
        this.shortcuts = List.copyOf(shortcuts);
        this.runner = runner;
        this.answers = answers;
        this.budget = budget;
        this.clock = clock;
    }

    // --- Starting ---

    /** The conversation for a task: today's open one, or a new one (§6.5). */
    public UUID start(UUID userId, String task, boolean fresh) {
        TurnSetup.Turn turn = setup.of(userId, task);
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
        setup.of(userId, conversation.task());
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
        TurnSetup.Turn turn = setup.of(userId, conversation.task());
        Optional<TurnNotes.Warning> warning = notes.warning(conversation.task(), text);
        List<ContentBlockParam> content = new ArrayList<>();
        List<AgentEvent> pendingEvents = List.of();
        Pending pending = conversation.pending();
        if (pending != null) {
            // The person wrote instead of answering: close the open tool calls first.
            content.addAll(ToolExecutor.pendingResults(pending));
            content.add(
                    ToolExecutor.toolResult(pending.toolUseId(), "The person didn't answer and wrote instead.", false));
            store.setState(userId, conversationId, Conversation.Status.ACTIVE, null);
            pendingEvents = pending.events();
        }
        // The prompt to seek care shows before anything else, and stays on the chat record.
        warning.ifPresent(w -> sink.accept(w.event()));
        if (pending == null) {
            Optional<InputShortcut.Handled> handled = setup.bound(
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
                        TurnNotes.withWarning(warning, handled.get().events()),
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
                TurnNotes.withWarning(warning, pendingEvents),
                null);
        notes.append(userId, conversationId, turn, screen, sent, DAY_LOG_TASKS.contains(conversation.task()), warning);
        runner.run(userId, conversation, turn, turn.settings().model(), false, screen, sink);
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
        TurnSetup.Turn turn = setup.of(userId, conversation.task());
        if (!runner.readsPhotos(turn.settings().model())) {
            throw Problems.conflict("This task's model doesn't read photos. Choose another in AI settings.");
        }
        if (conversation.pending() != null) {
            throw Problems.conflict("Answer the question first.");
        }
        Optional<TurnNotes.Warning> warning = notes.warning(conversation.task(), text);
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
                TurnNotes.withWarning(warning, List.of()),
                null);
        notes.append(userId, conversationId, turn, screen, sent, false, warning);
        runner.run(userId, conversation, turn, turn.settings().model(), false, screen, sink);
    }

    /** Continues a paused turn with the person's answer, or their confirmation. */
    public void answer(
            UUID userId, UUID conversationId, ConversationsApi.AnswerRequest answer, Consumer<AgentEvent> sink) {
        exclusive(conversationId, () -> answers.run(userId, conversationId, answer, sink));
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
}
