package app.relentless.history;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.history.HistoryApi.ApplyResult;
import app.relentless.history.HistoryApi.ChangeAction;
import app.relentless.history.HistoryApi.ChangesetView;
import app.relentless.history.HistoryApi.EntityChange;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Changesets: every change to an entry is recorded with its before-and-after state, so any change
 * can be undone and any day, range or import put back as it was (FR-HIST-01 to FR-HIST-03, D15).
 *
 * <p>Services that change entries {@link #open} a changeset and {@link #record} each entity they
 * touch, inside their own transaction. Undo and revert go back through each entity's {@link
 * RevisionStore}, so they use the same validated writes as everything else.
 */
@Service
public class ChangesetService {

    private static final int MAX_DESCRIPTION = 300;
    private static final List<ChangeOrigin> NOT_UNDONE_BY_LAST =
            List.of(ChangeOrigin.UNDO, ChangeOrigin.SYNC, ChangeOrigin.SOURCE);

    private final ChangesetRepository changesets;
    private final EntityRevisionRepository revisions;
    private final Map<String, RevisionStore> stores;
    private final RowLevelSecurity rowLevelSecurity;
    private final JsonMapper json;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final JdbcTemplate jdbc;
    private final SealedValues sealed;
    private final EntityManager entityManager;

    ChangesetService(
            ChangesetRepository changesets,
            EntityRevisionRepository revisions,
            List<RevisionStore> stores,
            RowLevelSecurity rowLevelSecurity,
            JsonMapper json,
            ApplicationEventPublisher events,
            Clock clock,
            JdbcTemplate jdbc,
            SealedValues sealed,
            EntityManager entityManager) {
        this.jdbc = jdbc;
        this.sealed = sealed;
        this.entityManager = entityManager;
        this.changesets = changesets;
        this.revisions = revisions;
        this.stores = stores.stream().collect(Collectors.toMap(RevisionStore::entityType, Function.identity()));
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
        this.events = events;
        this.clock = clock;
    }

    // --- Recording ---

    /** Starts a changeset. The caller records each entity it touches with {@link #record}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Changeset open(
            UUID userId, ChangeOrigin origin, String description, String idempotencyKey, UUID conversationId) {
        if (origin == ChangeOrigin.SYNC && idempotencyKey == null && conversationId == null) {
            Optional<Changeset> today = syncToCarryOn(userId, trim(description));
            if (today.isPresent()) {
                return today.get();
            }
        }
        return changesets.save(new Changeset(
                UUID.randomUUID(), userId, origin, trim(description), idempotencyKey, conversationId, null));
    }

    /**
     * Today's sync changeset from the same source, when it's still the user's most recent change
     * (D68). Background sync runs every hour or so; carrying on the day's changeset, with one
     * revision per entity ({@link #record}), keeps a day's sync to a handful of rows, and Undo still
     * takes the whole day's sync back. Anything else changed since starts a new one, so the history
     * stays in order.
     */
    private Optional<Changeset> syncToCarryOn(UUID userId, String description) {
        // The person's day, not the server's: a UTC day would run 11 AM to 11 AM in Melbourne.
        ZoneId zone = zoneOf(userId);
        LocalDate today = LocalDate.ofInstant(clock.instant(), zone);
        return changesets
                .findFirstByUserIdOrderByCreatedAtDesc(userId)
                .filter(last -> last.getOrigin() == ChangeOrigin.SYNC
                        && last.getRevertedAt() == null
                        && last.getIdempotencyKey() == null
                        && last.getConversationId() == null
                        && Objects.equals(last.getDescription(), description)
                        && last.getCreatedAt() != null
                        && LocalDate.ofInstant(last.getCreatedAt(), zone).equals(today))
                .map(last -> {
                    last.continueAt(revisions
                            .maxSeq(userId, last.getId())
                            .map(seq -> seq + 1)
                            .orElse(0));
                    return last;
                });
    }

    /** The person's time zone, or UTC if it can't be read. Called inside a transaction bound to them. */
    private ZoneId zoneOf(UUID userId) {
        List<String> zones = jdbc.queryForList("select timezone from app_user where id = ?", String.class, userId);
        try {
            return zones.isEmpty() || zones.getFirst() == null ? ZoneOffset.UTC : ZoneId.of(zones.getFirst());
        } catch (DateTimeException e) {
            return ZoneOffset.UTC;
        }
    }
    /** The changeset already made with this idempotency key, if any, so a retry changes nothing. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<Changeset> findByIdempotencyKey(UUID userId, String idempotencyKey) {
        if (idempotencyKey == null) {
            return Optional.empty();
        }
        return changesets.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
    }

    /** Changes a changeset's description once its contents are known. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void describe(Changeset changeset, String description) {
        changeset.setDescription(trim(description));
    }

    /**
     * Records one entity's state before and after. A null before means it was just created. States
     * come from the entity's {@link RevisionStore#current}. Other features hear of it through an
     * {@link EntityChangedEvent}, in the same transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Changeset changeset, String entityType, UUID entityId, JsonNode before, JsonNode after) {
        RevisionStore store = store(entityType);
        if (changeset.getOrigin() == ChangeOrigin.SYNC && before != null && after != null) {
            Optional<EntityRevision> earlier =
                    revisions.findFirstByUserIdAndChangesetIdAndEntityTypeAndEntityIdOrderBySeqDesc(
                            changeset.getUserId(), changeset.getId(), entityType, entityId);
            LocalDate occurredOn = store.occurredOn(after).orElse(null);
            if (earlier.isPresent()
                    && earlier.get().getAfter() != null
                    && Objects.equals(earlier.get().getOccurredOnAfter(), occurredOn)) {
                // One revision per entity in a sync changeset (D68): it keeps its first before-state
                // and takes the latest after-state, which is all Undo uses.
                EntityRevision kept = earlier.get();
                // Plain SQL: the app may change only a revision's states (V202612031820).
                jdbc.update(
                        "update entity_revision set after = ? where id = ? and user_id = ?",
                        sealed.seal(changeset.getUserId(), "entity_revision.after", json.writeValueAsString(after)),
                        kept.getId(),
                        changeset.getUserId());
                entityManager.detach(kept);
                events.publishEvent(new EntityChangedEvent(
                        changeset.getUserId(), changeset.getOrigin(), entityType, entityId, before, after));
                return;
            }
        }
        revisions.save(new EntityRevision(
                UUID.randomUUID(),
                changeset.getUserId(),
                changeset.getId(),
                changeset.takeSeq(),
                entityType,
                entityId,
                before == null ? null : store.occurredOn(before).orElse(null),
                after == null ? null : store.occurredOn(after).orElse(null),
                before == null ? null : json.writeValueAsString(before),
                after == null ? null : json.writeValueAsString(after)));
        events.publishEvent(new EntityChangedEvent(
                changeset.getUserId(), changeset.getOrigin(), entityType, entityId, before, after));
    }

    /** A change of the user's, for callers already in a transaction bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Changeset loadBound(UUID userId, UUID changesetId) {
        return load(userId, changesetId);
    }

    /** The entities a changeset touched, in the order it touched them. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<UUID> entityIds(UUID userId, UUID changesetId) {
        return revisions.findByUserIdAndChangesetIdOrderBySeqAsc(userId, changesetId).stream()
                .map(EntityRevision::getEntityId)
                .distinct()
                .toList();
    }

    // --- Reading ---

    /**
     * The changesets that created these entities, such as the ones a draft's items were saved in, oldest first.
     * Undo or revert uses them to put the whole batch back (FR-HIST-02, FR-HIST-03).
     */
    @Transactional(readOnly = true)
    public List<HistoryApi.ChangesetRef> creating(UUID userId, Collection<UUID> entityIds) {
        if (entityIds.isEmpty()) {
            return List.of();
        }
        return revisions.creating(userId, entityIds).stream()
                .map(c -> new HistoryApi.ChangesetRef(c.getId(), c.getCreatedAt(), c.getRevertedAt()))
                .toList();
    }

    /**
     * Changesets that touched entries dated in the range, newest first. With no range, every
     * changeset since {@code since}, or the latest 100.
     */
    @Transactional(readOnly = true)
    public HistoryApi.HistoryResponse history(UUID userId, LocalDate from, LocalDate to) {
        return history(userId, from, to, true);
    }

    /**
     * As above; without {@code withChanges}, each changeset comes with its count of changes but not
     * the changes, which are read from every touched entity's before and after and are most of
     * what the list costs to read. {@link #get} has them for one changeset.
     */
    @Transactional(readOnly = true)
    public HistoryApi.HistoryResponse history(UUID userId, LocalDate from, LocalDate to, boolean withChanges) {
        rowLevelSecurity.bindUser(userId);
        List<Changeset> found;
        if (from != null) {
            LocalDate last = to == null ? from : to;
            if (last.isBefore(from)) {
                throw Problems.badRequest("to must not be before from.");
            }
            found = changesets.findByUserIdAndIdIn(userId, revisions.changesetsTouching(userId, from, last));
        } else {
            found = changesets.findByUserIdOrderByCreatedAtAsc(userId);
        }
        List<Changeset> newestFirst = found.stream()
                .sorted(Comparator.comparing(Changeset::getCreatedAt).reversed())
                .limit(100)
                .toList();
        List<UUID> ids = newestFirst.stream().map(Changeset::getId).toList();
        if (!withChanges) {
            Map<UUID, Long> counts = new HashMap<>();
            if (!ids.isEmpty()) {
                for (Object[] row : revisions.countsByChangeset(userId, ids, stores.keySet())) {
                    counts.put((UUID) row[0], (Long) row[1]);
                }
            }
            return new HistoryApi.HistoryResponse(newestFirst.stream()
                    .map(c ->
                            withoutChanges(c, counts.getOrDefault(c.getId(), 0L).intValue()))
                    .toList());
        }
        Map<UUID, List<EntityRevision>> byChangeset =
                revisions.findByUserIdAndChangesetIdInOrderBySeqAsc(userId, ids).stream()
                        .collect(Collectors.groupingBy(EntityRevision::getChangesetId));
        return new HistoryApi.HistoryResponse(newestFirst.stream()
                .map(c -> view(userId, c, byChangeset.getOrDefault(c.getId(), List.of())))
                .toList());
    }

    @Transactional(readOnly = true)
    public ChangesetView get(UUID userId, UUID changesetId) {
        rowLevelSecurity.bindUser(userId);
        Changeset changeset = load(userId, changesetId);
        return view(userId, changeset, revisions.findByUserIdAndChangesetIdOrderBySeqAsc(userId, changesetId));
    }

    /** For callers already in a transaction bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public ChangesetView view(UUID userId, Changeset changeset) {
        return view(userId, changeset, revisions.findByUserIdAndChangesetIdOrderBySeqAsc(userId, changeset.getId()));
    }

    // --- Undo (FR-HIST-02) ---

    /** Undoes the user's most recent change that hasn't been undone. Syncs aren't counted. */
    @Transactional
    public ApplyResult undoLast(UUID userId, ConflictMode mode) {
        rowLevelSecurity.bindUser(userId);
        Changeset last = changesets
                .findFirstByUserIdAndRevertedAtIsNullAndOriginNotInOrderByCreatedAtDesc(userId, NOT_UNDONE_BY_LAST)
                .orElseThrow(() -> Problems.notFound("There's nothing to undo."));
        return undo(userId, last, mode);
    }

    /**
     * Puts every entity the changeset touched back as it was before. An undo is a changeset too,
     * so it can itself be undone.
     */
    @Transactional
    public ApplyResult undo(UUID userId, UUID changesetId, ConflictMode mode) {
        rowLevelSecurity.bindUser(userId);
        return undo(userId, load(userId, changesetId), mode);
    }

    private ApplyResult undo(UUID userId, Changeset changeset, ConflictMode mode) {
        if (changeset.getRevertedAt() != null) {
            throw Problems.conflict("That change has already been undone.");
        }
        List<EntityRevision> touched = revisions.findByUserIdAndChangesetIdOrderBySeqAsc(userId, changeset.getId());
        // A changeset can touch an entity more than once: go back to its first before-state, and
        // expect it to still be in its last after-state.
        Map<EntityKey, Target> targets = new LinkedHashMap<>();
        for (EntityRevision revision : touched) {
            EntityKey key = new EntityKey(revision.getEntityType(), revision.getEntityId());
            Target existing = targets.get(key);
            targets.put(
                    key,
                    new Target(
                            existing == null ? parse(revision.getBefore()) : existing.state(),
                            parse(revision.getAfter())));
        }
        Set<EntityKey> conflicted = new HashSet<>();
        targets.forEach((key, target) -> {
            JsonNode current = store(key.type()).current(userId, key.id()).orElse(null);
            if (!same(key.type(), current, target.expected())) {
                conflicted.add(key);
            }
        });
        String description = "Undo: " + changeset.getDescription();
        ApplyResult result = applyTargets(
                userId, targets, conflicted, mode, false, ChangeOrigin.UNDO, description, changeset.getId());
        if (result.changeset() != null) {
            changeset.markReverted(clock.instant(), result.changeset().id());
            // Undoing an undo brings the original change back, so it stands again.
            if (changeset.getOrigin() == ChangeOrigin.UNDO && changeset.getUndoes() != null) {
                changesets
                        .findByIdAndUserId(changeset.getUndoes(), userId)
                        .ifPresent(original -> original.markReverted(null, null));
            }
            changesets.flush();
            return new ApplyResult(
                    view(userId, load(userId, result.changeset().id())), result.changes(), result.conflicts(), false);
        }
        return result;
    }

    // --- Revert (FR-HIST-03) ---

    /**
     * Puts a day, a range or some changesets back exactly as they were at a moment. With {@code
     * dryRun} it only reports what would change.
     */
    @Transactional
    public ApplyResult revert(UUID userId, HistoryApi.RevertRequest request) {
        rowLevelSecurity.bindUser(userId);
        ConflictMode mode = Objects.requireNonNullElse(request.conflictMode(), ConflictMode.ASK);
        Instant at = request.at();
        if (at.isAfter(clock.instant())) {
            throw Problems.badRequest("at must not be in the future.");
        }
        HistoryApi.RevertScope scope = request.scope();

        List<Changeset> inScope;
        java.util.function.Predicate<EntityRevision> revisionInScope;
        String what;
        switch (scope.kind()) {
            case RANGE -> {
                if (scope.from() == null) {
                    throw Problems.badRequest("A range needs from.");
                }
                LocalDate from = scope.from();
                LocalDate to = scope.to() == null ? from : scope.to();
                if (to.isBefore(from) || from.plusDays(366).isBefore(to)) {
                    throw Problems.badRequest("A range runs forwards, for at most a year.");
                }
                inScope = changesets.findByUserIdAndIdIn(userId, revisions.changesetsTouching(userId, from, to));
                revisionInScope =
                        r -> within(r.getOccurredOnBefore(), from, to) || within(r.getOccurredOnAfter(), from, to);
                what = from.equals(to) ? from.toString() : from + " to " + to;
            }
            case CHANGESETS -> {
                if (scope.changesetIds() == null || scope.changesetIds().isEmpty()) {
                    throw Problems.badRequest("Name the changesets to put back.");
                }
                inScope = changesets.findByUserIdAndIdIn(userId, scope.changesetIds());
                if (inScope.size() != new HashSet<>(scope.changesetIds()).size()) {
                    throw Problems.notFound("No such changeset");
                }
                revisionInScope = r -> true;
                what = inScope.size() == 1 ? inScope.getFirst().getDescription() : inScope.size() + " changes";
            }
            default -> throw new IllegalStateException();
        }

        List<Changeset> after = inScope.stream()
                .filter(c -> c.getCreatedAt().isAfter(at))
                .sorted(Comparator.comparing(Changeset::getCreatedAt))
                .toList();
        Set<UUID> afterIds = after.stream().map(Changeset::getId).collect(Collectors.toSet());
        Map<UUID, Integer> order = new LinkedHashMap<>();
        for (int i = 0; i < after.size(); i++) {
            order.put(after.get(i).getId(), i);
        }
        List<EntityRevision> relevant = revisions.findByUserIdAndChangesetIdInOrderBySeqAsc(userId, afterIds).stream()
                .filter(revisionInScope)
                .sorted(Comparator.comparing((EntityRevision r) -> order.get(r.getChangesetId()))
                        .thenComparing(EntityRevision::getSeq))
                .toList();

        // Each entity goes back to its state before the first change after the moment.
        Map<EntityKey, Target> targets = new LinkedHashMap<>();
        for (EntityRevision revision : relevant) {
            targets.putIfAbsent(
                    new EntityKey(revision.getEntityType(), revision.getEntityId()),
                    new Target(parse(revision.getBefore()), null));
        }

        // For changesets, a later change outside them that touched the same entity is a conflict.
        Set<EntityKey> conflicted = new HashSet<>();
        if (scope.kind() == HistoryApi.ScopeKind.CHANGESETS) {
            Set<UUID> scopeIds = inScope.stream().map(Changeset::getId).collect(Collectors.toSet());
            for (EntityKey key : targets.keySet()) {
                boolean touchedElsewhere = revisions.history(userId, key.type(), key.id()).stream()
                        .anyMatch(r -> !scopeIds.contains(r.getChangesetId()) && changedAfter(userId, r, at));
                if (touchedElsewhere) {
                    conflicted.add(key);
                }
            }
        }

        String description = "Put back " + what + " as it was at " + at;
        return applyTargets(
                userId,
                targets,
                conflicted,
                mode,
                Boolean.TRUE.equals(request.dryRun()),
                ChangeOrigin.REVERT,
                description,
                null);
    }

    // --- Internals ---

    private boolean changedAfter(UUID userId, EntityRevision revision, Instant at) {
        return changesets
                .findByIdAndUserId(revision.getChangesetId(), userId)
                .map(c -> c.getCreatedAt().isAfter(at))
                .orElse(false);
    }

    /**
     * Puts each entity into its target state and records it in one new changeset. Entities already
     * in their target state are left alone.
     */
    private ApplyResult applyTargets(
            UUID userId,
            Map<EntityKey, Target> targets,
            Set<EntityKey> conflicted,
            ConflictMode mode,
            boolean dryRun,
            ChangeOrigin origin,
            String description,
            UUID undoes) {
        List<EntityChange> conflicts = new ArrayList<>();
        List<Planned> planned = new ArrayList<>();
        List<EntityKey> keys = new ArrayList<>(targets.keySet());
        java.util.Collections.reverse(keys);
        for (EntityKey key : keys) {
            RevisionStore store = store(key.type());
            JsonNode current = store.current(userId, key.id()).orElse(null);
            JsonNode target = targets.get(key).state();
            if (same(key.type(), current, target)) {
                continue;
            }
            EntityChange change = change(userId, key, current, target);
            if (conflicted.contains(key)) {
                conflicts.add(change);
                if (mode == ConflictMode.KEEP_LATER) {
                    continue;
                }
            }
            planned.add(new Planned(key, current, target, change));
        }
        List<EntityChange> changes = planned.stream().map(Planned::change).toList();
        if (!conflicts.isEmpty() && mode == ConflictMode.ASK) {
            if (dryRun) {
                return new ApplyResult(null, changes, conflicts, true);
            }
            throw new ConflictsException(conflicts);
        }
        if (dryRun || planned.isEmpty()) {
            return new ApplyResult(null, changes, conflicts, dryRun);
        }
        Changeset changeset = changesets.save(
                new Changeset(UUID.randomUUID(), userId, origin, trim(description), null, null, undoes));
        for (Planned p : planned) {
            RevisionStore store = store(p.key().type());
            store.apply(userId, p.key().id(), p.target());
            JsonNode now = store.current(userId, p.key().id()).orElse(null);
            record(changeset, p.key().type(), p.key().id(), p.current(), now);
        }
        changesets.flush();
        return new ApplyResult(view(userId, changeset), changes, conflicts, false);
    }

    private EntityChange change(UUID userId, EntityKey key, JsonNode current, JsonNode target) {
        RevisionStore store = store(key.type());
        boolean currentGone = current == null || store.isDeleted(current);
        boolean targetGone = target == null || store.isDeleted(target);
        ChangeAction action =
                targetGone ? ChangeAction.DELETED : currentGone ? ChangeAction.RESTORED : ChangeAction.CHANGED;
        JsonNode described = targetGone ? current : target;
        return new EntityChange(
                key.type(),
                key.id(),
                action,
                described == null ? key.type() : store.describe(userId, described),
                described == null ? null : store.occurredOn(described).orElse(null));
    }

    private static ChangesetView withoutChanges(Changeset changeset, int changeCount) {
        return new ChangesetView(
                changeset.getId(),
                changeset.getOrigin(),
                changeset.getDescription(),
                changeset.getCreatedAt(),
                changeset.getUndoes(),
                changeset.getRevertedAt(),
                changeset.getRevertedBy(),
                List.of(),
                changeCount);
    }

    private ChangesetView view(UUID userId, Changeset changeset, List<EntityRevision> touched) {
        List<EntityChange> changes = touched.stream()
                .filter(r -> stores.containsKey(r.getEntityType()))
                .map(r -> {
                    RevisionStore store = store(r.getEntityType());
                    JsonNode before = parse(r.getBefore());
                    JsonNode after = parse(r.getAfter());
                    boolean beforeGone = before == null || store.isDeleted(before);
                    boolean afterGone = after == null || store.isDeleted(after);
                    ChangeAction action = before == null
                            ? ChangeAction.CREATED
                            : afterGone
                                    ? ChangeAction.DELETED
                                    : beforeGone ? ChangeAction.RESTORED : ChangeAction.CHANGED;
                    JsonNode described = afterGone ? before : after;
                    return new EntityChange(
                            r.getEntityType(),
                            r.getEntityId(),
                            action,
                            described == null ? r.getEntityType() : store.describe(userId, described),
                            afterGone ? r.getOccurredOnBefore() : r.getOccurredOnAfter());
                })
                .toList();
        return new ChangesetView(
                changeset.getId(),
                changeset.getOrigin(),
                changeset.getDescription(),
                changeset.getCreatedAt(),
                changeset.getUndoes(),
                changeset.getRevertedAt(),
                changeset.getRevertedBy(),
                changes,
                changes.size());
    }

    /**
     * Whether two states are the same for undo purposes. A deleted entity and a missing one are the
     * same; otherwise every field but the deletion time must match.
     */
    boolean same(String entityType, JsonNode a, JsonNode b) {
        RevisionStore store = store(entityType);
        boolean aGone = a == null || store.isDeleted(a);
        boolean bGone = b == null || store.isDeleted(b);
        if (aGone || bGone) {
            return aGone == bGone;
        }
        return canonical(a).equals(canonical(b));
    }

    /** Round-trips through text so numbers compare alike however they were built. */
    private JsonNode canonical(JsonNode node) {
        JsonNode copy = json.readTree(json.writeValueAsString(node));
        if (copy instanceof ObjectNode object) {
            object.remove("deletedAt");
            object.remove("updatedAt");
        }
        return copy;
    }

    private JsonNode parse(String state) {
        return state == null ? null : json.readTree(state);
    }

    private RevisionStore store(String entityType) {
        RevisionStore store = stores.get(entityType);
        if (store == null) {
            throw new IllegalStateException("No revision store for " + entityType);
        }
        return store;
    }

    private Changeset load(UUID userId, UUID changesetId) {
        return changesets.findByIdAndUserId(changesetId, userId).orElseThrow(() -> Problems.notFound("No such change"));
    }

    private static boolean within(LocalDate date, LocalDate from, LocalDate to) {
        return date != null && !date.isBefore(from) && !date.isAfter(to);
    }

    private static String trim(String description) {
        String text = description == null || description.isBlank() ? "Change" : description.strip();
        return text.length() > MAX_DESCRIPTION ? text.substring(0, MAX_DESCRIPTION - 1) + "…" : text;
    }

    private record EntityKey(String type, UUID id) {}

    /** The state to put an entity into, and the state it's expected to be in now (for undo). */
    private record Target(JsonNode state, JsonNode expected) {}

    private record Planned(EntityKey key, JsonNode current, JsonNode target, EntityChange change) {}

    /** Later changes touched the same entries: the user chooses what to do (FR-HIST-03). */
    static class ConflictsException extends ErrorResponseException {
        ConflictsException(List<EntityChange> conflicts) {
            super(
                    HttpStatus.CONFLICT,
                    ProblemDetail.forStatusAndDetail(
                            HttpStatus.CONFLICT,
                            "Some of these entries were changed later. Choose whether to keep those later changes."),
                    null);
            getBody().setProperty("conflicts", conflicts);
        }
    }
}
