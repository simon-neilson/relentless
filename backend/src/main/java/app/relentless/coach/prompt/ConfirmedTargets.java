package app.relentless.coach.prompt;

import app.relentless.coach.CoachTaskSettings;
import app.relentless.context.targets.TargetService;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * The user's confirmed derived targets (FR-CTX-06), after their context in the coach's prompt (SPEC
 * §6.3), so a report can measure against them. Only targets that apply today are listed.
 */
@Component
class ConfirmedTargets implements PromptContributor {

    private final TargetService targets;

    ConfirmedTargets(TargetService targets) {
        this.targets = targets;
    }

    @Override
    public Optional<String> block(UUID userId, CoachTaskSettings task, LocalDate today) {
        List<String> lines = targets.confirmedLines(userId, today);
        if (lines.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(lines.stream()
                .map(line -> "- " + PromptAssembler.escapeBody(line))
                .collect(Collectors.joining(
                        "\n", "<targets note=\"Confirmed by the user; measure against these.\">\n", "\n</targets>")));
    }
}
