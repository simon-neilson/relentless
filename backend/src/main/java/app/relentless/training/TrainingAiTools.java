package app.relentless.training;

import app.relentless.ai.AiTool;
import app.relentless.ai.ReadOnlyTool;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Training's read tools in the AI core's registry (SPEC §6.4). Each call is the user's and reads only. */
@Configuration(proxyBeanMethods = false)
class TrainingAiTools {

    @Bean
    AiTool getProgramAiTool(GetProgramTool tool, JsonMapper json) {
        return ai(tool, json);
    }

    @Bean
    AiTool getSessionAiTool(GetSessionTool tool, JsonMapper json) {
        return ai(tool, json);
    }

    @Bean
    AiTool compareSessionsAiTool(CompareSessionsTool tool, JsonMapper json) {
        return ai(tool, json);
    }

    @Bean
    AiTool getBlockGridAiTool(GetBlockGridTool tool, JsonMapper json) {
        return ai(tool, json);
    }

    @Bean
    AiTool getExerciseHistoryAiTool(GetExerciseHistoryTool tool, JsonMapper json) {
        return ai(tool, json);
    }

    @Bean
    AiTool getMuscleVolumeAiTool(GetMuscleVolumeTool tool, JsonMapper json) {
        return ai(tool, json);
    }

    static AiTool ai(TrainingTool tool, JsonMapper json) {
        return new ReadOnlyTool(
                tool.name(),
                tool.description(),
                tool.inputSchema(),
                call -> json.valueToTree(tool.call(call.userId(), call.input())));
    }
}
