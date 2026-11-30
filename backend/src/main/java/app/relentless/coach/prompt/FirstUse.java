package app.relentless.coach.prompt;

import app.relentless.coach.CoachTaskSettings;
import app.relentless.logging.EntryService;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * When the user started using the app (FR-BACK-07), so the coach never treats the time before it as
 * missed days or asks what happened then. Entries dated earlier were added afterwards, from memory or
 * an import, and don't move it.
 */
@Component
class FirstUse implements PromptContributor {

    private final EntryService entries;

    FirstUse(EntryService entries) {
        this.entries = entries;
    }

    @Override
    public Optional<String> block(UUID userId, CoachTaskSettings task, LocalDate today) {
        return Optional.of(entries.firstUseDay(userId)
                .map(FirstUse::started)
                .orElse("<started>The user hasn't logged anything yet, so no earlier day counts as missed.</started>"));
    }

    static String started(LocalDate day) {
        return "<started>The user started logging on " + day + ". Days before that have nothing logged because they"
                + " weren't using the app yet, not because they skipped them: never call them gaps or missed days,"
                + " and don't ask what happened then. Entries dated before it were added later, from memory or an"
                + " import.</started>";
    }
}
