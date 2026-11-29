package app.relentless.ai;

import app.relentless.context.ContextApi;
import app.relentless.context.ContextService;
import app.relentless.context.SectionStatus;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Context sections for prompts, through {@link ContextService#forPrompt}: decrypted there, with
 * the read audited with the app as the actor (SPEC §9.2). A section is included when it's active,
 * has text, applies on the date, and is in the task's scope.
 */
@Component
class ContextSectionSource implements ContextSource {

    private final ContextService context;

    ContextSectionSource(ContextService context) {
        this.context = context;
    }

    @Override
    public List<ContextBlock> sectionsFor(UUID userId, String task, List<String> scope, LocalDate date) {
        return context.forPrompt(userId).stream()
                .filter(s -> s.status() == SectionStatus.ACTIVE && !s.bodyMd().isEmpty())
                .filter(s -> s.validFrom() == null || !s.validFrom().isAfter(date))
                .filter(s -> s.validTo() == null || !s.validTo().isBefore(date))
                .filter(s -> scope == null ? s.taskScope().contains(task) : scope.contains(s.type()))
                .sorted(Comparator.comparing(ContextApi.Section::type))
                .map(s -> new ContextBlock(s.type(), s.title(), s.validFrom(), s.validTo(), s.bodyMd()))
                .toList();
    }
}
