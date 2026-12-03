package app.relentless.coach.tools;

import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;

import app.relentless.money.MoneyCoachData;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The coach's money tools (FR-MON-14, SPEC §6.4): {@code get_money} and {@code get_money_records}. They
 * answer only while Money and Coach can see your money are on (FR-MON-15), with figures worked out by
 * code, so the coach reports and explains and never works a figure out itself.
 */
@Configuration(proxyBeanMethods = false)
class MoneyCoachTools {

    static final String WINDOW =
            "null for this money month, or last:N, month:YYYY-MM, range:FROM..TO," + " since:YYYY-MM-DD or all";

    @Bean
    CoachTool getMoneyCoachTool(MoneyCoachData data, JsonMapper json) {
        return tool(
                "get_money",
                "The person's money for a window, worked out by code: spent, money in, saved and uncategorised,"
                        + " spending by category, and each account's balance and the day its records are complete"
                        + " to. judgedTo is the last day every account is complete for: figures after it are"
                        + " incomplete, so never read missing days as no spending, and name the accounts in"
                        + " notCoveredToTheEnd. Amounts are in the currency given. Budgets and saving goals are in"
                        + " get_goal_progress. available false means Money is off or not shared with you.",
                object(properties(prop("window", nullableString(WINDOW))), List.of("window")),
                json,
                call -> data.figures(call.userId(), text(call.input(), "window")));
    }

    @Bean
    CoachTool getMoneyRecordsCoachTool(MoneyCoachData data, JsonMapper json) {
        return tool(
                "get_money_records",
                "The person's money records for a window, newest first: date, amount (negative is money out),"
                        + " cleaned description, category and whether it's confirmed, and the account. Narrow"
                        + " it to one category by name, or to records whose description holds some words. Records"
                        + " from a bank feed aren't shown (fromBankFeedsLeftOut counts them), though get_money's"
                        + " figures include them. available false means Money is off or not shared with you.",
                object(
                        properties(
                                prop("window", nullableString(WINDOW)),
                                prop("category", nullableString("A category's name, or null for all")),
                                prop("query", nullableString("Words in the description, or null"))),
                        List.of("window", "category", "query")),
                json,
                call -> data.records(
                        call.userId(),
                        text(call.input(), "window"),
                        text(call.input(), "category"),
                        text(call.input(), "query")));
    }

    private static CoachTool tool(
            String name,
            String description,
            Map<String, Object> schema,
            JsonMapper json,
            Function<ToolCall, Object> run) {
        return new CoachTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return description;
            }

            @Override
            public Map<String, Object> inputSchema() {
                return schema;
            }

            @Override
            public boolean citable() {
                return true;
            }

            @Override
            public ToolResult call(ToolCall call) {
                try {
                    return ToolResult.ok(json.valueToTree(run.apply(call)));
                } catch (IllegalArgumentException e) {
                    return ToolResult.error(json.createObjectNode().put("error", e.getMessage()));
                }
            }
        };
    }

    private static @Nullable String text(JsonNode input, String field) {
        JsonNode node = input.get(field);
        return node == null || node.isNull() ? null : node.asString(null);
    }
}
