package app.relentless.sharing;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
import app.relentless.training.SharedTraining;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Reads one person's shared data for a manager (SPEC FR-SHR-05 to FR-SHR-07). Each read binds the
 * transaction to the person and the share, checks in that same transaction that the share is live
 * and belongs to the manager, and only then reads, through the session types of the shared
 * categories alone. The database holds it to the share too (D74): bound so, row-level security
 * shows only what the share allows and lets nothing be written but the look.
 */
@Component
class PersonReader {

    static final String BODY = "Body measurements";

    private final SharingStore store;
    private final RowLevelSecurity rowLevelSecurity;
    private final SessionRegistryService registries;
    private final SharedTraining training;
    private final SharedGoals goals;

    PersonReader(
            SharingStore store,
            RowLevelSecurity rowLevelSecurity,
            SessionRegistryService registries,
            SharedTraining training,
            SharedGoals goals) {
        this.store = store;
        this.rowLevelSecurity = rowLevelSecurity;
        this.registries = registries;
        this.training = training;
        this.goals = goals;
    }

    /**
     * What one share lets the manager see, worked out bound to the person.
     *
     * @param typeIds the shared session types; holds null when sessions without a type are covered
     */
    record Scope(
            SharingStore.ShareRow share,
            String name,
            List<SessionRegistry.Category> categories,
            Set<UUID> typeIds,
            SessionRegistry registry) {

        UUID personId() {
            return share.personId();
        }

        boolean body() {
            return share.body();
        }

        Set<String> categoryKeys() {
            return categories.stream().map(SessionRegistry.Category::key).collect(Collectors.toSet());
        }

        PersonApi.PersonHeader header() {
            return new PersonApi.PersonHeader(share.id(), name, share.startedAt(), shares(this), share.body());
        }
    }

    /**
     * Opens a live share for its manager, bound to the person, and records the look (FR-SHR-07).
     * Anything else, including a share that has ended, is 404.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    Scope open(UUID managerId, UUID shareId, String page) {
        rowLevelSecurity.bindUser(managerId);
        SharingStore.ShareRow seen = store.share(shareId)
                .filter(s -> s.managerId().equals(managerId) && s.live())
                .orElseThrow(PersonReader::notFound);
        SharingStore.PersonRef ref = store.people().stream()
                .filter(p -> p.shareId().equals(shareId))
                .findFirst()
                .orElseThrow(PersonReader::notFound);
        if (ref.privateCustody()) {
            // INTEGRATION(sharing): a Private person's pages read the sealed copy (FR-SHR-08), slice 7.
            throw ShareService.problem(
                    HttpStatus.CONFLICT, "Their account is Private, so what they share can't be shown here yet.");
        }
        rowLevelSecurity.bindShare(seen.personId(), shareId);
        holdsToTheEnd(seen.personId(), shareId);
        SharingStore.ShareRow share = store.share(shareId)
                .filter(s -> s.managerId().equals(managerId) && s.live())
                .orElseThrow(PersonReader::notFound);
        Scope scope = scope(share, name(ref));
        rowLevelSecurity.shareCoversUntyped(scope.typeIds().contains(null));
        store.recordView(share.id(), page);
        return scope;
    }

    /** One row of People, bound to the person while it reads (FR-SHR-06). Records no look. */
    @Transactional(propagation = Propagation.MANDATORY)
    PeopleApi.PersonSummary summary(UUID managerId, SharingStore.PersonRef ref, @Nullable String label) {
        rowLevelSecurity.bindShare(ref.personId(), ref.shareId());
        SharingStore.ShareRow share = store.share(ref.shareId())
                .filter(s -> s.managerId().equals(managerId))
                .orElseThrow(PersonReader::notFound);
        String name = name(ref);
        if (!share.live() || ref.privateCustody()) {
            // INTEGRATION(sharing): a Private person's figures come from the sealed copy (FR-SHR-08), slice 7.
            return new PeopleApi.PersonSummary(
                    share.id(),
                    name,
                    label,
                    share.startedAt(),
                    List.of(),
                    ref.privateCustody(),
                    share.endedAt(),
                    share.lastViewedAt(),
                    null,
                    0,
                    null,
                    0,
                    false);
        }
        Scope scope = scope(share, name);
        rowLevelSecurity.shareCoversUntyped(scope.typeIds().contains(null));
        SharedTraining.Week week = training.thisWeek(share.personId());
        var thisWeek = training.sessions(share.personId(), scope.typeIds(), week.start(), week.today());
        var last = training.lastSession(share.personId(), scope.typeIds());
        int records = training.recordsSince(share.personId(), scope.typeIds(), week.start());
        Integer weeklyTarget = goals.weeklyTarget(scope, week.today());
        requireBound(share.personId(), share.id());
        Instant lastLook = share.lastViewedAt();
        boolean news = last.map(SharedTraining.SharedSessionLine::startedAt)
                .map(started -> lastLook == null || started.isAfter(lastLook))
                .orElse(false);
        return new PeopleApi.PersonSummary(
                share.id(),
                name,
                label,
                share.startedAt(),
                shares(scope),
                false,
                null,
                lastLook,
                last.map(s -> new PeopleApi.PersonLastSession(s.day(), s.name(), s.startedAt()))
                        .orElse(null),
                thisWeek.size(),
                weeklyTarget,
                records,
                news);
    }

    /**
     * The share holds for the rest of the transaction (FR-SHR-07): if anything a manager's read calls
     * dropped it, the read fails before the transaction commits, and nothing it found is shown.
     */
    private void holdsToTheEnd(UUID personId, UUID shareId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                requireBound(personId, shareId);
            }
        });
    }

    private void requireBound(UUID personId, UUID shareId) {
        if (!rowLevelSecurity.boundTo(personId, shareId)) {
            throw new IllegalStateException("A manager's read lost its share before it ended");
        }
    }

    private static String name(SharingStore.PersonRef ref) {
        String preferred = ref.preferredName();
        return preferred == null || preferred.isBlank() ? "Someone" : preferred;
    }

    private Scope scope(SharingStore.ShareRow share, String name) {
        SessionRegistry registry = registries.registry(share.personId());
        Map<UUID, SessionRegistry.Category> shareable = ShareService.shareable(registry);
        List<SessionRegistry.Category> categories = share.categories().stream()
                .map(shareable::get)
                .filter(Objects::nonNull)
                .toList();
        Set<UUID> types = new HashSet<>();
        for (SessionRegistry.Category c : categories) {
            for (SessionRegistry.Type t : registry.typesIn(c)) {
                if (t.id() != null) {
                    types.add(t.id());
                }
            }
        }
        // A session with no type is of the type sessions start as (FR-TRN-39), as the person's own lists treat it.
        registry.resolve(null, null, false, true)
                .map(SessionRegistry.Type::id)
                .filter(types::contains)
                .ifPresent(untyped -> types.add(null));
        return new Scope(share, name, categories, Collections.unmodifiableSet(types), registry);
    }

    private static List<String> shares(Scope scope) {
        List<String> out = new ArrayList<>(
                scope.categories().stream().map(SessionRegistry.Category::name).toList());
        if (scope.share().body()) {
            out.add(BODY);
        }
        return out;
    }

    private static RuntimeException notFound() {
        return ShareService.problem(HttpStatus.NOT_FOUND, "No such person.");
    }
}
