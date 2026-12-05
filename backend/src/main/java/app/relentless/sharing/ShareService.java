package app.relentless.sharing;

import app.relentless.common.crypto.UserKeys;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentService;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.sessions.SessionCatalog;
import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * The person's side of sharing (SPEC FR-SHR-03, FR-SHR-04): what a code asks for, sharing, changing
 * what a manager sees, stopping, and the manager's looks. Everything runs bound to the person.
 */
@Service
public class ShareService {

    static final Duration LOOKS_KEPT_FOR_PERSON = Duration.ofDays(90);

    private final SharingStore store;
    private final RowLevelSecurity rowLevelSecurity;
    private final SessionRegistryService registries;
    private final SessionCatalog catalog;
    private final ConsentService consents;
    private final AuditService audit;
    private final UserKeys keys;
    private final SharingProperties properties;
    private final SharingAttempts attempts;
    private final Clock clock;

    ShareService(
            SharingStore store,
            RowLevelSecurity rowLevelSecurity,
            SessionRegistryService registries,
            SessionCatalog catalog,
            ConsentService consents,
            AuditService audit,
            UserKeys keys,
            SharingProperties properties,
            SharingAttempts attempts,
            Clock clock) {
        this.store = store;
        this.rowLevelSecurity = rowLevelSecurity;
        this.registries = registries;
        this.catalog = catalog;
        this.consents = consents;
        this.audit = audit;
        this.keys = keys;
        this.properties = properties;
        this.attempts = attempts;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SharingApi.SharingResponse list(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Map<UUID, SessionRegistry.Category> categories = shareable(registries.registry(userId));
        List<SharingApi.SharingEntry> shares = store.liveSharesOfPerson(userId).stream()
                .map(share -> entry(share, categories))
                .toList();
        boolean privateAccount = keys.custody(userId) == UserKeys.Custody.PRIVATE;
        return new SharingApi.SharingResponse(
                shares,
                categories.values().stream()
                        .map(c -> new SharingApi.SharingCategory(c.id(), c.key(), c.name(), c.icon()))
                        .toList(),
                !privateAccount,
                privateAccount ? "Sharing isn't available in Private yet." : null,
                properties.maxManagersPerPerson());
    }

    /** What a code asks for, with nothing saved but the person's starter categories (FR-SHR-03). */
    @Transactional
    public SharingApi.SharingPreview preview(UUID userId, String code) {
        rowLevelSecurity.bindUser(userId);
        SharingStore.FoundCode found = found(userId, code);
        registries.seed(userId);
        Map<UUID, SessionRegistry.Category> categories = shareable(registries.registry(userId));
        Set<String> asked = new LinkedHashSet<>(found.askCategories());
        List<SharingApi.SharingChoice> choices = categories.values().stream()
                .map(c -> new SharingApi.SharingChoice(c.id(), c.key(), c.name(), c.icon(), asked.contains(c.key())))
                .toList();
        Set<String> have =
                categories.values().stream().map(SessionRegistry.Category::key).collect(Collectors.toSet());
        Map<String, String> starterNames = catalog.categories().stream()
                .collect(Collectors.toMap(
                        SessionCatalog.CategorySeed::key, SessionCatalog.CategorySeed::name, (a, b) -> a));
        List<String> notRecorded = asked.stream()
                .filter(key -> !have.contains(key))
                .map(key -> starterNames.getOrDefault(key, key))
                .toList();
        return new SharingApi.SharingPreview(
                new SharingApi.SharingManager(found.displayName(), found.title()),
                choices,
                found.askBody(),
                notRecorded,
                store.liveShare(userId, found.managerId())
                        .map(SharingStore.ShareRow::id)
                        .orElse(null));
    }

    @Transactional
    public SharingApi.SharingEntry create(UUID userId, SharingApi.SharingCreateRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireAvailable(userId);
        SharingStore.FoundCode found = found(userId, request.code());
        if (store.liveShare(userId, found.managerId()).isPresent()) {
            throw problem(HttpStatus.CONFLICT, "You already share with them. Change what they see in Sharing instead.");
        }
        if (store.liveSharesOfPerson(userId).size() >= properties.maxManagersPerPerson()) {
            throw problem(
                    HttpStatus.CONFLICT,
                    "You can share with at most " + properties.maxManagersPerPerson() + " people at once.");
        }
        registries.seed(userId);
        Map<UUID, SessionRegistry.Category> categories = shareable(registries.registry(userId));
        List<UUID> chosen = chosen(request.categoryIds(), request.body(), categories);
        UUID id = UUID.randomUUID();
        store.insertShare(id, userId, found.managerId(), found.id(), chosen, request.body());
        consents.grantShare(userId, id);
        audit.record(userId, AuditActor.USER, AuditAction.SHARE_STARTED, "share", id);
        return entry(store.share(id).orElseThrow(), categories);
    }

    @Transactional
    public SharingApi.SharingEntry update(UUID userId, UUID shareId, SharingApi.SharingUpdateRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireAvailable(userId);
        SharingStore.ShareRow share = own(userId, shareId);
        Map<UUID, SessionRegistry.Category> categories = shareable(registries.registry(userId));
        List<UUID> chosen = chosen(request.categoryIds(), request.body(), categories);
        store.updateShare(share.id(), chosen, request.body());
        consents.grantShare(userId, share.id());
        audit.record(userId, AuditActor.USER, AuditAction.SHARE_CHANGED, "share", share.id());
        return entry(store.share(share.id()).orElseThrow(), categories);
    }

    /** Stops sharing at once: the manager's next request finds nothing (FR-SHR-04). */
    @Transactional
    public void stop(UUID userId, UUID shareId) {
        rowLevelSecurity.bindUser(userId);
        SharingStore.ShareRow share = own(userId, shareId);
        store.endShare(share.id(), "PERSON");
        consents.withdrawShare(userId, share.id());
        audit.record(userId, AuditActor.USER, AuditAction.SHARE_ENDED, "share", share.id());
    }

    @Transactional(readOnly = true)
    public SharingApi.SharingLooksResponse looks(UUID userId, UUID shareId) {
        rowLevelSecurity.bindUser(userId);
        SharingStore.ShareRow share = own(userId, shareId);
        return new SharingApi.SharingLooksResponse(
                store.views(share.id(), clock.instant().minus(LOOKS_KEPT_FOR_PERSON)).stream()
                        .map(r -> new SharingApi.SharingLook(SharingStore.instant(r[0]), (String) r[1]))
                        .toList());
    }

    /**
     * The categories a person can share: live ones without a panel of their own, since a panel such
     * as Money's is never shared (FR-SHR-05). Only copied rows: a starter not yet copied has no id.
     */
    static Map<UUID, SessionRegistry.Category> shareable(SessionRegistry registry) {
        return registry.categories().stream()
                .filter(c -> c.id() != null && !c.archived() && c.panel() == null)
                .collect(Collectors.toMap(
                        SessionRegistry.Category::id, Function.identity(), (a, b) -> a, java.util.LinkedHashMap::new));
    }

    private SharingApi.SharingEntry entry(SharingStore.ShareRow share, Map<UUID, SessionRegistry.Category> categories) {
        SharingStore.ManagerRow manager = store.manager(share.managerId())
                .orElse(new SharingStore.ManagerRow(share.managerId(), "Someone", "", false));
        return new SharingApi.SharingEntry(
                share.id(),
                new SharingApi.SharingManager(manager.displayName(), manager.title()),
                share.categories().stream()
                        .map(categories::get)
                        .filter(java.util.Objects::nonNull)
                        .map(c -> new SharingApi.SharingCategory(c.id(), c.key(), c.name(), c.icon()))
                        .toList(),
                share.body(),
                share.startedAt(),
                share.lastViewedAt());
    }

    private SharingStore.FoundCode found(UUID userId, String code) {
        attempts.check(userId);
        SharingStore.FoundCode found = store.findCode(code).orElse(null);
        if (found == null) {
            attempts.failed(userId);
            throw problem(HttpStatus.NOT_FOUND, "That code isn't recognised. Check it with the person who gave it.");
        }
        if (found.managerId().equals(userId)) {
            throw problem(HttpStatus.CONFLICT, "That's your own code. Give it to the people you look after.");
        }
        return found;
    }

    private SharingStore.ShareRow own(UUID userId, UUID shareId) {
        return store.share(shareId)
                .filter(s -> s.personId().equals(userId) && s.live())
                .orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "No such share."));
    }

    private void requireAvailable(UUID userId) {
        if (keys.custody(userId) == UserKeys.Custody.PRIVATE) {
            // INTEGRATION(sharing): FR-SHR-08's sealed copy lets Private accounts share; built in slice 7.
            throw problem(HttpStatus.CONFLICT, "Sharing isn't available in Private yet.");
        }
    }

    private static List<UUID> chosen(List<UUID> ids, boolean body, Map<UUID, SessionRegistry.Category> categories) {
        Set<UUID> unique = new HashSet<>(ids);
        if (!categories.keySet().containsAll(unique)) {
            throw problem(HttpStatus.BAD_REQUEST, "Only your own session categories can be shared.");
        }
        if (unique.isEmpty() && !body) {
            throw problem(HttpStatus.BAD_REQUEST, "Choose at least one thing to share.");
        }
        return categories.keySet().stream().filter(unique::contains).toList();
    }

    static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }
}
