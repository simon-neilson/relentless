package app.relentless.sharing;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
import app.relentless.training.SharedTraining;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads one person's shared data for a manager (SPEC FR-SHR-05 to FR-SHR-07). Each read binds the
 * transaction to the person, checks in that same transaction that the share is live and belongs to
 * the manager, and only then reads, through the session types of the shared categories alone.
 */
@Component
class PersonReader {

    static final String BODY = "Body measurements";

    private final SharingStore store;
    private final RowLevelSecurity rowLevelSecurity;
    private final SessionRegistryService registries;
    private final SharedTraining training;

    PersonReader(
            SharingStore store,
            RowLevelSecurity rowLevelSecurity,
            SessionRegistryService registries,
            SharedTraining training) {
        this.store = store;
        this.rowLevelSecurity = rowLevelSecurity;
        this.registries = registries;
        this.training = training;
    }

    /** What one share lets the manager see, worked out bound to the person. */
    record Scope(
            SharingStore.ShareRow share,
            List<SessionRegistry.Category> categories,
            Set<UUID> typeIds,
            SessionRegistry registry) {}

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
        rowLevelSecurity.bindUser(seen.personId());
        SharingStore.ShareRow share = store.share(shareId)
                .filter(s -> s.managerId().equals(managerId) && s.live())
                .orElseThrow(PersonReader::notFound);
        Scope scope = scope(share);
        store.recordView(share.id(), page);
        return scope;
    }

    /** One row of People, bound to the person while it reads (FR-SHR-06). Records no look. */
    @Transactional(propagation = Propagation.MANDATORY)
    PeopleApi.PersonSummary summary(UUID managerId, SharingStore.PersonRef ref) {
        rowLevelSecurity.bindUser(ref.personId());
        SharingStore.ShareRow share = store.share(ref.shareId())
                .filter(s -> s.managerId().equals(managerId))
                .orElseThrow(PersonReader::notFound);
        String preferred = ref.preferredName();
        String name = preferred == null || preferred.isBlank() ? "Someone" : preferred;
        if (!share.live() || ref.privateCustody()) {
            // INTEGRATION(sharing): a Private person's figures come from the sealed copy (FR-SHR-08), slice 7.
            return new PeopleApi.PersonSummary(
                    share.id(),
                    name,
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
        Scope scope = scope(share);
        SharedTraining.Week week = training.thisWeek(share.personId());
        var thisWeek = training.sessions(share.personId(), scope.typeIds(), week.start(), week.today());
        var last = training.lastSession(share.personId(), scope.typeIds());
        int records = training.recordsSince(share.personId(), scope.typeIds(), week.start());
        Instant lastLook = share.lastViewedAt();
        boolean news = last.map(SharedTraining.SharedSessionLine::startedAt)
                .map(started -> lastLook == null || started.isAfter(lastLook))
                .orElse(false);
        return new PeopleApi.PersonSummary(
                share.id(),
                name,
                share.startedAt(),
                shares(scope),
                false,
                null,
                lastLook,
                last.map(s -> new PeopleApi.PersonLastSession(s.day(), s.name(), s.startedAt()))
                        .orElse(null),
                thisWeek.size(),
                // INTEGRATION(sharing): the weekly target from a shared goal arrives with the goals read, slice 2.
                null,
                records,
                news);
    }

    private Scope scope(SharingStore.ShareRow share) {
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
        return new Scope(share, categories, Set.copyOf(types), registry);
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
