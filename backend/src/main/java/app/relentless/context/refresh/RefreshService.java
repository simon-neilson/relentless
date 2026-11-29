package app.relentless.context.refresh;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.context.ContextService;
import app.relentless.context.ContextService.SectionRef;
import app.relentless.context.CoverageApi;
import app.relentless.context.CoverageService;
import app.relentless.context.SectionStatus;
import app.relentless.context.UserToday;
import app.relentless.context.refresh.RefreshApi.Reason;
import app.relentless.context.refresh.RefreshApi.Suggestion;
import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetService;
import app.relentless.context.targets.TargetStatus;
import app.relentless.context.targets.TargetsApi;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Suggestions to refresh context (FR-CTX-07): a section past its review interval, a goal date that
 * has passed, an event that has ended, a target date that has gone by. The app shows them on Your
 * coach.
 *
 * <p>INTEGRATION(M8): the briefing and weekly review can mention these, through {@link #suggestionsBound}.
 */
@Service
public class RefreshService {

    private final ContextService context;
    private final CoverageService coverage;
    private final TargetService targets;
    private final UserToday today;
    private final RowLevelSecurity rowLevelSecurity;

    RefreshService(
            ContextService context,
            CoverageService coverage,
            TargetService targets,
            UserToday today,
            RowLevelSecurity rowLevelSecurity) {
        this.context = context;
        this.coverage = coverage;
        this.targets = targets;
        this.today = today;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    @Transactional
    public RefreshApi.RefreshResponse suggestions(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return new RefreshApi.RefreshResponse(suggestionsBound(userId));
    }

    /** For callers already inside a transaction bound to the user. */
    public List<Suggestion> suggestionsBound(UUID userId) {
        LocalDate date = today.dateBound(userId);
        Set<UUID> stale = coverage.staleBound(userId).stream()
                .map(CoverageApi.SectionCoverage::sectionId)
                .collect(Collectors.toSet());
        List<TargetsApi.Target> dated = targets.listBound(userId, null, TargetStatus.CONFIRMED).stream()
                .filter(t -> t.cadence() == TargetCadence.BY_DATE
                        && t.validTo() != null
                        && t.validTo().isBefore(date))
                .toList();
        List<Suggestion> suggestions = new ArrayList<>();
        for (SectionRef section : context.refsBound(userId)) {
            if (section.status() != SectionStatus.ACTIVE) {
                continue;
            }
            if (section.validTo() != null && section.validTo().isBefore(date)) {
                Reason reason = switch (section.type()) {
                    case "goals_phases" -> Reason.GOAL_DATE_PASSED;
                    case "events" -> Reason.EVENT_ENDED;
                    default -> Reason.SECTION_ENDED;
                };
                String message = switch (reason) {
                    case GOAL_DATE_PASSED -> "The goal date has passed. Update your goals or set the next phase.";
                    case EVENT_ENDED -> "This event has ended. Archive it, or note how it went.";
                    default -> "This section's last day has passed. Update its dates or archive it.";
                };
                suggestions.add(
                        new Suggestion(reason, section.id(), section.title(), null, section.validTo(), message));
            } else if (stale.contains(section.id())) {
                suggestions.add(new Suggestion(
                        Reason.REVIEW_DUE,
                        section.id(),
                        section.title(),
                        null,
                        null,
                        "It's been a while. Check this section is still right."));
            }
            for (TargetsApi.Target target : dated) {
                if (target.sectionId().equals(section.id())) {
                    suggestions.add(new Suggestion(
                            Reason.TARGET_DATE_PASSED,
                            section.id(),
                            section.title(),
                            target.id(),
                            target.validTo(),
                            "The date for \"" + target.name() + "\" has passed. Retire it or set a new one."));
                }
            }
        }
        return suggestions;
    }
}
