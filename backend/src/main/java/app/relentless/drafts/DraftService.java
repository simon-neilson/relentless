package app.relentless.drafts;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.context.ChangedBy;
import app.relentless.context.ContextApi;
import app.relentless.context.ContextService;
import app.relentless.drafts.DraftsApi.DraftDay;
import app.relentless.drafts.DraftsApi.DraftItemView;
import app.relentless.drafts.DraftsApi.DraftView;
import app.relentless.drafts.DraftsApi.ItemChange;
import app.relentless.drafts.DraftsApi.Proposal;
import app.relentless.history.ChangesetService;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.OverrideService;
import app.relentless.progress.ProgressReporter;
import app.relentless.progress.ProgressStage;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Drafts: proposed entries from back-fills, imports and photos, reviewed day by day before they're
 * saved (SPEC §3, FR-BACK-03, FR-BACK-06, FR-FOOD-04). Committing saves a day's entries as one
 * changeset, so a whole batch can be undone; multi-entry AI work always goes through a draft (§6.6).
 */
@Service
public class DraftService {

    private static final int MAX_ITEMS = 2000;

    private final DraftRepository drafts;
    private final DraftItemRepository items;
    private final EntryService entries;
    private final ContextService context;
    private final ChangesetService changesets;
    private final RowLevelSecurity rowLevelSecurity;
    private final Validator validator;
    private final JsonMapper json;
    private final OverrideService overrides;

    DraftService(
            DraftRepository drafts,
            DraftItemRepository items,
            EntryService entries,
            ContextService context,
            ChangesetService changesets,
            RowLevelSecurity rowLevelSecurity,
            Validator validator,
            JsonMapper json,
            OverrideService overrides) {
        this.drafts = drafts;
        this.items = items;
        this.entries = entries;
        this.context = context;
        this.changesets = changesets;
        this.rowLevelSecurity = rowLevelSecurity;
        this.validator = validator;
        this.json = json;
        this.overrides = overrides;
    }

    /**
     * @param replaces readings this item replaces, excluded by an override in the same change when
     *     it's saved
     */
    public record NewItem(EntryInput entry, String sourceRef, String note, List<UUID> replaces) {

        public NewItem {
            replaces = replaces == null ? List.of() : List.copyOf(replaces);
        }

        public NewItem(EntryInput entry, String sourceRef, String note) {
            this(entry, sourceRef, note, List.of());
        }
    }

    /** A proposal to make along with a draft. */
    public record NewProposal(
            DraftsApi.ProposalKind kind, String title, String body, LocalDate validFrom, LocalDate validTo) {}

    /** Creates a draft, for Claude's {@code propose_draft} tool, imports and photos. */
    @Transactional(propagation = Propagation.MANDATORY)
    public DraftView createBound(
            UUID userId,
            DraftOrigin origin,
            String title,
            List<NewItem> proposed,
            List<NewProposal> proposals,
            UUID conversationId,
            UUID importJobId) {
        if (proposed.size() > MAX_ITEMS) {
            throw Problems.badRequest("A draft holds at most " + MAX_ITEMS + " entries.");
        }
        List<Proposal> stored = proposals == null
                ? List.of()
                : proposals.stream()
                        .map(p -> new Proposal(
                                UUID.randomUUID(),
                                p.kind(),
                                p.title(),
                                p.body(),
                                p.validFrom(),
                                p.validTo(),
                                DraftsApi.ProposalStatus.PROPOSED))
                        .toList();
        Draft draft = drafts.save(new Draft(
                UUID.randomUUID(),
                userId,
                origin,
                clean(title),
                conversationId,
                importJobId,
                json.writeValueAsString(stored)));
        int position = 0;
        for (NewItem item : proposed) {
            check(item.entry());
            items.save(new DraftItem(
                    UUID.randomUUID(),
                    userId,
                    draft.getId(),
                    position++,
                    item.entry().occurredOn(),
                    json.writeValueAsString(item.entry()),
                    item.sourceRef(),
                    item.note(),
                    item.replaces()));
        }
        items.flush();
        return view(userId, draft);
    }

    /** The source references among these that are already saved or waiting in an open draft. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Set<String> knownSourceRefs(UUID userId, Collection<String> refs) {
        if (refs.isEmpty()) {
            return Set.of();
        }
        Set<String> known = new HashSet<>();
        List<String> all = List.copyOf(refs);
        for (int i = 0; i < all.size(); i += 1000) {
            known.addAll(items.knownSourceRefs(userId, all.subList(i, Math.min(all.size(), i + 1000))));
        }
        return known;
    }

    @Transactional(readOnly = true)
    public DraftsApi.DraftsResponse list(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        List<Draft> open = drafts.findByUserIdAndStatusOrderByCreatedAtDesc(userId, DraftStatus.OPEN);
        Map<UUID, List<DraftItem>> byDraft =
                items
                        .findByUserIdAndDraftIdIn(
                                userId, open.stream().map(Draft::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(DraftItem::getDraftId));
        return new DraftsApi.DraftsResponse(open.stream()
                .map(d -> {
                    List<DraftItem> its = byDraft.getOrDefault(d.getId(), List.of());
                    return new DraftsApi.DraftSummary(
                            d.getId(),
                            d.getOrigin(),
                            d.getStatus(),
                            d.getTitle(),
                            d.getCreatedAt(),
                            (int) its.stream()
                                    .map(DraftItem::getOccurredOn)
                                    .distinct()
                                    .count(),
                            its.size());
                })
                .toList());
    }

    @Transactional(readOnly = true)
    public DraftView get(UUID userId, UUID draftId) {
        rowLevelSecurity.bindUser(userId);
        return view(userId, load(userId, draftId));
    }

    /** For callers bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public DraftView getBound(UUID userId, UUID draftId) {
        return view(userId, load(userId, draftId));
    }

    /** Edits a draft: its title, its items and its proposals. */
    @Transactional
    public DraftView update(UUID userId, UUID draftId, DraftsApi.UpdateDraftRequest request) {
        rowLevelSecurity.bindUser(userId);
        Draft draft = loadOpen(userId, draftId);
        if (request.title() != null) {
            draft.setTitle(clean(request.title()));
        }
        if (request.items() != null) {
            List<DraftItem> existing = items.findByUserIdAndDraftIdOrderByOccurredOnAscPositionAsc(userId, draftId);
            int next = existing.stream().mapToInt(DraftItem::getPosition).max().orElse(-1) + 1;
            Map<UUID, DraftItem> byId = existing.stream().collect(Collectors.toMap(DraftItem::getId, i -> i));
            for (ItemChange change : request.items()) {
                if (change.op() == DraftsApi.ItemOperation.ADD) {
                    if (change.entry() == null) {
                        throw Problems.badRequest("Adding an item needs its entry.");
                    }
                    check(change.entry());
                    items.save(new DraftItem(
                            UUID.randomUUID(),
                            userId,
                            draftId,
                            next++,
                            change.entry().occurredOn(),
                            json.writeValueAsString(change.entry()),
                            null,
                            change.note(),
                            List.of()));
                    continue;
                }
                DraftItem item = change.id() == null ? null : byId.get(change.id());
                if (item == null) {
                    throw Problems.notFound("No such draft item");
                }
                if (item.getStatus() == DraftItemStatus.COMMITTED) {
                    throw Problems.conflict("That item is already saved. Change the entry instead.");
                }
                switch (change.op()) {
                    case UPDATE -> {
                        if (change.entry() == null) {
                            throw Problems.badRequest("Changing an item needs its entry.");
                        }
                        check(change.entry());
                        item.setEntry(change.entry().occurredOn(), json.writeValueAsString(change.entry()));
                        if (change.note() != null) {
                            item.setNote(change.note());
                        }
                    }
                    case REMOVE -> items.delete(item);
                    case EXCLUDE -> item.setStatus(DraftItemStatus.EXCLUDED);
                    case INCLUDE -> item.setStatus(DraftItemStatus.INCLUDED);
                    default -> throw new IllegalStateException();
                }
            }
        }
        if (request.proposalDecisions() != null) {
            List<Proposal> proposals = new ArrayList<>(proposals(draft));
            for (DraftsApi.ProposalDecision decision : request.proposalDecisions()) {
                int index = indexOf(proposals, decision.id());
                Proposal p = proposals.get(index);
                if (decision.status() == DraftsApi.ProposalStatus.ACCEPTED
                        && p.status() != DraftsApi.ProposalStatus.ACCEPTED) {
                    accept(userId, p);
                }
                proposals.set(
                        index,
                        new Proposal(
                                p.id(), p.kind(), p.title(), p.body(), p.validFrom(), p.validTo(), decision.status()));
            }
            draft.setProposals(json.writeValueAsString(proposals));
        }
        items.flush();
        drafts.flush();
        return view(userId, draft);
    }

    /** Throws the draft away. Nothing it proposed is saved. */
    @Transactional
    public void discard(UUID userId, UUID draftId) {
        rowLevelSecurity.bindUser(userId);
        Draft draft = loadOpen(userId, draftId);
        draft.setStatus(DraftStatus.DISCARDED);
        drafts.flush();
    }

    /**
     * Saves the included items on the given days (all days when null) as one changeset. A day can
     * be committed once; when every day is done the draft is committed.
     */
    /** The steps saving a draft reports, in order (NFR-UX-11). */
    public static final List<ProgressStage> COMMIT_STEPS =
            List.of(ProgressStage.SAVING_ENTRIES, ProgressStage.FINISHING);

    @Transactional
    public CommitResult commit(UUID userId, UUID draftId, List<LocalDate> dates) {
        return commit(userId, draftId, dates, ProgressReporter.NONE);
    }

    /** {@link #commit}, saying how far it has got ({@link #COMMIT_STEPS}). */
    @Transactional
    public CommitResult commit(UUID userId, UUID draftId, List<LocalDate> dates, ProgressReporter progress) {
        rowLevelSecurity.bindUser(userId);
        Draft draft = loadOpen(userId, draftId);
        List<DraftItem> all = items.findByUserIdAndDraftIdOrderByOccurredOnAscPositionAsc(userId, draftId);
        Set<LocalDate> wanted = dates == null || dates.isEmpty()
                ? all.stream().map(DraftItem::getOccurredOn).collect(Collectors.toSet())
                : new HashSet<>(dates);
        List<DraftItem> toSave = all.stream()
                .filter(i -> i.getStatus() == DraftItemStatus.INCLUDED && wanted.contains(i.getOccurredOn()))
                .toList();
        EntriesApi.ChangeResult result = null;
        progress.stage(ProgressStage.SAVING_ENTRIES, toSave.size());
        if (!toSave.isEmpty()) {
            List<EntryInput> inputs = toSave.stream()
                    .map(i -> json.readValue(i.getEntry(), EntryInput.class))
                    .toList();
            TreeSet<LocalDate> days =
                    toSave.stream().map(DraftItem::getOccurredOn).collect(Collectors.toCollection(TreeSet::new));
            String key =
                    "draft-" + UUID.nameUUIDFromBytes((draftId + days.toString()).getBytes(StandardCharsets.UTF_8));
            String description = draft.getTitle() + ": "
                    + (days.size() == 1 ? days.first().toString() : days.first() + " to " + days.last());
            result = entries.logBound(
                    userId,
                    inputs,
                    new ChangeMeta(
                            draft.getOrigin().changeOrigin(), description, key, draft.getConversationId(), null, null),
                    progress::advance);
            progress.stage(ProgressStage.FINISHING, 0);
            for (int i = 0; i < toSave.size(); i++) {
                toSave.get(i).committed(result.entries().get(i).id());
            }
            for (DraftItem item : toSave) {
                for (UUID replaced : item.getReplaces()) {
                    overrides.excludeInto(
                            userId,
                            result.changesetId(),
                            item.getOccurredOn(),
                            replaced,
                            "Replaced by " + draft.getTitle());
                }
            }
        }
        if (all.stream().noneMatch(i -> i.getStatus() == DraftItemStatus.INCLUDED)) {
            draft.setStatus(DraftStatus.COMMITTED);
        }
        items.flush();
        drafts.flush();
        return new CommitResult(result == null ? null : result.changesetId(), view(userId, draft));
    }

    /**
     * @param changesetId the saved entries' changeset, which undoes the whole batch; null if nothing was saved
     */
    @Schema(name = "DraftCommitResult")
    public record CommitResult(
            @io.swagger.v3.oas.annotations.media.Schema(nullable = true)
            UUID changesetId,

            DraftView draft) {}

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<Proposal> proposalsBound(UUID userId, UUID draftId) {
        return proposals(load(userId, draftId));
    }

    // --- Internals ---

    private DraftView view(UUID userId, Draft draft) {
        List<DraftItem> all = items.findByUserIdAndDraftIdOrderByOccurredOnAscPositionAsc(userId, draft.getId());
        Map<LocalDate, List<DraftItem>> byDay = new LinkedHashMap<>();
        all.stream()
                .sorted(Comparator.comparing(DraftItem::getOccurredOn).thenComparing(DraftItem::getPosition))
                .forEach(i -> byDay.computeIfAbsent(i.getOccurredOn(), d -> new ArrayList<>())
                        .add(i));
        List<DraftDay> days = byDay.entrySet().stream()
                .map(e -> {
                    List<DraftItemView> views = e.getValue().stream()
                            .map(i -> new DraftItemView(
                                    i.getId(),
                                    i.getStatus(),
                                    json.readValue(i.getEntry(), EntryInput.class),
                                    i.getSourceRef(),
                                    i.getNote(),
                                    i.getCommittedEntryId()))
                            .toList();
                    BigDecimal kcal = views.stream()
                            .filter(v -> v.status() != DraftItemStatus.EXCLUDED)
                            .filter(v -> v.entry().kind() == EntryKind.FOOD
                                    && v.entry().food() != null)
                            .map(v -> v.entry().food().kcal())
                            .filter(java.util.Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    boolean done = views.stream().noneMatch(v -> v.status() == DraftItemStatus.INCLUDED);
                    return new DraftDay(e.getKey(), kcal, done, views);
                })
                .toList();
        return new DraftView(
                draft.getId(),
                draft.getOrigin(),
                draft.getStatus(),
                draft.getTitle(),
                draft.getCreatedAt(),
                draft.getConversationId(),
                draft.getImportJobId(),
                days,
                proposals(draft),
                changesets.creating(
                        userId,
                        all.stream()
                                .map(DraftItem::getCommittedEntryId)
                                .filter(Objects::nonNull)
                                .toList()));
    }

    /**
     * An accepted Events proposal is added to the person's Events section (FR-BACK-05), as a new
     * version they can see and undo in its history (FR-CTX-04). Claude proposed it and they approved
     * it on the review screen, so the version is marked as a coach-proposed edit they approved
     * (FR-CTX-08), and they aren't asked a second time.
     */
    private void accept(UUID userId, Proposal p) {
        if (p.kind() != DraftsApi.ProposalKind.CONTEXT_EVENT) {
            return;
        }
        ContextApi.Section events = context.list(userId).sections().stream()
                .filter(s -> s.type().equals("events"))
                .findFirst()
                .orElseThrow(() -> Problems.conflict("There's no Events section to add this to."));
        String dates = p.validFrom() == null
                ? ""
                : " (" + p.validFrom()
                        + (p.validTo() == null || p.validTo().equals(p.validFrom()) ? "" : " to " + p.validTo()) + ")";
        String line = "- **" + p.title() + "**" + dates + ": " + p.body();
        String body = events.bodyMd().isBlank() ? line : events.bodyMd().stripTrailing() + "\n" + line;
        context.replaceBodyBound(userId, events.id(), body, false, ChangedBy.COACH_APPROVED);
    }

    private List<Proposal> proposals(Draft draft) {
        return json.readValue(draft.getProposals(), new TypeReference<List<Proposal>>() {});
    }

    private static int indexOf(List<Proposal> proposals, UUID id) {
        for (int i = 0; i < proposals.size(); i++) {
            if (proposals.get(i).id().equals(id)) {
                return i;
            }
        }
        throw Problems.notFound("No such proposal");
    }

    /** Every proposed entry needs a day and must be a valid entry. */
    private void check(EntryInput entry) {
        if (entry.occurredOn() == null) {
            throw Problems.badRequest("Every proposed entry needs its day.");
        }
        Set<ConstraintViolation<EntryInput>> violations = validator.validate(entry);
        if (!violations.isEmpty()) {
            ConstraintViolation<EntryInput> first = violations.iterator().next();
            throw Problems.badRequest(
                    "A proposed entry is invalid: " + first.getPropertyPath() + " " + first.getMessage());
        }
    }

    private Draft load(UUID userId, UUID draftId) {
        return drafts.findByIdAndUserId(draftId, userId).orElseThrow(() -> Problems.notFound("No such draft"));
    }

    private Draft loadOpen(UUID userId, UUID draftId) {
        Draft draft = load(userId, draftId);
        if (draft.getStatus() != DraftStatus.OPEN) {
            throw Problems.conflict(
                    "That draft is already " + draft.getStatus().name().toLowerCase() + ".");
        }
        return draft;
    }

    private static String clean(String title) {
        String t = title == null || title.isBlank() ? "Draft" : title.strip();
        return t.length() > 200 ? t.substring(0, 199) + "…" : t;
    }
}
