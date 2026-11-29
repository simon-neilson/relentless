package app.relentless.coach.prompt;

import app.relentless.coach.CoachTask;
import app.relentless.coach.CoachTaskSettings;
import app.relentless.context.refresh.RefreshApi;
import app.relentless.context.refresh.RefreshService;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Context that may be out of date (FR-CTX-07), in the briefing's and weekly review's prompts, so
 * they can suggest refreshing it, and propose the edit when the data shows what changed.
 */
@Component
class RefreshSuggestions implements PromptContributor {

    private static final Set<CoachTask> TASKS = Set.of(CoachTask.BRIEFING, CoachTask.WEEKLY_REVIEW);

    private final RefreshService refresh;

    RefreshSuggestions(RefreshService refresh) {
        this.refresh = refresh;
    }

    @Override
    public Optional<String> block(UUID userId, CoachTaskSettings task, LocalDate today) {
        if (!TASKS.contains(task.task())) {
            return Optional.empty();
        }
        List<RefreshApi.Suggestion> suggestions = refresh.suggestions(userId).suggestions();
        if (suggestions.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(suggestions.stream()
                .map(s -> "- " + PromptAssembler.escapeBody(s.sectionTitle() + ": " + s.message()))
                .collect(Collectors.joining(
                        "\n",
                        "<refresh note=\"Context that may be out of date. Mention it if it matters today.\">\n",
                        "\n</refresh>")));
    }
}
