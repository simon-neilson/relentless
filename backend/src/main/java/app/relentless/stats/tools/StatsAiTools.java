package app.relentless.stats.tools;

import app.relentless.ai.AiTool;
import app.relentless.ai.ReadOnlyTool;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** The engine's {@code get_stats} and {@code get_trend} in the AI core's registry (SPEC §6.4). */
@Configuration(proxyBeanMethods = false)
class StatsAiTools {

    @Bean
    AiTool getStatsAiTool(StatsTools tools, JsonMapper json) {
        return ai(tools, "get_stats", json);
    }

    @Bean
    AiTool getTrendAiTool(StatsTools tools, JsonMapper json) {
        return ai(tools, "get_trend", json);
    }

    @SuppressWarnings("unchecked")
    private static AiTool ai(StatsTools tools, String name, JsonMapper json) {
        ReadTool tool = tools.tools().stream()
                .filter(t -> t.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("The engine has no tool " + name));
        return new ReadOnlyTool(
                tool.name(),
                tool.description(),
                json.convertValue(tool.inputSchema(), Map.class),
                call -> tool.call(call.userId(), call.input()));
    }
}
