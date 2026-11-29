package app.relentless.context.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The models behind "Your coach" ({@code relentless.context.ai}), with the defaults of SPEC §6.2:
 * Sonnet 5.5 for the interview and Opus 5.5 for reading uploads and deriving targets.
 *
 * <p>INTEGRATION(M4): these become per-user task settings (FR-AI-01) once the AI core is on main;
 * this file then goes.
 *
 * @param tasks settings by task key ({@code interview}, {@code context_extract})
 */
@Validated
@ConfigurationProperties("relentless.context.ai")
public record ContextAiProperties(@NotNull Map<String, @Valid Task> tasks) {

    /**
     * @param model a Claude model id
     * @param effort low, medium, high, xhigh or max
     * @param escalation the model a request is retried on, once, when the first answer is refused,
     *     cut off or not valid (FR-AI-03); empty for none
     */
    public record Task(
            @NotBlank String model,
            @NotBlank String effort,
            String escalation,
            @Positive long maxOutputTokens,
            @NotNull Duration timeout) {}
}
