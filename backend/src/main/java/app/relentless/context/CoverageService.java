package app.relentless.context;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.context.CoverageMaths.Tally;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Coverage checklists: what each section should cover and how far the user has got (FR-INT-01,
 * FR-INT-05), and whether a section is due for review (FR-CTX-07).
 *
 * <p>A section's checklist is the default items of its type, from {@link CoverageTemplates}, then
 * any the user added. For now the user sets each item's status by hand; the guided interview will
 * set them as it goes. How the figure is worked out is in {@link CoverageMaths}.
 *
 * <p>A section is stale when it is active and hasn't changed for longer than its review interval.
 * Drafts and archived sections are never stale: the coach doesn't use them. Notes on a sensitive
 * section's items are stored encrypted, and reading them back is audited (SPEC §9.2).
 */
@Service
public class CoverageService {

    /** The name sensitive notes are encrypted under; see {@link FieldCipher}. */
    private static final String NOTE_FIELD = "coverage_state.note";

    private static final int MAX_OWN_ITEMS = 30;

    private final ContextService context;
    private final CoverageTemplates templates;
    private final UserChecklistItemRepository ownItems;
    private final CoverageStateRepository states;
    private final RowLevelSecurity rowLevelSecurity;
    private final FieldCipher cipher;
    private final AuditService audit;
    private final Clock clock;

    CoverageService(
            ContextService context,
            CoverageTemplates templates,
            UserChecklistItemRepository ownItems,
            CoverageStateRepository states,
            RowLevelSecurity rowLevelSecurity,
            FieldCipher cipher,
            AuditService audit,
            Clock clock) {
        this.context = context;
        this.templates = templates;
        this.ownItems = ownItems;
        this.states = states;
        this.rowLevelSecurity = rowLevelSecurity;
        this.cipher = cipher;
        this.audit = audit;
        this.clock = clock;
    }

    /** Every section's checklist and coverage, and the overall figure. Creates the default sections if needed. */
    @Transactional
    public CoverageApi.CoverageResponse coverage(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return all(userId, context.sectionsWithDefaults(userId), true);
    }

    /** Sets where an item stands, with an optional note. {@code NOT_COVERED} removes both. */
    @Transactional
    public CoverageApi.SectionCoverage setItem(
            UUID userId, UUID sectionId, String itemKey, CoverageApi.SetCoverageItemRequest request) {
        rowLevelSecurity.bindUser(userId);
        context.requireHealthDataConsent(userId);
        ContextSection section = context.load(userId, sectionId);
        List<UserChecklistItem> own = ownItems.findBySectionIdAndUserIdOrderByCreatedAtAscItemKeyAsc(sectionId, userId);
        if (items(section, own).stream().noneMatch(item -> item.key().equals(itemKey))) {
            throw problem(HttpStatus.NOT_FOUND, "No such checklist item");
        }
        Optional<CoverageState> existing = states.findBySectionIdAndUserIdAndItemKey(sectionId, userId, itemKey);
        if (request.status() == CoverageStatus.NOT_COVERED) {
            existing.ifPresent(states::delete);
        } else {
            String note = request.note() == null ? "" : request.note().strip();
            boolean encrypt = !note.isEmpty() && context.isSensitive(section);
            CoverageState state =
                    existing.orElseGet(() -> new CoverageState(UUID.randomUUID(), userId, sectionId, itemKey));
            state.set(request.status(), encrypt ? cipher.encrypt(userId, NOTE_FIELD, note) : note, encrypt);
            states.save(state);
        }
        states.flush();
        return one(section, own);
    }

    /**
     * One section's checklist and coverage, for callers already inside a transaction bound to the
     * user: the interview and uploads, which show coverage as it changes (FR-INT-05).
     */
    public CoverageApi.SectionCoverage sectionBound(UUID userId, UUID sectionId) {
        ContextSection section = context.load(userId, sectionId);
        return one(section, ownItems.findBySectionIdAndUserIdOrderByCreatedAtAscItemKeyAsc(sectionId, userId));
    }

    /**
     * Sets where an item stands from the interview or an upload. An item the checklist doesn't have
     * is ignored, since the key came from Claude. For callers already inside a transaction bound to
     * the user.
     *
     * @param note null keeps whatever note the item has
     * @return whether the checklist has the item
     */
    public boolean setItemBound(UUID userId, UUID sectionId, String itemKey, CoverageStatus status, String note) {
        ContextSection section = context.load(userId, sectionId);
        List<UserChecklistItem> own = ownItems.findBySectionIdAndUserIdOrderByCreatedAtAscItemKeyAsc(sectionId, userId);
        if (items(section, own).stream().noneMatch(item -> item.key().equals(itemKey))) {
            return false;
        }
        Optional<CoverageState> existing = states.findBySectionIdAndUserIdAndItemKey(sectionId, userId, itemKey);
        if (status == CoverageStatus.NOT_COVERED) {
            existing.ifPresent(states::delete);
        } else {
            CoverageState state =
                    existing.orElseGet(() -> new CoverageState(UUID.randomUUID(), userId, sectionId, itemKey));
            if (note == null) {
                state.set(status, state.getNote(), state.isNoteEncrypted());
            } else {
                String trimmed = note.strip();
                if (trimmed.length() > CoverageApi.MAX_NOTE) {
                    trimmed = trimmed.substring(0, CoverageApi.MAX_NOTE);
                }
                boolean encrypt = !trimmed.isEmpty() && context.isSensitive(section);
                state.set(status, encrypt ? cipher.encrypt(userId, NOTE_FIELD, trimmed) : trimmed, encrypt);
            }
            states.save(state);
        }
        states.flush();
        return true;
    }

    /**
     * Forgets where every item of a section stands, and the notes, so the section can be built again
     * from scratch. The items the user added stay. For callers already inside a transaction bound to
     * the user.
     */
    public void clearBound(UUID userId, UUID sectionId) {
        context.load(userId, sectionId);
        states.deleteAll(states.findBySectionIdAndUserId(sectionId, userId));
        states.flush();
    }

    /** Adds a checklist item of the user's own to a section (FR-INT-01). */
    @Transactional
    public CoverageApi.SectionCoverage addItem(
            UUID userId, UUID sectionId, CoverageApi.AddCoverageItemRequest request) {
        rowLevelSecurity.bindUser(userId);
        context.requireHealthDataConsent(userId);
        ContextSection section = context.load(userId, sectionId);
        if (ownItems.countBySectionId(sectionId) >= MAX_OWN_ITEMS) {
            throw problem(HttpStatus.CONFLICT, "A section can have at most " + MAX_OWN_ITEMS + " items of your own.");
        }
        String key = CoverageTemplates.OWN_KEY_PREFIX
                + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        ownItems.saveAndFlush(new UserChecklistItem(
                UUID.randomUUID(),
                userId,
                sectionId,
                key,
                request.label().strip(),
                request.hint() == null ? "" : request.hint().strip(),
                request.importance(),
                request.reviewIntervalDays()));
        return one(section, ownItems.findBySectionIdAndUserIdOrderByCreatedAtAscItemKeyAsc(sectionId, userId));
    }

    /**
     * Adds a checklist item of the user's own from a profile data set (temporary testing tool, see
     * {@code app.relentless.dataset}), keeping its key so the item's status can follow it. An item
     * the section already has is left as it is. For callers already inside a transaction bound to the
     * user.
     *
     * @return whether the item was added
     */
    public boolean importOwnItemBound(
            UUID userId,
            UUID sectionId,
            String itemKey,
            String label,
            String hint,
            Importance importance,
            Integer reviewIntervalDays) {
        ContextSection section = context.load(userId, sectionId);
        if (items(section, ownItems.findBySectionIdAndUserIdOrderByCreatedAtAscItemKeyAsc(sectionId, userId)).stream()
                .anyMatch(item -> item.key().equals(itemKey))) {
            return false;
        }
        if (!itemKey.startsWith(CoverageTemplates.OWN_KEY_PREFIX)) {
            throw problem(HttpStatus.BAD_REQUEST, "A checklist item of your own needs a key of your own.");
        }
        if (ownItems.countBySectionId(sectionId) >= MAX_OWN_ITEMS) {
            throw problem(HttpStatus.CONFLICT, "A section can have at most " + MAX_OWN_ITEMS + " items of your own.");
        }
        ownItems.saveAndFlush(new UserChecklistItem(
                UUID.randomUUID(),
                userId,
                sectionId,
                itemKey,
                label.strip(),
                hint == null ? "" : hint.strip(),
                importance,
                reviewIntervalDays));
        return true;
    }

    /** Removes an item the user added, with its status. Default items can only be marked not relevant. */
    @Transactional
    public CoverageApi.SectionCoverage removeItem(UUID userId, UUID sectionId, String itemKey) {
        rowLevelSecurity.bindUser(userId);
        ContextSection section = context.load(userId, sectionId);
        UserChecklistItem item = ownItems.findBySectionIdAndUserIdAndItemKey(sectionId, userId, itemKey)
                .orElseThrow(() -> items(section, List.of()).stream()
                                .anyMatch(i -> i.key().equals(itemKey))
                        ? problem(HttpStatus.CONFLICT, "A default item can be marked not relevant, not removed.")
                        : problem(HttpStatus.NOT_FOUND, "No such checklist item"));
        states.findBySectionIdAndUserIdAndItemKey(sectionId, userId, itemKey).ifPresent(states::delete);
        ownItems.delete(item);
        ownItems.flush();
        return one(section, ownItems.findBySectionIdAndUserIdOrderByCreatedAtAscItemKeyAsc(sectionId, userId));
    }

    /**
     * Everything for the data export: every checklist with its statuses and notes in the clear. The
     * caller's transaction is already bound to the user, and the export itself is what is audited.
     */
    @Transactional
    public CoverageApi.CoverageResponse export(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return all(userId, context.existingSections(userId), false);
    }

    /**
     * The sections due for review (FR-CTX-07), without decrypting any notes for the caller. For
     * callers already inside a transaction bound to the user.
     */
    public List<CoverageApi.SectionCoverage> staleBound(UUID userId) {
        return all(userId, context.existingSections(userId), false).sections().stream()
                .filter(CoverageApi.SectionCoverage::stale)
                .toList();
    }

    private CoverageApi.CoverageResponse all(UUID userId, List<ContextSection> sections, boolean auditReads) {
        Map<UUID, List<UserChecklistItem>> own = ownItems.findByUserIdOrderByCreatedAtAscItemKeyAsc(userId).stream()
                .collect(Collectors.groupingBy(UserChecklistItem::getSectionId));
        Map<UUID, List<CoverageState>> stored =
                states.findByUserId(userId).stream().collect(Collectors.groupingBy(CoverageState::getSectionId));
        Instant now = clock.instant();
        Tally overall = Tally.NONE;
        List<CoverageApi.SectionCoverage> result = new ArrayList<>();
        for (ContextSection section : sections) {
            Reading reading = read(
                    section,
                    own.getOrDefault(section.getId(), List.of()),
                    stored.getOrDefault(section.getId(), List.of()),
                    now,
                    auditReads);
            result.add(reading.coverage());
            // An archived section is put away, so its gaps don't hold the overall figure back.
            if (section.getStatus() != SectionStatus.ARCHIVED) {
                overall = overall.plus(reading.tally());
            }
        }
        return new CoverageApi.CoverageResponse(overall.percent(), result);
    }

    private CoverageApi.SectionCoverage one(ContextSection section, List<UserChecklistItem> own) {
        List<CoverageState> stored = states.findBySectionIdAndUserId(section.getId(), section.getUserId());
        return read(section, own, stored, clock.instant(), true).coverage();
    }

    /** A section's default items, then the user's own. */
    private List<ChecklistItem> items(ContextSection section, List<UserChecklistItem> own) {
        List<ChecklistItem> items = new ArrayList<>(
                templates.find(section.getType()).map(Checklist::items).orElse(List.of()));
        own.forEach(item -> items.add(item.toItem()));
        return items;
    }

    private Reading read(
            ContextSection section,
            List<UserChecklistItem> own,
            List<CoverageState> stored,
            Instant now,
            boolean auditReads) {
        UUID userId = section.getUserId();
        Map<String, CoverageState> byKey =
                stored.stream().collect(Collectors.toMap(CoverageState::getItemKey, Function.identity()));
        Integer reviewDays =
                templates.find(section.getType()).map(Checklist::reviewDays).orElse(null);
        Tally tally = Tally.NONE;
        int coreCovered = 0;
        int coreTotal = 0;
        boolean decrypted = false;
        List<CoverageApi.CoverageItem> items = new ArrayList<>();
        // A status left behind by an item that is no longer in the checklist is simply not shown.
        for (ChecklistItem item : items(section, own)) {
            CoverageState state = byKey.get(item.key());
            CoverageStatus status = state == null ? CoverageStatus.NOT_COVERED : state.getStatus();
            String note = "";
            if (state != null) {
                note = state.isNoteEncrypted() ? cipher.decrypt(userId, NOTE_FIELD, state.getNote()) : state.getNote();
                decrypted |= state.isNoteEncrypted();
            }
            tally = tally.plus(templates.maths().tally(item.importance(), status));
            if (item.importance() == Importance.CORE && status != CoverageStatus.NOT_RELEVANT) {
                coreTotal++;
                if (status == CoverageStatus.COVERED) {
                    coreCovered++;
                }
            }
            // An item's own, shorter interval applies once there is something there to go out of date.
            if (item.reviewDays() != null
                    && (status == CoverageStatus.COVERED || status == CoverageStatus.PARTIAL)
                    && (reviewDays == null || item.reviewDays() < reviewDays)) {
                reviewDays = item.reviewDays();
            }
            items.add(new CoverageApi.CoverageItem(
                    item.key(),
                    item.label(),
                    item.hint(),
                    item.importance(),
                    item.reviewDays(),
                    status,
                    note,
                    item.custom()));
        }
        if (decrypted && auditReads) {
            audit.record(
                    userId, AuditActor.USER, AuditAction.SENSITIVE_CONTEXT_READ, "context_section", section.getId());
        }
        boolean stale = section.getStatus() == SectionStatus.ACTIVE
                && reviewDays != null
                && section.getUpdatedAt().plus(Duration.ofDays(reviewDays)).isBefore(now);
        return new Reading(
                new CoverageApi.SectionCoverage(
                        section.getId(),
                        section.getType(),
                        section.getTitle(),
                        section.getStatus(),
                        tally.percent(),
                        coreCovered,
                        coreTotal,
                        stale,
                        reviewDays,
                        section.getUpdatedAt(),
                        items),
                tally);
    }

    /** A section's coverage for the API, with the tally behind its figure for the overall one. */
    private record Reading(CoverageApi.SectionCoverage coverage, Tally tally) {}

    private static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }
}
