package app.relentless.ai;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

/** Request and response shapes for {@code /api/v1/ai} (FR-AI-01, FR-AI-04, FR-SET-03). */
public final class AiSettingsApi {

    private AiSettingsApi() {}

    /**
     * A model in the catalogue.
     *
     * @param inputUsdPerMTok US$ per million input tokens; the other prices likewise
     */
    @Schema(name = "AiModel")
    public record ModelView(
            String id,
            String label,
            BigDecimal inputUsdPerMTok,
            BigDecimal outputUsdPerMTok,
            BigDecimal cacheWriteUsdPerMTok,
            BigDecimal cacheReadUsdPerMTok,
            boolean images,
            List<String> efforts) {}

    @Schema(name = "AiModelsResponse")
    public record ModelsResponse(List<ModelView> models) {}

    /**
     * A task's settings in effect, and which of them you changed.
     *
     * @param escalation null for none
     * @param contextScope the section types it receives; null when each section's own task scope decides
     * @param changed the keys you changed from the defaults
     */
    @Schema(name = "AiTaskSettings")
    public record TaskSettingsView(
            String task,
            String description,
            String model,
            String effort,
            @Schema(nullable = true) String escalation,
            int maxOutputTokens,
            int timeoutSeconds,
            boolean enabled,
            @Schema(nullable = true) List<String> contextScope,
            List<String> changed) {}

    @Schema(name = "AiTasksResponse")
    public record TasksResponse(List<TaskSettingsView> tasks) {}
}
