package app.relentless.ai;

import app.relentless.ai.ConversationStore.Pending;
import app.relentless.ai.ConversationStore.Snapshot;
import app.relentless.problems.ProblemReports;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.ToolUseBlock;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * The loop at the heart of a turn (SPEC §6.1, §6.6): calls Claude, runs the tools it asks for, and
 * escalates, retries or gives up as {@link TurnPolicy} says. Every call is checked against the budget
 * first and recorded in the usage ledger.
 */
@Component
class AgentRun {

    static final int MAX_STEPS = 12;

    static final String TOO_LONG = "That took too long, so I stopped. Anything already saved is in your history.";

    static final String DECLINED = "I can't help with that one.";

    /** How long a turn waits before asking Claude again after a call that failed for a passing reason. */
    static final Duration RETRY_PAUSE = Duration.ofSeconds(1);

    private static final Logger log = LoggerFactory.getLogger(AgentLoop.class);

    private final AiGateway claude;
    private final ConversationStore store;
    private final ClaudeRequests requests;
    private final ToolExecutor executor;
    private final TurnSetup setup;
    private final ObjectProvider<BudgetGuard> budget;
    private final ObjectProvider<ProblemReports> problems;
    private final Clock clock;

    AgentRun(
            AiGateway claude,
            ConversationStore store,
            ClaudeRequests requests,
            ToolExecutor executor,
            TurnSetup setup,
            ObjectProvider<BudgetGuard> budget,
            ObjectProvider<ProblemReports> problems,
            Clock clock) {
        this.claude = claude;
        this.store = store;
        this.requests = requests;
        this.executor = executor;
        this.setup = setup;
        this.budget = budget;
        this.problems = problems;
        this.clock = clock;
    }

    /** Calls Claude and runs the tools it asks for until it ends its turn, pauses, or the turn gives up. */
    void run(
            UUID userId,
            Snapshot conversation,
            TurnSetup.Turn turn,
            String startModel,
            boolean startEscalated,
            JsonNode screen,
            Consumer<AgentEvent> sink) {
        TaskSettings s = turn.settings();
        Instant deadline = clock.instant().plusSeconds(s.timeoutSeconds());
        TurnPolicy policy = new TurnPolicy(startModel, startEscalated, s.escalation());
        List<com.anthropic.models.messages.TextBlockParam> system = setup.system(userId, s, turn.day());

        for (int step = 0; step < MAX_STEPS; step++) {
            Duration left = Duration.between(clock.instant(), deadline);
            if (left.isNegative() || left.isZero()) {
                finish(userId, conversation.id(), TOO_LONG, sink);
                return;
            }
            budget.ifAvailable(guard -> guard.check(userId));
            String model = policy.model();
            Message response;
            long started = System.nanoTime();
            boolean[] streamedAny = {false};
            try {
                MessageCreateParams request = requests.params(
                        s, model, system, requests.withPhotos(userId, store.history(userId, conversation.id())));
                // Text streams as it's written (NFR-UX-02), except on models with Anthropic's server-side
                // fallback: a stream refused part-way carries the partial and a fallback block that the
                // history would have to echo specially, while a plain call leaves the partial out.
                if (requests.serverFallback(model)) {
                    response = claude.create(new AiCall(userId, s.task()), request, left);
                } else {
                    response = claude.stream(new AiCall(userId, s.task()), request, left, text -> {
                        streamedAny[0] = true;
                        sink.accept(AgentEvent.delta(text));
                    });
                }
            } catch (PersonalAiException e) {
                log.warn(
                        "Claude call failed for conversation {} on {}: {}",
                        conversation.id(),
                        model,
                        ClaudeFailures.describe(e));
                // The person's own AI says what failed and what to do, naming their provider (FR-OWN-05).
                finish(userId, conversation.id(), e.getMessage(), sink);
                return;
            } catch (RuntimeException e) {
                // A failed call wrote nothing, so asking again can't log anything twice (§6.6). The
                // SDK retries a failed request before any of the answer arrives; a stream cut off or
                // overloaded part-way isn't, and is asked once more here. After that, the task's
                // escalation model gets a go before the turn gives up (FR-AI-03).
                String cause = ClaudeFailures.describe(e);
                log.warn("Claude call failed for conversation {} on {}: {}", conversation.id(), model, cause);
                if (streamedAny[0]) {
                    // What streamed came from a call that failed: it isn't the reply.
                    sink.accept(AgentEvent.reset());
                }
                switch (policy.afterFailedCall(ClaudeFailures.passing(e))) {
                    case RETRY -> pause();
                    case ESCALATE -> {
                        log.info("Escalating conversation {} from {} after a failed call", conversation.id(), model);
                        sink.accept(AgentEvent.status("escalated"));
                    }
                    default -> {
                        failed(userId, s.task(), ClaudeFailures.cause(e));
                        finish(userId, conversation.id(), AgentLoop.FAILED, sink);
                        return;
                    }
                }
                continue;
            }
            boolean streamed = streamedAny[0];
            long latencyMs = (System.nanoTime() - started) / 1_000_000;
            StopReason stop = response.stopReason().orElse(StopReason.END_TURN);
            int reused = 0;

            // A refusal or a cut-off answer isn't kept: the request is retried once on the escalation model.
            if (TurnPolicy.unkept(stop)) {
                requests.record(userId, conversation, s, model, response, latencyMs, policy.escalated(), 0);
                TurnPolicy.Next next = policy.afterUnkeptAnswer(stop);
                if (next == TurnPolicy.Next.ESCALATE) {
                    log.info("Escalating conversation {} from {} after {}", conversation.id(), model, stop);
                    // "escalated" also tells the app to drop the text streamed so far.
                    sink.accept(AgentEvent.status("escalated"));
                    continue;
                }
                if (next == TurnPolicy.Next.FAIL) {
                    failed(userId, s.task(), "answer cut off · " + stop);
                }
                finish(userId, conversation.id(), next == TurnPolicy.Next.DECLINE ? DECLINED : AgentLoop.FAILED, sink);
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
                requests.record(userId, conversation, s, model, response, latencyMs, policy.escalated(), 0);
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
            ToolExecutor.Round round =
                    executor.run(userId, conversation, turn.tools(screen), calls, model, policy.escalated(), sink);
            requests.record(userId, conversation, s, model, response, latencyMs, policy.escalated(), round.reused());

            Pending pause = round.pause();
            if (pause != null) {
                store.setState(userId, conversation.id(), Conversation.Status.WAITING, pause);
                sink.accept(AgentEvent.question(pause.question()));
                sink.accept(AgentEvent.done("WAITING"));
                return;
            }

            store.append(
                    userId,
                    conversation.id(),
                    ConversationMessage.Role.USER,
                    MessageParam.ofUserOfContentBlockParams(round.results()),
                    null,
                    round.applied(),
                    null);
            if (policy.afterTools(round.escalate(), round.invalid())) {
                log.info("Escalating conversation {} from {}", conversation.id(), model);
                sink.accept(AgentEvent.status("escalated"));
            }
        }
        finish(userId, conversation.id(), TOO_LONG, sink);
    }

    /** Whether the model reads photos. */
    boolean readsPhotos(String model) {
        return requests.readsPhotos(model);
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
}
