package app.relentless.training;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings for the training feature ({@code relentless.training}).
 *
 * @param proposalModel the Claude model that proposes muscles, equipment and weight rules for
 *     imported exercises; imports use Sonnet (SPEC D5)
 */
@Validated
@ConfigurationProperties("relentless.training")
public record TrainingProperties(@NotBlank String proposalModel) {}
