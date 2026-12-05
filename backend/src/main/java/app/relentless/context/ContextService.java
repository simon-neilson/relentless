package app.relentless.context;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * A user's context: the sections that tell the coach who they are (FR-CTX-01 to FR-CTX-04).
 *
 * <p>Every change makes a new version and keeps a copy of it. Sections of a sensitive type
 * (Health & medical) are stored encrypted, and each time one is decrypted and returned an audit
 * event is recorded (SPEC §9.2).
 */
@Service
public class ContextService {

    /** The name sensitive bodies are encrypted under; see {@link FieldCipher}. */
    private static final String BODY_FIELD = "context_section.body_md";

    /** The title's sealed column: plain SQL adds the default sections (FR-KEY-01). */
    private static final String TITLE_FIELD = "context_section.title";

    private static final int MAX_SECTIONS = 50;
    private static final String CUSTOM_TYPE_PREFIX = "custom_";

    private final ContextSectionRepository sections;
    private final ContextSectionVersionRepository versions;
    private final SectionTemplates templates;
    private final RowLevelSecurity rowLevelSecurity;
    private final FieldCipher cipher;
    private final SealedValues sealed;
    private final ConsentService consents;
    private final AuditService audit;
    private final Clock clock;

    private final org.springframework.context.ApplicationEventPublisher events;

    /**
     * A section's text was changed by the person (FR-CTX-06, D78). Listeners that call Claude act
     * after the change commits.
     */
    public record SectionTextSaved(UUID userId, UUID sectionId) {}

    ContextService(
            ContextSectionRepository sections,
            ContextSectionVersionRepository versions,
            SectionTemplates templates,
            RowLevelSecurity rowLevelSecurity,
            FieldCipher cipher,
            SealedValues sealed,
            ConsentService consents,
            AuditService audit,
            Clock clock,
            org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
        this.sections = sections;
        this.versions = versions;
        this.templates = templates;
        this.rowLevelSecurity = rowLevelSecurity;
        this.cipher = cipher;
        this.sealed = sealed;
        this.consents = consents;
        this.audit = audit;
        this.clock = clock;
    }

    /** Every section the user has, after adding an empty one for each default type they lack. */
    @Transactional
    public ContextApi.SectionsResponse list(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return new ContextApi.SectionsResponse(
                sectionsWithDefaults(userId).stream().map(this::read).toList());
    }

    /**
     * The user's sections in display order, after adding an empty one for each default type they
     * lack. For callers already inside a transaction bound to the user.
     */
    List<ContextSection> sectionsWithDefaults(UUID userId) {
        List<ContextSection> found = sections.findByUserId(userId);
        if (addMissingDefaults(userId, found)) {
            found = sections.findByUserId(userId);
        }
        return found.stream().sorted(displayOrder()).toList();
    }

    /** The sections the user has now, in display order, without adding any. */
    List<ContextSection> existingSections(UUID userId) {
        return sections.findByUserId(userId).stream().sorted(displayOrder()).toList();
    }

    @Transactional
    public ContextApi.Section get(UUID userId, UUID sectionId) {
        rowLevelSecurity.bindUser(userId);
        return read(load(userId, sectionId));
    }

    /**
     * The user's sections with their texts, for building a prompt (SPEC §6.3). No empty defaults are
     * added. When any of them is sensitive and has text, the read is audited once, with the app as the
     * actor, since no person is reading it (SPEC §9.2).
     */
    @Transactional
    public List<ContextApi.Section> forPrompt(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        List<ContextSection> found = existingSections(userId);
        if (found.stream().anyMatch(s -> s.isBodyEncrypted() && !s.getBodyMd().isEmpty())) {
            audit.record(userId, AuditActor.SYSTEM, AuditAction.SENSITIVE_CONTEXT_READ, "prompt", null);
        }
        return found.stream().map(s -> toApi(s, plainBody(s))).toList();
    }

    /**
     * One section with its text in the clear, for the parts of "Your coach" that work from it: the
     * interview, uploads and derived targets. For callers already inside a transaction bound to the
     * user. Decrypting a sensitive section is audited, as any read of one is.
     */
    public SectionText textBound(UUID userId, UUID sectionId) {
        ContextSection section = load(userId, sectionId);
        if (section.isBodyEncrypted() && !section.getBodyMd().isEmpty()) {
            auditSensitiveRead(userId, sectionId);
        }
        return text(section);
    }

    /** Every section the user has, in display order, texts in the clear. See {@link #textBound}. */
    public List<SectionText> textsBound(UUID userId) {
        return sectionsWithDefaults(userId).stream()
                .map(section -> textBound(userId, section.getId()))
                .toList();
    }

    /** A one-line hint of what belongs in a section of this type; null for a type the user added. */
    public String coversOf(String type) {
        return templates.find(type).map(SectionTemplate::covers).orElse(null);
    }

    /** A section without its text, so nothing is decrypted. For callers inside a bound transaction. */
    public SectionRef refBound(UUID userId, UUID sectionId) {
        return ref(load(userId, sectionId));
    }

    /** Every section the user has now, in display order, without their texts. */
    public List<SectionRef> refsBound(UUID userId) {
        return existingSections(userId).stream().map(this::ref).toList();
    }

    /** @param sensitive the section's text is of the sensitive health class (SPEC §9.2) */
    public record SectionRef(
            UUID id,
            String type,
            String title,
            SectionStatus status,
            LocalDate validFrom,
            LocalDate validTo,
            int version,
            boolean sensitive) {}

    private SectionRef ref(ContextSection section) {
        return new SectionRef(
                section.getId(),
                section.getType(),
                section.getTitle(),
                section.getStatus(),
                section.getValidFrom(),
                section.getValidTo(),
                section.getVersion(),
                isSensitive(section));
    }

    /**
     * Replaces a section's text with one the user has approved, as a new version (FR-CTX-03), and
     * optionally makes the section active. For callers already inside a transaction bound to the
     * user.
     *
     * @param by how the text came about, for the history
     */
    public ContextApi.Section replaceBodyBound(
            UUID userId, UUID sectionId, String body, boolean activate, ChangedBy by) {
        requireHealthDataConsent(userId);
        ContextSection section = load(userId, sectionId);
        if (body.length() > ContextApi.MAX_BODY) {
            throw problem(HttpStatus.BAD_REQUEST, "That's too long for one section.");
        }
        Content wanted = new Content(
                section.getTitle(),
                body,
                activate && !body.isBlank() ? SectionStatus.ACTIVE : section.getStatus(),
                section.getValidFrom(),
                section.getValidTo(),
                section.getTaskScope());
        return change(section, plainBody(section), wanted, AuditAction.CONTEXT_SECTION_UPDATED, by);
    }

    /**
     * Empties a section so it can be built again from scratch (FR-CTX-10, FR-INT-09): its text goes,
     * and it becomes a draft, as a new version, so the old text stays in the history to restore. For
     * callers already inside a transaction bound to the user.
     */
    public ContextApi.Section clearBound(UUID userId, UUID sectionId) {
        requireHealthDataConsent(userId);
        ContextSection section = load(userId, sectionId);
        Content wanted = new Content(
                section.getTitle(),
                "",
                SectionStatus.DRAFT,
                section.getValidFrom(),
                section.getValidTo(),
                section.getTaskScope());
        return change(section, plainBody(section), wanted, AuditAction.CONTEXT_SECTION_UPDATED, ChangedBy.USER);
    }

    /**
     * A section as the rest of "Your coach" needs it.
     *
     * @param covers a one-line hint of what belongs in the section; null for a type the user added
     * @param sensitive the section's text is of the sensitive health class (SPEC §9.2)
     */
    public record SectionText(
            UUID id,
            String type,
            String title,
            String covers,
            String bodyMd,
            SectionStatus status,
            LocalDate validFrom,
            LocalDate validTo,
            int version,
            boolean sensitive,
            Instant updatedAt) {}

    private SectionText text(ContextSection section) {
        return new SectionText(
                section.getId(),
                section.getType(),
                section.getTitle(),
                templates.find(section.getType()).map(SectionTemplate::covers).orElse(null),
                plainBody(section),
                section.getStatus(),
                section.getValidFrom(),
                section.getValidTo(),
                section.getVersion(),
                isSensitive(section),
                section.getUpdatedAt());
    }

    /** Adds an empty draft section of the user's own (FR-CTX-02). */
    @Transactional
    public ContextApi.Section create(UUID userId, ContextApi.CreateSectionRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        if (sections.countByUserId(userId) >= MAX_SECTIONS) {
            throw problem(HttpStatus.CONFLICT, "You can have at most " + MAX_SECTIONS + " sections.");
        }
        String type = CUSTOM_TYPE_PREFIX
                + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        ContextSection section = sections.saveAndFlush(new ContextSection(
                UUID.randomUUID(), userId, type, request.title().strip()));
        audit.record(userId, AuditActor.USER, AuditAction.CONTEXT_SECTION_CREATED, "context_section", section.getId());
        return toApi(section, "");
    }

    /** Changes the fields that are present, as a new version (FR-CTX-03, FR-CTX-04). */
    @Transactional
    public ContextApi.Section update(UUID userId, UUID sectionId, ContextApi.UpdateSectionRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        ContextSection section = load(userId, sectionId);
        if (section.getVersion() != request.expectedVersion()) {
            throw new SectionChangedException(section.getVersion());
        }
        String body = plainBody(section);
        ContextApi.Validity validity = request.validity();
        Content wanted = new Content(
                request.title() == null ? section.getTitle() : request.title().strip(),
                request.bodyMd() == null ? body : request.bodyMd(),
                request.status() == null ? section.getStatus() : request.status(),
                validity == null ? section.getValidFrom() : validity.from(),
                validity == null ? section.getValidTo() : validity.to(),
                request.taskScope() == null
                        ? section.getTaskScope()
                        : request.taskScope().stream().distinct().toList());
        ContextApi.Section saved = change(section, body, wanted, AuditAction.CONTEXT_SECTION_UPDATED, ChangedBy.USER);
        if (!wanted.body().equals(body)) {
            events.publishEvent(new SectionTextSaved(userId, sectionId));
        }
        return saved;
    }

    /**
     * Brings back the title, text, dates and task scope of an earlier version, as a new version
     * (FR-CTX-04). Nothing is lost: the versions in between stay in the history.
     */
    @Transactional
    public ContextApi.Section restore(UUID userId, UUID sectionId, int version) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        ContextSection section = load(userId, sectionId);
        ContextSectionVersion earlier = versions.findBySectionIdAndUserIdAndVersion(sectionId, userId, version)
                .orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "No such version"));
        String earlierBody = plain(userId, earlier.getBodyMd(), earlier.isBodyEncrypted());
        // An active section must say something, so restoring an empty one makes it a draft again.
        SectionStatus status = earlierBody.isBlank() && section.getStatus() == SectionStatus.ACTIVE
                ? SectionStatus.DRAFT
                : section.getStatus();
        Content wanted = new Content(
                earlier.getTitle(),
                earlierBody,
                status,
                earlier.getValidFrom(),
                earlier.getValidTo(),
                earlier.getTaskScope());
        return change(section, plainBody(section), wanted, AuditAction.CONTEXT_SECTION_RESTORED, ChangedBy.USER);
    }

    /** Deletes one of the user's own sections and its history. Default sections can only be archived. */
    @Transactional
    public void delete(UUID userId, UUID sectionId) {
        rowLevelSecurity.bindUser(userId);
        ContextSection section = load(userId, sectionId);
        if (templates.find(section.getType()).isPresent()) {
            throw problem(HttpStatus.CONFLICT, "A default section can be archived, not deleted.");
        }
        sections.delete(section);
        audit.record(userId, AuditActor.USER, AuditAction.CONTEXT_SECTION_DELETED, "context_section", sectionId);
    }

    /** The section at every version, newest first. A section nobody has changed has just the one. */
    @Transactional
    public ContextApi.SectionVersionsResponse versions(UUID userId, UUID sectionId) {
        rowLevelSecurity.bindUser(userId);
        ContextSection section = load(userId, sectionId);
        List<ContextSectionVersion> history = versions.findBySectionIdAndUserIdOrderByVersionDesc(sectionId, userId);
        if (history.isEmpty()) {
            history = List.of(ContextSectionVersion.of(section, ChangedBy.USER, section.getUpdatedAt()));
        }
        if (history.stream().anyMatch(v -> v.isBodyEncrypted() && !v.getBodyMd().isEmpty())) {
            auditSensitiveRead(userId, sectionId);
        }
        return new ContextApi.SectionVersionsResponse(history.stream()
                .map(v -> new ContextApi.SectionVersion(
                        v.getVersion(),
                        v.getTitle(),
                        plain(userId, v.getBodyMd(), v.isBodyEncrypted()),
                        v.getStatus(),
                        v.getValidFrom(),
                        v.getValidTo(),
                        v.getTaskScope(),
                        v.getChangedBy(),
                        v.getChangedAt()))
                .toList());
    }

    /** Everything for the data export: each section with its text in the clear, and its history. */
    @Transactional
    public List<ExportedSection> export(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        List<ContextSectionVersion> history = versions.findByUserIdOrderBySectionIdAscVersionAsc(userId);
        return sections.findByUserId(userId).stream()
                .sorted(displayOrder())
                .map(section -> new ExportedSection(
                        toApi(section, plainBody(section)),
                        history.stream()
                                .filter(v -> v.getSectionId().equals(section.getId()))
                                .map(v -> new ExportedVersion(
                                        v.getVersion(),
                                        v.getTitle(),
                                        plain(userId, v.getBodyMd(), v.isBodyEncrypted()),
                                        v.getStatus(),
                                        v.getChangedBy(),
                                        v.getChangedAt()))
                                .toList()))
                .toList();
    }

    /**
     * Loads a section from a profile data set (temporary testing tool, see {@code
     * app.relentless.dataset}): the section of the same type, made if the user lacks it, takes the
     * data set's title, text, status, dates and task scope as a new version. Running it again with the
     * same content changes nothing. For callers already inside a transaction bound to the user.
     *
     * @param taskScope tasks the coach no longer has are left out
     * @return the section's id
     */
    public UUID importSectionBound(
            UUID userId,
            String type,
            String title,
            String body,
            SectionStatus status,
            LocalDate validFrom,
            LocalDate validTo,
            List<String> taskScope) {
        requireHealthDataConsent(userId);
        ContextSection section = sectionsWithDefaults(userId).stream()
                .filter(s -> s.getType().equals(type))
                .findFirst()
                .orElse(null);
        if (section == null) {
            if (sections.countByUserId(userId) >= MAX_SECTIONS) {
                throw problem(HttpStatus.CONFLICT, "You can have at most " + MAX_SECTIONS + " sections.");
            }
            section = sections.saveAndFlush(new ContextSection(UUID.randomUUID(), userId, type, title.strip()));
            audit.record(
                    userId, AuditActor.USER, AuditAction.CONTEXT_SECTION_CREATED, "context_section", section.getId());
        }
        Content wanted = new Content(
                title.strip(),
                body,
                status,
                validFrom,
                validTo,
                taskScope.stream()
                        .filter(templates.tasks()::contains)
                        .distinct()
                        .toList());
        change(section, plainBody(section), wanted, AuditAction.CONTEXT_SECTION_UPDATED, ChangedBy.USER);
        return section.getId();
    }

    public record ExportedSection(ContextApi.Section section, List<ExportedVersion> versions) {}

    public record ExportedVersion(
            int version, String title, String bodyMd, SectionStatus status, ChangedBy changedBy, Instant changedAt) {}

    /** What the user can change about a section. */
    private record Content(
            String title,
            String body,
            SectionStatus status,
            LocalDate validFrom,
            LocalDate validTo,
            List<String> taskScope) {}

    /** Checks the wanted content and, if it differs from the section, saves it as a new version. */
    private ContextApi.Section change(
            ContextSection section, String currentBody, Content wanted, AuditAction action, ChangedBy by) {
        check(wanted);
        boolean same = wanted.title().equals(section.getTitle())
                && wanted.body().equals(currentBody)
                && wanted.status() == section.getStatus()
                && Objects.equals(wanted.validFrom(), section.getValidFrom())
                && Objects.equals(wanted.validTo(), section.getValidTo())
                && wanted.taskScope().equals(section.getTaskScope());
        if (same) {
            return toApi(section, currentBody);
        }
        UUID userId = section.getUserId();
        if (!versions.existsBySectionId(section.getId())) {
            // The first change: keep the section as it was until now as the start of its history.
            versions.save(ContextSectionVersion.of(section, ChangedBy.USER, section.getUpdatedAt()));
        }
        boolean sensitive = isSensitive(section);
        section.setTitle(wanted.title());
        section.setBody(sensitive ? cipher.encrypt(userId, BODY_FIELD, wanted.body()) : wanted.body(), sensitive);
        section.setStatus(wanted.status());
        section.setValidity(wanted.validFrom(), wanted.validTo());
        section.setTaskScope(wanted.taskScope());
        try {
            // Flushing now makes Hibernate raise the version, or refuse if another save got in first.
            section = sections.saveAndFlush(section);
        } catch (OptimisticLockingFailureException e) {
            throw new SectionChangedException(null);
        }
        versions.save(ContextSectionVersion.of(section, by, clock.instant()));
        audit.record(userId, AuditActor.USER, action, "context_section", section.getId());
        return toApi(section, wanted.body());
    }

    private void check(Content wanted) {
        if (wanted.title().isBlank()) {
            throw problem(HttpStatus.BAD_REQUEST, "A section needs a title.");
        }
        if (wanted.validFrom() != null
                && wanted.validTo() != null
                && wanted.validFrom().isAfter(wanted.validTo())) {
            throw problem(HttpStatus.BAD_REQUEST, "The first day is after the last day.");
        }
        if (!templates.tasks().containsAll(wanted.taskScope())) {
            throw problem(HttpStatus.BAD_REQUEST, "One of the tasks isn't one the coach has.");
        }
        if (wanted.status() == SectionStatus.ACTIVE && wanted.body().isBlank()) {
            throw problem(HttpStatus.BAD_REQUEST, "Write something before making the section active.");
        }
    }

    /** Health text may only be stored with the user's consent (SPEC §9.4). */
    public void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw problem(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }

    ContextSection load(UUID userId, UUID sectionId) {
        return sections.findByIdAndUserId(sectionId, userId)
                .orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "No such section"));
    }

    private boolean addMissingDefaults(UUID userId, List<ContextSection> existing) {
        Set<String> present = existing.stream().map(ContextSection::getType).collect(Collectors.toSet());
        List<SectionTemplate> missing = templates.all().stream()
                .filter(template -> !present.contains(template.type()))
                .toList();
        for (SectionTemplate template : missing) {
            sections.insertIfMissing(
                    UUID.randomUUID(),
                    userId,
                    template.type(),
                    sealed.seal(userId, TITLE_FIELD, template.title()),
                    String.join(",", template.tasks()));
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

    boolean isSensitive(ContextSection section) {
        return templates.find(section.getType()).map(SectionTemplate::sensitive).orElse(false);
    }

    /** The section for the API, recording an audit event if sensitive text was decrypted for it. */
    private ContextApi.Section read(ContextSection section) {
        if (section.isBodyEncrypted() && !section.getBodyMd().isEmpty()) {
            auditSensitiveRead(section.getUserId(), section.getId());
        }
        return toApi(section, plainBody(section));
    }

    private void auditSensitiveRead(UUID userId, UUID sectionId) {
        audit.record(userId, AuditActor.USER, AuditAction.SENSITIVE_CONTEXT_READ, "context_section", sectionId);
    }

    private String plainBody(ContextSection section) {
        return plain(section.getUserId(), section.getBodyMd(), section.isBodyEncrypted());
    }

    private String plain(UUID userId, String stored, boolean encrypted) {
        return encrypted ? cipher.decrypt(userId, BODY_FIELD, stored) : stored;
    }

    private ContextApi.Section toApi(ContextSection section, String body) {
        var template = templates.find(section.getType());
        return new ContextApi.Section(
                section.getId(),
                section.getType(),
                section.getTitle(),
                template.map(SectionTemplate::covers).orElse(null),
                body,
                section.getStatus(),
                section.getValidFrom(),
                section.getValidTo(),
                section.getTaskScope(),
                section.getVersion(),
                section.getUpdatedAt(),
                template.map(SectionTemplate::sensitive).orElse(false),
                template.isEmpty());
    }

    private static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }

    /** The section has changed since the version the request started from: 409, nothing saved. */
    static class SectionChangedException extends ErrorResponseException {
        SectionChangedException(Integer currentVersion) {
            super(
                    HttpStatus.CONFLICT,
                    ProblemDetail.forStatusAndDetail(
                            HttpStatus.CONFLICT, "This section has changed since you opened it. Load it again."),
                    null);
            if (currentVersion != null) {
                getBody().setProperty("currentVersion", currentVersion);
            }
        }
    }
}
