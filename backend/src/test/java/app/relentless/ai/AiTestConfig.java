package app.relentless.ai;

import app.relentless.ai.usage.RunSpendCap;
import app.relentless.common.web.Problems;
import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import com.anthropic.client.AnthropicClient;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.node.JsonNodeFactory;

/**
 * Replaces Claude with recorded responses (or records them: see {@link RecordedClaude}), and adds a
 * simple write tool and a budget stub for tests.
 */
@TestConfiguration
public class AiTestConfig {

    @Bean
    @Primary
    RecordedClaude recordedClaude(ObjectProvider<AnthropicClient> client, RunSpendCap cap) {
        return new RecordedClaude(client::getObject, cap);
    }

    // Primary over the real budget (coach.usage.BudgetService), so tests pause users directly.
    @Bean
    @Primary
    StubBudget stubBudget() {
        return new StubBudget();
    }

    /** A budget guard that pauses the users it's told to. */
    public static class StubBudget implements BudgetGuard {
        public final Set<UUID> paused = new HashSet<>();

        @Override
        public void check(UUID userId) {
            if (paused.contains(userId)) {
                throw Problems.of(HttpStatus.TOO_MANY_REQUESTS, "AI is paused until next month.");
            }
        }
    }

    /** Logs one food entry through EntryService, the way the real logging tools do. */
    @Bean
    AiTool testLogFoodTool(EntryService entries) {
        return new AiTool() {
            @Override
            public String name() {
                return "test_log_food";
            }

            @Override
            public String description() {
                return "Test tool: log one food.";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return ToolSchemas.object(
                        ToolSchemas.properties(
                                ToolSchemas.prop("description", ToolSchemas.string("What")),
                                ToolSchemas.prop("kcal", ToolSchemas.number("Energy"))),
                        List.of("description", "kcal"));
            }

            @Override
            public Set<String> tasks() {
                return Set.of("assistant");
            }

            @Override
            public ToolResult run(ToolCall call) {
                if (!call.input().path("kcal").isNumber()) {
                    throw Problems.badRequest("kcal must be a number.");
                }
                var result = entries.logBound(
                        call.userId(),
                        List.of(new EntriesApi.EntryInput(
                                EntryKind.FOOD,
                                call.day(),
                                null,
                                call.input().path("description").asString(),
                                null,
                                null,
                                null,
                                new EntriesApi.FoodFields(
                                        null,
                                        null,
                                        null,
                                        call.input().path("kcal").decimalValue(),
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null),
                                null,
                                null)),
                        new ChangeMeta(
                                ChangeOrigin.CHAT, null, call.idempotencyKey(), call.conversationId(), null, null));
                var content = JsonNodeFactory.instance.objectNode();
                content.put("changesetId", result.changesetId().toString());
                return ToolResult.ok(
                        content,
                        AgentEvent.applied(new AgentEvent.Applied(
                                "entries_logged",
                                "Logged " + call.input().path("description").asString(),
                                result.changesetId(),
                                null)));
            }
        };
    }
}
