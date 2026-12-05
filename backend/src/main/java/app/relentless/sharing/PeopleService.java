package app.relentless.sharing;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentProperties;
import app.relentless.consent.ConsentService;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.sessions.SessionCatalog;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The manager's side of sharing (SPEC FR-SHR-01, FR-SHR-02, FR-SHR-06, FR-SHR-09): their profile and
 * terms, their code, and the people sharing with them. What a manager reads of one person is {@link
 * PersonReader}'s.
 */
@Service
public class PeopleService {

    static final String CODE_FIELD = "manager_code.code";
    static final String LABEL_FIELD = "share.label";

    /** Titles to pick from; any other can be typed. Data, not roles: nothing depends on the title. */
    static final List<String> TITLE_SUGGESTIONS = List.of(
            "Personal trainer", "Strength coach", "Physio", "Running coach", "Music teacher", "Tutor", "Parent");

    private final SharingStore store;
    private final RowLevelSecurity rowLevelSecurity;
    private final ConsentService consents;
    private final ConsentProperties consentVersions;
    private final AuditService audit;
    private final FieldCipher cipher;
    private final SessionCatalog catalog;
    private final PersonReader reader;

    PeopleService(
            SharingStore store,
            RowLevelSecurity rowLevelSecurity,
            ConsentService consents,
            ConsentProperties consentVersions,
            AuditService audit,
            FieldCipher cipher,
            SessionCatalog catalog,
            PersonReader reader) {
        this.store = store;
        this.rowLevelSecurity = rowLevelSecurity;
        this.consents = consents;
        this.consentVersions = consentVersions;
        this.audit = audit;
        this.cipher = cipher;
        this.catalog = catalog;
        this.reader = reader;
    }

    @Transactional(readOnly = true)
    public SharingApi.ManagerProfileResponse profile(UUID managerId) {
        rowLevelSecurity.bindUser(managerId);
        return profileBound(managerId);
    }

    @Transactional
    public SharingApi.ManagerProfileResponse updateProfile(UUID managerId, SharingApi.ManagerProfileUpdate update) {
        rowLevelSecurity.bindUser(managerId);
        store.updateManager(
                managerId, update.displayName().strip(), update.title().strip());
        return profileBound(managerId);
    }

    @Transactional
    public SharingApi.ManagerProfileResponse acceptTerms(UUID managerId, int version) {
        rowLevelSecurity.bindUser(managerId);
        consents.grantBound(managerId, ConsentKind.MANAGER_TERMS, version);
        return profileBound(managerId);
    }

    /** Everyone sharing with the manager, and their code (FR-SHR-06). */
    @Transactional(readOnly = true)
    public PeopleApi.PeopleResponse people(UUID managerId) {
        rowLevelSecurity.bindUser(managerId);
        List<SharingStore.PersonRef> refs = store.people();
        PeopleApi.PeopleCode code = codeBound(managerId);
        long joined = store.referralCount();
        Map<UUID, String> labels = new HashMap<>();
        store.sealedLabels(managerId)
                .forEach((shareId, stored) -> labels.put(shareId, cipher.decrypt(managerId, LABEL_FIELD, stored)));
        List<PeopleApi.PersonSummary> people = new ArrayList<>();
        for (SharingStore.PersonRef ref : refs) {
            // Each person's figures are read bound to them, and only from a live share (FR-SHR-07).
            people.add(reader.summary(managerId, ref, labels.get(ref.shareId())));
        }
        rowLevelSecurity.leaveShare(managerId);
        return new PeopleApi.PeopleResponse(people, code, joined);
    }

    @Transactional(readOnly = true)
    public PeopleApi.PeopleCode code(UUID managerId) {
        rowLevelSecurity.bindUser(managerId);
        PeopleApi.PeopleCode code = codeBound(managerId);
        if (code == null) {
            throw ShareService.problem(HttpStatus.NOT_FOUND, "No code yet.");
        }
        return code;
    }

    /** The categories a code can ask for: the starters, none with a panel of its own (FR-SHR-05). */
    public PeopleApi.PeopleAskOptions askOptions() {
        return new PeopleApi.PeopleAskOptions(catalog.categories().stream()
                .filter(c -> c.panel() == null && c.needs() == null)
                .map(c -> new PeopleApi.PeopleAsk(c.key(), c.name()))
                .toList());
    }

    /** A new code with this ask; the old one stops letting anyone new in (FR-SHR-02). */
    @Transactional
    public PeopleApi.PeopleCode newCode(UUID managerId, PeopleApi.PeopleCodeRequest request) {
        rowLevelSecurity.bindUser(managerId);
        if (!consents.isCurrent(managerId, ConsentKind.MANAGER_TERMS)) {
            throw ShareService.problem(HttpStatus.CONFLICT, "Accept the Manager terms first.");
        }
        Map<String, String> offered = askOptions().categories().stream()
                .collect(Collectors.toMap(PeopleApi.PeopleAsk::key, PeopleApi.PeopleAsk::name));
        List<String> ask = new ArrayList<>(new LinkedHashSet<>(request.categoryKeys()));
        if (!offered.keySet().containsAll(ask)) {
            throw ShareService.problem(HttpStatus.BAD_REQUEST, "A code can ask only for the listed categories.");
        }
        store.voidCodes(managerId);
        String code = SharingStore.newCode();
        UUID id = UUID.randomUUID();
        store.insertCode(id, managerId, code, cipher.encrypt(managerId, CODE_FIELD, code), ask, request.body());
        audit.record(managerId, AuditActor.USER, AuditAction.MANAGER_CODE_CREATED, "manager_code", id);
        return codeBound(managerId);
    }

    /**
     * "I'm here for the people I look after", or "Use Relentless for yourself" (FR-SHR-01). Only what
     * the apps show changes: nothing of the manager's own record is touched.
     */
    @Transactional
    public SharingApi.ManagerProfileResponse setManagerOnly(UUID managerId, boolean managerOnly) {
        rowLevelSecurity.bindUser(managerId);
        if (store.manager(managerId).isEmpty()) {
            throw ShareService.problem(HttpStatus.NOT_FOUND, "Not a manager.");
        }
        store.setManagerOnly(managerId, managerOnly);
        return profileBound(managerId);
    }

    /**
     * The manager's own label for a person (FR-SHR-06), encrypted with the manager's data key. Blank
     * clears it. The person never sees it.
     */
    @Transactional
    public void label(UUID managerId, UUID shareId, @Nullable String label) {
        rowLevelSecurity.bindUser(managerId);
        SharingStore.ShareRow share = store.share(shareId)
                .filter(s -> s.managerId().equals(managerId) && s.live())
                .orElseThrow(() -> ShareService.problem(HttpStatus.NOT_FOUND, "No such person."));
        String text = label == null ? "" : label.strip();
        store.setLabel(share.id(), text.isEmpty() ? null : cipher.encrypt(managerId, LABEL_FIELD, text));
    }

    /** The manager stops following someone; the person's data is unchanged (FR-SHR-09). */
    @Transactional
    public void remove(UUID managerId, UUID shareId) {
        rowLevelSecurity.bindUser(managerId);
        SharingStore.ShareRow share = store.share(shareId)
                .filter(s -> s.managerId().equals(managerId) && s.live())
                .orElseThrow(() -> ShareService.problem(HttpStatus.NOT_FOUND, "No such person."));
        store.endShare(share.id(), "MANAGER");
        audit.record(managerId, AuditActor.USER, AuditAction.SHARE_ENDED, "share", share.id());
        rowLevelSecurity.bindUser(share.personId());
        consents.withdrawShare(share.personId(), share.id());
        rowLevelSecurity.bindUser(managerId);
    }

    private SharingApi.ManagerProfileResponse profileBound(UUID managerId) {
        SharingStore.ManagerRow manager = store.manager(managerId)
                .orElseThrow(() -> ShareService.problem(HttpStatus.NOT_FOUND, "Not a manager."));
        return new SharingApi.ManagerProfileResponse(
                manager.displayName(),
                manager.title(),
                consents.isCurrent(managerId, ConsentKind.MANAGER_TERMS),
                consentVersions.currentVersion(ConsentKind.MANAGER_TERMS),
                TITLE_SUGGESTIONS,
                manager.managerOnly());
    }

    private PeopleApi.PeopleCode codeBound(UUID managerId) {
        return store.liveCode(managerId)
                .map(row -> {
                    Map<String, String> names = catalog.categories().stream()
                            .collect(Collectors.toMap(
                                    SessionCatalog.CategorySeed::key, SessionCatalog.CategorySeed::name, (a, b) -> a));
                    return new PeopleApi.PeopleCode(
                            cipher.decrypt(managerId, CODE_FIELD, row.sealedCode()),
                            row.askCategories().stream()
                                    .map(key -> new PeopleApi.PeopleAsk(key, names.getOrDefault(key, key)))
                                    .toList(),
                            row.askBody(),
                            store.referralCount());
                })
                .orElse(null);
    }
}
