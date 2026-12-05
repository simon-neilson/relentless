package app.relentless.ai;

import app.relentless.ai.ConversationStore.Pending;
import app.relentless.ai.ConversationStore.Snapshot;
import app.relentless.common.web.Problems;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.MessageParam;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A turn that continues one paused on a question or a confirmation: the answer becomes the tool's
 * result, a confirmed change is made, and the loop goes on (SPEC §6.1).
 */
@Component
class AnswerTurns {

    private final ConversationStore store;
    private final TurnSetup setup;
    private final TurnNotes notes;
    private final ToolExecutor executor;
    private final AgentRun runner;
    private final JsonMapper json;

    AnswerTurns(
            ConversationStore store,
            TurnSetup setup,
            TurnNotes notes,
            ToolExecutor executor,
            AgentRun runner,
            JsonMapper json) {
        this.store = store;
        this.setup = setup;
        this.notes = notes;
        this.executor = executor;
        this.runner = runner;
        this.json = json;
    }

    /** Continues a paused turn with the person's answer, or their confirmation. */
    void run(UUID userId, UUID conversationId, ConversationsApi.AnswerRequest answer, Consumer<AgentEvent> sink) {
        Snapshot conversation = store.load(userId, conversationId);
        Pending pending = conversation.pending();
        if (conversation.status() != Conversation.Status.WAITING || pending == null) {
            throw Problems.conflict("Nothing is waiting for an answer.");
        }
        if (!pending.toolUseId().equals(answer.toolUseId())) {
            throw Problems.conflict("That question has already been answered.");
        }
        TurnSetup.Turn turn = setup.of(userId, conversation.task());
        List<ContentBlockParam> content = new ArrayList<>(ToolExecutor.pendingResults(pending));
        List<AgentEvent> events = new ArrayList<>(pending.events());
        Optional<TurnNotes.Warning> warning = Optional.empty();
        String display;
        if ("confirm".equals(pending.question().type())) {
            if (Boolean.TRUE.equals(answer.confirmed())) {
                ToolResult result = executor.runOne(
                        userId,
                        conversation,
                        turn.tools(pending.screen()),
                        pending.toolUseId(),
                        pending.toolName(),
                        pending.input(),
                        true);
                events.addAll(result.events());
                events.forEach(sink);
                content.add(ToolExecutor.toolResult(
                        pending.toolUseId(), json.writeValueAsString(result.content()), result.error()));
                display = "Confirmed";
            } else {
                content.add(ToolExecutor.toolResult(
                        pending.toolUseId(), "The person cancelled. Nothing was changed.", false));
                display = "Cancelled";
            }
        } else if (Boolean.TRUE.equals(answer.skipped())) {
            content.add(ToolExecutor.toolResult(pending.toolUseId(), "The person skipped this question.", false));
            display = "Skipped";
        } else {
            JsonNode value = answer.value() == null ? json.nullNode() : answer.value();
            content.add(ToolExecutor.toolResult(
                    pending.toolUseId(), json.writeValueAsString(java.util.Map.of("answer", value)), false));
            display = value.isString() ? value.asString() : value.toString();
            if (value.isString()) {
                // An answer in the person's own words is typed in Log too.
                warning = notes.warning(conversation.task(), display);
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
        notes.append(userId, conversationId, turn, pending.screen(), AgentLoop.Sent.NOW, false, warning);
        runner.run(userId, conversation, turn, pending.model(), pending.escalated(), pending.screen(), sink);
    }
}
