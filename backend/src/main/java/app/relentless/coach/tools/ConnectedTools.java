package app.relentless.coach.tools;

import app.relentless.ai.AiTool;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.stats.tools.ReadTool;
import app.relentless.stats.tools.StatsTools;
import app.relentless.sync.GetSyncStatusTool;
import app.relentless.training.TrainingTool;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Other milestones' tools, offered to the coach under the names its stand-ins hold (SPEC §6.4):
 * {@code get_day} and {@code get_entries} from M4's tool registry, {@code get_stats} and {@code
 * get_trend} from the engine (M6), {@code get_sync_status} from device data (M5), and {@code
 * get_exercise_history} from training (M7).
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
            ObjectProvider<StatsTools> stats,
            ObjectProvider<GetSyncStatusTool> syncStatus,
            ObjectProvider<TrainingTool> training,
            RowLevelSecurity rowLevelSecurity,
            PlatformTransactionManager transactionManager,
            JsonMapper json) {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        List<CoachTool> found = new ArrayList<>();
        for (CoachTool standIn : pending.all()) {
            String name = standIn.name();
            boolean citable = standIn.citable();
            aiTools.orderedStream()
                    .filter(tool -> tool.name().equals(name))
                    .findFirst()
                    .ifPresent(tool -> found.add(new FromAiTool(tool, citable, rowLevelSecurity, transactions, json)));
            stats.ifAvailable(engine -> engine.tools().stream()
                    .filter(tool -> tool.name().equals(name))
                    .findFirst()
                    .ifPresent(tool -> found.add(new FromReadTool(tool, citable, json))));
            training.orderedStream()
                    .filter(tool -> tool.name().equals(name))
                    .findFirst()
                    .ifPresent(tool ->
                            found.add(new Connected(name, tool.description(), tool.inputSchema(), citable, call -> {
                                try {
                                    return ToolResult.ok(json.valueToTree(tool.call(call.userId(), call.input())));
                                } catch (IllegalArgumentException e) {
                                    // M7's tools say why, such as an exercise that doesn't exist.
                                    return error(e.getMessage(), json);
                                }
                            })));
            if (name.equals(GetSyncStatusTool.NAME)) {
                syncStatus.ifAvailable(tool -> found.add(new Connected(
                        name,
                        GetSyncStatusTool.DESCRIPTION,
                        schema(json.readTree(GetSyncStatusTool.INPUT_SCHEMA), json),
                        citable,
                        call -> ToolResult.ok(json.valueToTree(tool.call(call.userId()))))));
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

    @SuppressWarnings("unchecked")
    private static Map<String, Object> schema(JsonNode node, JsonMapper json) {
        return json.convertValue(node, Map.class);
    }

    private static ToolResult error(String message, JsonMapper json) {
        return ToolResult.error(json.createObjectNode().put("error", message));
    }

    private record Connected(
            String name,
            String description,
            Map<String, Object> inputSchema,
            boolean citable,
            Function<ToolCall, ToolResult> runner)
            implements CoachTool {

        @Override
        public ToolResult call(ToolCall call) {
            return runner.apply(call);
        }
    }

    /** One of M4's tools. Its contract: run it in a transaction bound to the user (§6.6). */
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

    /** One of the engine's read tools (M6). It runs in a transaction of its own. */
    private record FromReadTool(ReadTool tool, boolean citable, JsonMapper json) implements CoachTool {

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
            return schema(tool.inputSchema(), json);
        }

        @Override
        public ToolResult call(ToolCall call) {
            try {
                return ToolResult.ok(tool.call(call.userId(), call.input()));
            } catch (IllegalArgumentException e) {
                // M6's tools say why the input can't be used, so Claude can correct it.
                return error(e.getMessage(), json);
            }
        }
    }
}
