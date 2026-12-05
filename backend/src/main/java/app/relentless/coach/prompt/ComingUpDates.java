package app.relentless.coach.prompt;

import app.relentless.calendar.CalendarFeedService;
import app.relentless.coach.CoachTask;
import app.relentless.coach.CoachTaskSettings;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * What's coming up from the person's calendar feeds (FR-SRC-08), so the coach can suggest sessions
 * before a test or a deadline. Dates only: none is a session, and nothing is logged for one (FR-TRN-45).
 */
@Component
class ComingUpDates implements PromptContributor {

    private static final Set<CoachTask> TASKS = Set.of(CoachTask.BRIEFING, CoachTask.WEEKLY_REVIEW, CoachTask.ASK);

    private final CalendarFeedService calendar;

    ComingUpDates(CalendarFeedService calendar) {
        this.calendar = calendar;
    }

    @Override
    public Optional<String> block(UUID userId, CoachTaskSettings task, LocalDate today) {
        if (!TASKS.contains(task.task())) {
            return Optional.empty();
        }
        List<String> lines = calendar.coachLines(userId, today);
        if (lines.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(lines.stream()
                .map(line -> "- " + PromptAssembler.escapeBody(line))
                .collect(Collectors.joining(
                        "\n",
                        "<coming_up note=\"Dates from calendars the person subscribes to. Plan around them and"
                                + " suggest sessions before one if it helps; propose, never log. None is a session,"
                                + " and one passing means nothing was or wasn't done.\">\n",
                        "\n</coming_up>")));
    }
}
