package app.relentless.context;

import app.relentless.common.db.RowLevelSecurity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * A user's context: the sections that tell the coach who they are (FR-CTX-01, FR-CTX-02). Reading
 * only, for now; the editor, versions and the interview build on this.
 */
@Service
public class ContextService {

    private final ContextSectionRepository sections;
    private final SectionTemplates templates;
    private final RowLevelSecurity rowLevelSecurity;

    ContextService(ContextSectionRepository sections, SectionTemplates templates, RowLevelSecurity rowLevelSecurity) {
        this.sections = sections;
        this.templates = templates;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    /** Every section the user has, after adding an empty one for each default type they lack. */
    @Transactional
    public ContextApi.SectionsResponse list(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        List<ContextSection> found = sections.findByUserId(userId);
        if (addMissingDefaults(userId, found)) {
            found = sections.findByUserId(userId);
        }
        return new ContextApi.SectionsResponse(
                found.stream().sorted(displayOrder()).map(this::toApi).toList());
    }

    @Transactional(readOnly = true)
    public ContextApi.Section get(UUID userId, UUID sectionId) {
        rowLevelSecurity.bindUser(userId);
        return sections.findByIdAndUserId(sectionId, userId)
                .map(this::toApi)
                .orElseThrow(() -> new ErrorResponseException(
                        HttpStatus.NOT_FOUND,
                        ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "No such section"),
                        null));
    }

    private boolean addMissingDefaults(UUID userId, List<ContextSection> existing) {
        Set<String> present = existing.stream().map(ContextSection::getType).collect(Collectors.toSet());
        List<SectionTemplate> missing = templates.all().stream()
                .filter(template -> !present.contains(template.type()))
                .toList();
        for (SectionTemplate template : missing) {
            sections.insertIfMissing(
                    UUID.randomUUID(), userId, template.type(), template.title(), String.join(",", template.tasks()));
        }
        return !missing.isEmpty();
    }

    /** Default types in the order of the templates file, then the user's own types by title. */
    private Comparator<ContextSection> displayOrder() {
        List<String> defaultOrder = new ArrayList<>();
        templates.all().forEach(template -> defaultOrder.add(template.type()));
        return Comparator.comparingInt((ContextSection section) -> {
                    int position = defaultOrder.indexOf(section.getType());
                    return position >= 0 ? position : Integer.MAX_VALUE;
                })
                .thenComparing(ContextSection::getTitle);
    }

    private ContextApi.Section toApi(ContextSection section) {
        return new ContextApi.Section(
                section.getId(),
                section.getType(),
                section.getTitle(),
                templates.find(section.getType()).map(SectionTemplate::covers).orElse(null),
                section.getBodyMd(),
                section.getStatus(),
                section.getValidFrom(),
                section.getValidTo(),
                section.getTaskScope(),
                section.getVersion(),
                section.getUpdatedAt());
    }
}
