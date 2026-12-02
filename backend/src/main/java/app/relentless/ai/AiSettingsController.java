package app.relentless.ai;

import app.relentless.ai.simulated.SimulatedAiProperties;
import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/ai")
@Tag(name = "AI settings", description = "The model catalogue and each task's settings (FR-AI-01, FR-AI-04)")
class AiSettingsController {

    private final AiSettingsService settings;
    private final boolean simulated;

    AiSettingsController(AiSettingsService settings, SimulatedAiProperties ai) {
        this.settings = settings;
        this.simulated = ai.gateway() == SimulatedAiProperties.Gateway.SIMULATED;
    }

    /**
     * @param simulated Claude isn't called in this environment: answers are canned and cost nothing,
     *     and the app says so on every screen (TEST-STRATEGY §4.2)
     */
    record AiStatus(boolean simulated) {}

    @GetMapping("/status")
    @Operation(operationId = "getAiStatus", summary = "Whether Claude is real or simulated here")
    AiStatus status() {
        return new AiStatus(simulated);
    }

    @GetMapping("/models")
    @Operation(operationId = "getAiModels", summary = "The models tasks can use, with their prices")
    AiSettingsApi.ModelsResponse models() {
        return settings.models();
    }

    @GetMapping("/tasks")
    @Operation(operationId = "getAiTasks", summary = "Each AI task's settings")
    AiSettingsApi.TasksResponse tasks(CurrentUser user) {
        return settings.list(user.id());
    }

    @PatchMapping("/tasks/{task}")
    @Operation(
            operationId = "updateAiTask",
            summary = "Change a task's settings",
            description = "A JSON merge patch of model, effort, escalation (\"none\" for none), maxOutputTokens,"
                    + " timeoutSeconds, enabled and contextScope. null puts a setting back to its default.")
    AiSettingsApi.TaskSettingsView update(
            CurrentUser user, @PathVariable String task, @RequestBody Map<String, JsonNode> changes) {
        return settings.update(user.id(), task, changes);
    }
}
