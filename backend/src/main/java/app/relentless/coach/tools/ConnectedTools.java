package app.relentless.coach.tools;

import app.relentless.ai.AiTool;
import app.relentless.common.db.RowLevelSecurity;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The real tools behind the coach's stand-ins (SPEC §6.4), from the AI core's registry: {@code
 * get_day} and {@code get_entries}, the engine's {@code get_stats} and {@code get_trend}, training's
 * {@code get_program}, {@code get_session}, {@code compare_sessions} and {@code
 * get_exercise_history}, and {@code get_sync_status}.
 *
 * <p>Each takes over from its stand-in in {@code coach/pending-tools.yml}, and is citable when the
 * stand-in is, so its figures get a reference (FR-COACH-06). A {@link CoachTool} bean of the same
 * name, such as a test fixture, takes precedence.
 */
@Component
public final class ConnectedTools {

    private static final Logger log = LoggerFactory.getLogger(ConnectedTools.class);

    private final List<CoachTool> tools;

    @Autowired
    ConnectedTools(
            PendingTools pending,
            ObjectProvider<AiTool> aiTools,
            RowLevelSecurity rowLevelSecurity,
            PlatformTransactionManager transactionManager,
            JsonMapper json) {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        Map<String, AiTool> byName = new java.util.HashMap<>();
        aiTools.orderedStream().forEach(tool -> byName.putIfAbsent(tool.name(), tool));
        List<CoachTool> found = new ArrayList<>();
        for (CoachTool standIn : pending.all()) {
            AiTool tool = byName.get(standIn.name());
            if (tool != null) {
                found.add(new FromAiTool(
                        tool, pending.citableWhenConnected(standIn.name()), rowLevelSecurity, transactions, json));
            }
        }
        this.tools = List.copyOf(found);
        log.info(
                "Coach tools connected: {}", tools.stream().map(CoachTool::name).toList());
    }

    private ConnectedTools(List<CoachTool> tools) {
        this.tools = tools;
    }

    /** The given tools, for unit tests that build a toolbox without Spring. */
    static ConnectedTools of(List<CoachTool> tools) {
        return new ConnectedTools(List.copyOf(tools));
    }

    List<CoachTool> all() {
        return tools;
    }

    private static ToolResult error(String message, JsonMapper json) {
        return ToolResult.error(json.createObjectNode().put("error", message));
    }

    /** A registry tool. Its contract: run it in a transaction bound to the user (§6.6). */
    private record FromAiTool(
            AiTool tool,
            boolean citable,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json)
            implements CoachTool {

        @Override
        public String name() {
            return tool.name();
        }

        @Override
        public String description() {
            return tool.description();
        }

        @Override
        public Map<String, Object> inputSchema() {
            return tool.inputSchema();
        }

        @Override
        public ToolResult call(ToolCall call) {
            app.relentless.ai.ToolResult result;
            try {
                result = transactions.execute(status -> {
                    rowLevelSecurity.bindUser(call.userId());
                    return tool.run(new app.relentless.ai.ToolCall(
                            call.userId(),
                            null,
                            call.task().key(),
                            "coach-" + UUID.randomUUID(),
                            call.input(),
                            call.today(),
                            call.zone(),
                            null,
                            false));
                });
            } catch (ErrorResponseException e) {
                String detail = e.getBody().getDetail();
                return error(detail == null ? "The tool couldn't use that input." : detail, json);
            }
            if (result == null || result.pause() != null) {
                // The coach only reads; a tool that waits on the person isn't for it.
                return error("This tool isn't available to the coach.", json);
            }
            return result.error() ? ToolResult.error(result.content()) : ToolResult.ok(result.content());
        }
    }
}
