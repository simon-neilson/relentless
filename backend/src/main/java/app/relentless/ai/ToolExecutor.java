package app.relentless.ai;

import app.relentless.ai.ConversationStore.Pending;
import app.relentless.ai.ConversationStore.PendingResult;
import app.relentless.ai.ConversationStore.Snapshot;
import app.relentless.common.db.RowLevelSecurity;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.ToolResultBlockParam;
import com.anthropic.models.messages.ToolUseBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs the tool calls in one of Claude's answers (§6.6): each in its own transaction bound to the
 * person, questions and confirmations last and one at a time, and the results put in the form the
 * next request carries.
 */
@Component
final class ToolExecutor {

    private static final Logger log = LoggerFactory.getLogger(ToolExecutor.class);
    private static final com.fasterxml.jackson.databind.json.JsonMapper SDK_JSON = ObjectMappers.jsonMapper();

    private final ToolRegistry tools;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;

    ToolExecutor(
            ToolRegistry tools, RowLevelSecurity rowLevelSecurity, TransactionTemplate transactions, JsonMapper json) {
        this.tools = tools;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
    }

    /**
     * What a round of tool calls came to.
     *
     * @param results one result for each call, for the next request
     * @param applied what the calls changed, as events the app shows
     * @param pause the question or confirmation the round stopped at, with what was done before it;
     *     null when nothing waits on the person
     * @param escalate a tool asked for the escalation model
     * @param invalid how many calls were turned away as invalid
     * @param reused how many estimates were reused rather than asked for again
     */
    record Round(
            List<ContentBlockParam> results,
            List<AgentEvent> applied,
            @Nullable Pending pause,
            boolean escalate,
            int invalid,
            int reused) {}

    /**
     * Runs the calls, sending what each applies to {@code sink} as it goes.
     *
     * @param model and {@code escalated}: where the turn is, for a question to carry on from
     */
    Round run(
            UUID userId,
            Snapshot conversation,
            ToolCallContext context,
            List<ToolUseBlock> calls,
            String model,
            boolean escalated,
            Consumer<AgentEvent> sink) {
        List<ContentBlockParam> results = new ArrayList<>();
        List<AgentEvent> applied = new ArrayList<>();
        List<ToolUseBlock> ordered = new ArrayList<>(calls);
        ordered.sort((a, b) -> Boolean.compare(pauses(conversation.task(), a), pauses(conversation.task(), b)));
        Pending pause = null;
        boolean escalate = false;
        int invalid = 0;
        int reused = 0;
        for (ToolUseBlock call : ordered) {
            if (pause != null) {
                results.add(toolResult(call.id(), "Ask one question at a time; ask this one after the answer.", true));
                continue;
            }
            JsonNode input = input(call);
            ToolResult result = runOne(userId, conversation, context, call.id(), call.name(), input, false);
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
                        context.screen());
                continue;
            }
            if (result.escalate()) {
                escalate = true;
            }
            if (result.error() && result.content().path("invalid").asBoolean(false)) {
                invalid++;
            }
            result.events().forEach(sink);
            applied.addAll(result.events());
            results.add(toolResult(call.id(), json.writeValueAsString(result.content()), result.error()));
        }
        return new Round(
                results, applied, pause == null ? null : waiting(pause, results, applied), escalate, invalid, reused);
    }

    /** The question with what was done so far, which goes on the chat record with the answer. */
    private static Pending waiting(Pending pause, List<ContentBlockParam> results, List<AgentEvent> applied) {
        List<PendingResult> done = new ArrayList<>();
        for (ContentBlockParam r : results) {
            ToolResultBlockParam t = r.asToolResult();
            done.add(new PendingResult(
                    t.toolUseId(),
                    t.content().map(c -> c.asString()).orElse(""),
                    t.isError().orElse(false)));
        }
        return new Pending(
                pause.toolUseId(),
                pause.toolName(),
                pause.input(),
                pause.question(),
                done,
                applied,
                pause.model(),
                pause.escalated(),
                pause.screen());
    }

    /** Where a turn's tool calls run: the person's day and timezone, and the screen they're on. */
    record ToolCallContext(java.time.LocalDate day, java.time.ZoneId zone, JsonNode screen) {}

    /** Runs one tool call in its own transaction bound to the user (§6.6). */
    ToolResult runOne(
            UUID userId,
            Snapshot conversation,
            ToolCallContext context,
            String toolUseId,
            String name,
            JsonNode input,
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
                context.day(),
                context.zone(),
                context.screen(),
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

    private boolean pauses(String task, ToolUseBlock call) {
        return tools.find(task, call.name()).map(t -> t instanceof PausingTool).orElse(false);
    }

    static List<ContentBlockParam> pendingResults(Pending pending) {
        return pending.results().stream()
                .map(r -> toolResult(r.toolUseId(), r.content(), r.error()))
                .toList();
    }

    static ContentBlockParam toolResult(String toolUseId, String content, boolean error) {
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
}
