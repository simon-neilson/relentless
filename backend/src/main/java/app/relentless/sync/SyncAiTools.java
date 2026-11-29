package app.relentless.sync;

import app.relentless.ai.AiTool;
import app.relentless.ai.ReadOnlyTool;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** {@code get_sync_status} in the AI core's registry (SPEC §6.4). */
@Configuration(proxyBeanMethods = false)
class SyncAiTools {

    @Bean
    @SuppressWarnings("unchecked")
    AiTool getSyncStatusAiTool(GetSyncStatusTool tool, JsonMapper json) {
        return new ReadOnlyTool(
                GetSyncStatusTool.NAME,
                GetSyncStatusTool.DESCRIPTION,
                json.readValue(GetSyncStatusTool.INPUT_SCHEMA, Map.class),
                call -> json.valueToTree(tool.call(call.userId())));
    }
}
