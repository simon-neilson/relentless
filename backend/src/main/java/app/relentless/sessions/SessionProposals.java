package app.relentless.sessions;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.Provenance;
import app.relentless.sessions.SessionCatalog.Total;
import app.relentless.sessions.SessionCategoriesApi.ProposedSession;
import app.relentless.sessions.SessionCategoriesApi.ProposedTotal;
import app.relentless.sessions.SessionCategoriesApi.SessionCategoryInput;
import app.relentless.sessions.SessionCategoriesApi.SessionProposalView;
import app.relentless.sessions.SessionCategoriesApi.SessionProposalsResponse;
import app.relentless.sessions.SessionCategoriesApi.SessionTypeInput;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Categories and types the coach or the Log assistant proposes (FR-TRN-39). Nothing is saved until
 * the person accepts: then the category or type is added, and the session they said they did is
 * logged with it. A rejected one saves nothing.
 */
@Service
public class SessionProposals {

    /** The field the payload and reason are encrypted under; see {@link FieldCipher}. */
    static final String PAYLOAD_FIELD = "session_proposal.payload";

    static final String REASON_FIELD = "session_proposal.reason";

    /** What a proposal holds. */
    record Payload(
            SessionCategoryInput category,
            String categoryKey,
            SessionTypeInput type,
            ProposedSession session,
            UUID typeId,
            List<ProposedSession> sessions,
            List<ProposedTotal> totals) {

        Payload(SessionCategoryInput category, String categoryKey, SessionTypeInput type, ProposedSession session) {
            this(category, categoryKey, type, session, null, null, null);
        }

        /** Sessions or totals read from a page (FR-SRC-06). */
        boolean page() {
            return sessions != null || totals != null;
        }
    }

    /** A page's sessions: the most one page can propose. */
    static final int PAGE_SESSIONS = 60;

    /** A page's totals: the most one page can propose. */
    static final int PAGE_TOTALS = 20;

    /** The registry key of a page you share (sources/sources.yml). */
    static final String PAGE_SOURCE = "shared_page";

    /** Who proposed it. */
    public enum Source {
        COACH,
        ASSISTANT
    }

    private final EntityManager entityManager;
    private final RowLevelSecurity rowLevelSecurity;
    private final SessionRegistryService registries;
    private final SessionRegistryWrites writes;
    private final EntryService entries;
    private final FieldCipher cipher;
    private final JsonMapper json;
    private final SealedValues sealed;

    SessionProposals(
            EntityManager entityManager,
            RowLevelSecurity rowLevelSecurity,
            SessionRegistryService registries,
            SessionRegistryWrites writes,
            EntryService entries,
            FieldCipher cipher,
            JsonMapper json,
            SealedValues sealed) {
        this.entityManager = entityManager;
        this.rowLevelSecurity = rowLevelSecurity;
        this.registries = registries;
        this.writes = writes;
        this.entries = entries;
        this.cipher = cipher;
        this.json = json;
        this.sealed = sealed;
    }

    /** Proposes a new category, for a type or a session that fits none the person has. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID proposeCategory(UUID userId, SessionCategoryInput category, String reason, Source source) {
        checkCategory(userId, category);
        return save(userId, new Payload(category, null, null, null), reason, source);
    }

    /**
     * Proposes a new type in one of the person's categories ({@code categoryKey}) or in a new one
     * ({@code category}), with the session they said they did, if any.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID proposeType(
            UUID userId,
            String categoryKey,
            SessionCategoryInput category,
            SessionTypeInput type,
            ProposedSession session,
            String reason,
            Source source) {
        registries.seed(userId);
        if ((categoryKey == null) == (category == null)) {
            throw invalid("Give either the key of one of their categories or a new category.");
        }
        if (category != null) {
            checkCategory(userId, category);
        } else {
            boolean live = registries.registry(userId).categories().stream()
                    .anyMatch(c -> c.key().equals(categoryKey) && !c.archived());
            if (!live) {
                throw invalid("They have no category with that key. Propose a new one instead.");
            }
        }
        if (type == null) {
            throw invalid("A proposed type needs its name and what it records.");
        }
        writes.check(userId, type);
        boolean taken = registries.registry(userId).types().stream()
                .anyMatch(t ->
                        !t.archived() && t.name().equalsIgnoreCase(type.name().strip()));
        if (taken) {
            throw invalid("They already have a session type by that name. Use it.");
        }
        if (session != null && (session.date() == null || session.minutes() == null || session.minutes() < 1)) {
            throw invalid("A session needs its date and minutes.");
        }
        return save(userId, new Payload(category, categoryKey, type, session), reason, source);
    }

    /**
     * Proposes what a page the person shared shows (FR-SRC-06), for one of their types: the sessions
     * it gives a day and a length for, and the figures it shows that aren't sessions, such as a
     * progress count, as the type's totals on the day they were read (FR-SRC-04). A total the type
     * doesn't have yet is added to it on a yes. Everything is estimated (P3) and nothing is saved
     * until they accept. A figure never becomes a session.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID proposePage(
            UUID userId,
            String typeKey,
            List<ProposedSession> sessions,
            List<ProposedTotal> totals,
            String reason,
            Source source,
            LocalDate today) {
        registries.seed(userId);
        SessionRegistry.Type type = registries
                .registry(userId)
                .type(typeKey == null ? "" : typeKey)
                .filter(t -> !t.archived() && !t.category().archived())
                .orElseThrow(() -> invalid("They have no session type with that key. Read their types first."));
        sessions = sessions == null ? List.of() : sessions;
        totals = totals == null ? List.of() : totals;
        if (sessions.isEmpty() && totals.isEmpty()) {
            throw invalid("Give the sessions the page shows, each with its day and minutes, or the figures it shows.");
        }
        if (sessions.size() > PAGE_SESSIONS) {
            throw invalid("At most " + PAGE_SESSIONS + " sessions from one page.");
        }
        for (ProposedSession s : sessions) {
            if (s.date() == null || s.minutes() == null || s.minutes() < 1 || s.minutes() > 1440) {
                throw invalid("Each session needs the day it happened and how many minutes it took.");
            }
            if (s.date().isAfter(today)) {
                throw invalid("A page only shows what was done, never a day ahead.");
            }
        }
        List<ProposedTotal> checked = checkTotals(type, totals, today);
        return save(
                userId,
                new Payload(
                        null, null, null, null, type.id(), List.copyOf(sessions), checked.isEmpty() ? null : checked),
                reason,
                source);
    }

    /**
     * Checks a page's figures against the type's totals: one it has must be one a source records,
     * and a new one needs a name and a unit. Each is read on a day that has been, once a day.
     */
    private static List<ProposedTotal> checkTotals(
            SessionRegistry.Type type, List<ProposedTotal> totals, LocalDate today) {
        if (totals.size() > PAGE_TOTALS) {
            throw invalid("At most " + PAGE_TOTALS + " figures from one page.");
        }
        List<ProposedTotal> checked = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Map<String, Total> added = new HashMap<>();
        for (ProposedTotal t : totals) {
            String key = t.key() == null ? "" : t.key().strip();
            if (!SessionCatalog.KEY.matcher(key).matches() || SessionCatalog.MEASURES.contains(key)) {
                throw invalid("A figure's key is lower case letters, digits and underscores, and not a measure.");
            }
            if (t.date() == null
                    || t.value() == null
                    || t.value().signum() < 0
                    || t.value().abs().compareTo(MAX_FIGURE) > 0) {
                throw invalid("Each figure needs the day it was read and a value of at least nought.");
            }
            if (t.date().isAfter(today)) {
                throw invalid("A page only shows what was done, never a day ahead.");
            }
            if (!seen.add(key + "@" + t.date())) {
                throw invalid("Give each figure once a day.");
            }
            Total total = type.totals().stream()
                    .filter(x -> x.key().equals(key))
                    .findFirst()
                    .orElseGet(() -> added.computeIfAbsent(key, k -> newTotal(k, t)));
            if (total.from() != SessionCatalog.Source.RECORDED) {
                throw invalid("That total is worked out from the type's sessions. Give it a key of its own.");
            }
            checked.add(new ProposedTotal(
                    key, total.name(), total.unit(), total.report().name(), t.value(), t.date()));
        }
        return checked;
    }

    /** The largest figure a page can give. */
    private static final BigDecimal MAX_FIGURE = BigDecimal.valueOf(1_000_000_000L);

    private static Total newTotal(String key, ProposedTotal t) {
        String name = t.name() == null ? "" : t.name().strip();
        String unit = t.unit() == null ? "" : t.unit().strip();
        if (name.isEmpty() || name.length() > 40 || unit.isEmpty() || unit.length() > 20) {
            throw invalid("A figure the type has no total for yet needs a name of up to 40 characters and a unit.");
        }
        SessionCatalog.Report report;
        try {
            report = t.report() == null || t.report().isBlank()
                    ? SessionCatalog.Report.LATEST
                    : SessionCatalog.Report.valueOf(t.report().strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            report = null;
        }
        if (report == null || report == SessionCatalog.Report.RATE) {
            throw invalid("A page's figure is reported as LATEST, BEST or SUM.");
        }
        return new Total(key, name, unit, SessionCatalog.Source.RECORDED, null, report, SessionCatalog.Better.MORE);
    }

    /** The person's proposals waiting for an answer, newest first. */
    @Transactional
    public SessionProposalsResponse pending(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Query q = entityManager.createNativeQuery("""
                select id, payload, reason, status, source, created_at, decided_at
                from {h-schema}session_proposal
                where user_id = :user and status = 'PENDING'
                order by created_at desc
                """);
        q.setParameter("user", userId);
        List<SessionProposalView> views = new ArrayList<>();
        for (Object row : q.getResultList()) {
            views.add(view(userId, (Object[]) row));
        }
        return new SessionProposalsResponse(views);
    }

    /** Every proposal, answered or not, for the export (FR-DATA-01). Runs bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<SessionProposalView> all(UUID userId) {
        Query q = entityManager.createNativeQuery("""
                select id, payload, reason, status, source, created_at, decided_at
                from {h-schema}session_proposal where user_id = :user order by created_at
                """);
        q.setParameter("user", userId);
        List<SessionProposalView> views = new ArrayList<>();
        for (Object row : q.getResultList()) {
            views.add(view(userId, (Object[]) row));
        }
        return views;
    }

    /** Adds what was proposed, and logs the session it carries. */
    @Transactional
    public SessionProposalView accept(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        Object[] row = pendingRow(userId, id);
        Payload p = payload(userId, (String) row[1]);
        if (p.page()) {
            logPage(userId, p);
            decide(userId, id, "ACCEPTED");
            return view(userId, pendingOrAny(userId, id));
        }
        UUID categoryId;
        if (p.category() != null) {
            categoryId = writes.createCategory(userId, p.category());
        } else {
            String key = p.categoryKey();
            categoryId = registries.registry(userId).categories().stream()
                    .filter(c -> c.key().equals(key) && !c.archived())
                    .map(SessionRegistry.Category::id)
                    .findFirst()
                    .orElseThrow(() -> Problems.conflict("That category has gone since. Reject this one."));
        }
        if (p.type() != null) {
            UUID typeId = writes.createType(userId, categoryId, p.type());
            if (p.session() != null) {
                log(userId, typeId, p.type().name().strip(), p.session());
            }
        }
        decide(userId, id, "ACCEPTED");
        return view(userId, pendingOrAny(userId, id));
    }

    /** Saves nothing, and says so. */
    @Transactional
    public SessionProposalView reject(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        pendingRow(userId, id);
        decide(userId, id, "REJECTED");
        return view(userId, pendingOrAny(userId, id));
    }

    /** The session they said they did, as an activity of the new type (FR-TRN-45: only what was done). */
    private void log(UUID userId, UUID typeId, String name, ProposedSession s) {
        String word = SessionRegistryWrites.slug(name);
        entries.logBound(
                userId,
                List.of(new EntriesApi.EntryInput(
                        EntryKind.ACTIVITY,
                        s.date(),
                        s.time(),
                        name,
                        null,
                        null,
                        null,
                        null,
                        new EntriesApi.ActivityFields(
                                word, BigDecimal.valueOf(s.minutes()), null, s.distanceKm(), null, null, typeId),
                        null)),
                ChangeMeta.of(ChangeOrigin.COACH).withDescription("Logged " + name.toLowerCase(Locale.ROOT)));
    }

    /**
     * A page's sessions, as estimated sessions of its type (P3). One already there, of the same type
     * on the same day with the same minutes, isn't added again, so sharing a page twice adds nothing.
     * Like any connected source's session, it carries no burn.
     */
    private void logPage(UUID userId, Payload p) {
        SessionRegistry.Type type = registries.registry(userId).types().stream()
                .filter(t -> p.typeId().equals(t.id())
                        && !t.archived()
                        && !t.category().archived())
                .findFirst()
                .orElseThrow(() -> Problems.conflict("That session type has gone since. Reject this one."));
        List<EntriesApi.EntryInput> inputs = new ArrayList<>();
        for (ProposedSession s : p.sessions() == null ? List.<ProposedSession>of() : p.sessions()) {
            boolean there = entries.entriesBound(userId, s.date(), s.date(), Set.of(EntryKind.ACTIVITY), false).stream()
                    .anyMatch(e -> e.activity() != null
                            && e.activity().session() != null
                            && type.key().equals(e.activity().session().type())
                            && e.activity().durationMin() != null
                            && e.activity().durationMin().intValue() == s.minutes());
            if (there) {
                continue;
            }
            inputs.add(new EntriesApi.EntryInput(
                    EntryKind.ACTIVITY,
                    s.date(),
                    s.time(),
                    type.name(),
                    Provenance.ESTIMATED,
                    null,
                    List.of("Read from a page you shared"),
                    null,
                    new EntriesApi.ActivityFields(
                            type.key(), BigDecimal.valueOf(s.minutes()), null, s.distanceKm(), null, null, type.id()),
                    null));
        }
        if (!inputs.isEmpty()) {
            entries.logBound(
                    userId,
                    inputs,
                    new ChangeMeta(
                            ChangeOrigin.SOURCE, "Read from a page you shared", null, null, "A page you shared", null));
        }
        if (p.totals() != null) {
            saveTotals(userId, type, p.totals());
        }
    }

    /**
     * A page's figures, as the type's totals on the days they were read (FR-SRC-04), estimated (P3).
     * A total the type doesn't have yet is added to it first. A figure read again for the same day
     * replaces the one before, so sharing a page twice adds nothing.
     */
    private void saveTotals(UUID userId, SessionRegistry.Type type, List<ProposedTotal> totals) {
        List<Total> added = new ArrayList<>();
        for (ProposedTotal t : totals) {
            boolean has = type.totals().stream().anyMatch(x -> x.key().equals(t.key()))
                    || added.stream().anyMatch(x -> x.key().equals(t.key()));
            if (!has) {
                added.add(newTotal(t.key(), t));
            }
        }
        if (!added.isEmpty()) {
            writes.addTotals(userId, type.id(), added);
        }
        for (ProposedTotal t : totals) {
            Total total = type.totals().stream()
                    .filter(x -> x.key().equals(t.key()))
                    .findFirst()
                    .or(() ->
                            added.stream().filter(x -> x.key().equals(t.key())).findFirst())
                    .orElseThrow();
            if (total.from() != SessionCatalog.Source.RECORDED) {
                throw Problems.conflict("That total has changed since. Reject this one.");
            }
            if (t.value() == null
                    || t.value().signum() < 0
                    || total.unit().isBlank()
                    || total.unit().length() > 20) {
                throw invalid("A total's value is zero or more, in a unit of up to 20 characters.");
            }
            saveTotal(userId, type.id(), t.date(), total, t.value());
        }
    }

    /**
     * One reading of a total a day: a page read again the same day replaces what it read before. The
     * total's name is encrypted, so the day's reading is found in code, holding the type's row so two
     * at once can't both add one.
     */
    private void saveTotal(UUID userId, UUID typeId, LocalDate day, Total total, BigDecimal value) {
        entityManager
                .createNativeQuery(
                        "select id from {h-schema}session_type where id = :type and user_id = :user for update")
                .setParameter("type", typeId)
                .setParameter("user", userId)
                .getResultList();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager
                .createNativeQuery("""
                        select id, name from {h-schema}session_total
                        where user_id = :user and session_type_id = :type and occurred_on = :day
                          and activity_entry_id is null
                        """)
                .setParameter("user", userId)
                .setParameter("type", typeId)
                .setParameter("day", day)
                .getResultList();
        UUID existing = rows.stream()
                .filter(r -> total.key().equals(sealed.text(userId, SessionColumns.TOTAL_NAME, r[1])))
                .map(r -> (UUID) r[0])
                .findFirst()
                .orElse(null);
        byte[] figure = sealed.seal(userId, SessionColumns.TOTAL_VALUE, value.toPlainString());
        byte[] unit = sealed.seal(userId, SessionColumns.TOTAL_UNIT, total.unit());
        if (existing != null) {
            entityManager
                    .createNativeQuery("""
                            update {h-schema}session_total
                            set value = :value, unit = :unit, source = :source, provenance = 'ESTIMATED',
                                updated_at = now()
                            where id = :id and user_id = :user
                            """)
                    .setParameter("value", figure)
                    .setParameter("unit", unit)
                    .setParameter("source", PAGE_SOURCE)
                    .setParameter("id", existing)
                    .setParameter("user", userId)
                    .executeUpdate();
            return;
        }
        entityManager
                .createNativeQuery("""
                        insert into {h-schema}session_total
                            (id, user_id, session_type_id, occurred_on, name, value, unit, source, provenance)
                        values (:id, :user, :type, :day, :name, :value, :unit, :source, 'ESTIMATED')
                        """)
                .setParameter("id", UUID.randomUUID())
                .setParameter("user", userId)
                .setParameter("type", typeId)
                .setParameter("day", day)
                .setParameter("name", sealed.seal(userId, SessionColumns.TOTAL_NAME, total.key()))
                .setParameter("value", figure)
                .setParameter("unit", unit)
                .setParameter("source", PAGE_SOURCE)
                .executeUpdate();
    }

    private void checkCategory(UUID userId, SessionCategoryInput category) {
        if (category.name() == null
                || category.name().isBlank()
                || category.name().strip().length() > 60
                || category.burnsEnergy() == null
                || category.exercise() == null) {
            throw invalid("A category needs a name, and whether it burns energy and counts as exercise.");
        }
        if (category.coachBrief() != null && category.coachBrief().length() > 1000) {
            throw invalid("How the coach treats it is at most 1,000 characters.");
        }
        registries.seed(userId);
        boolean taken = registries.registry(userId).categories().stream()
                .anyMatch(c -> !c.archived()
                        && c.name().equalsIgnoreCase(category.name().strip()));
        if (taken) {
            throw invalid("They already have a category by that name. Use its key.");
        }
    }

    private UUID save(UUID userId, Payload payload, String reason, Source source) {
        String why = reason == null ? "" : reason.strip();
        if (why.length() > 500) {
            why = why.substring(0, 500);
        }
        UUID id = UUID.randomUUID();
        Query insert = entityManager.createNativeQuery("""
                insert into {h-schema}session_proposal (id, user_id, payload, reason, status, source)
                values (:id, :user, :payload, :reason, 'PENDING', :source)
                """);
        insert.setParameter("id", id);
        insert.setParameter("user", userId);
        insert.setParameter("payload", cipher.encrypt(userId, PAYLOAD_FIELD, json.writeValueAsString(payload)));
        insert.setParameter("reason", cipher.encrypt(userId, REASON_FIELD, why));
        insert.setParameter("source", source.name());
        insert.executeUpdate();
        return id;
    }

    private Object[] pendingRow(UUID userId, UUID id) {
        Object[] row = pendingOrAny(userId, id);
        if (!"PENDING".equals(row[3])) {
            throw Problems.conflict("This proposal has already been answered.");
        }
        return row;
    }

    private Object[] pendingOrAny(UUID userId, UUID id) {
        Query q = entityManager.createNativeQuery("""
                select id, payload, reason, status, source, created_at, decided_at
                from {h-schema}session_proposal where id = :id and user_id = :user
                """);
        q.setParameter("id", id);
        q.setParameter("user", userId);
        List<?> found = q.getResultList();
        if (found.isEmpty()) {
            throw Problems.notFound("Proposal not found.");
        }
        return (Object[]) found.getFirst();
    }

    private void decide(UUID userId, UUID id, String status) {
        Query q = entityManager.createNativeQuery("""
                update {h-schema}session_proposal set status = :status, decided_at = now()
                where id = :id and user_id = :user
                """);
        q.setParameter("status", status);
        q.setParameter("id", id);
        q.setParameter("user", userId);
        q.executeUpdate();
    }

    private Payload payload(UUID userId, String stored) {
        return json.readValue(cipher.decrypt(userId, PAYLOAD_FIELD, stored), Payload.class);
    }

    private SessionProposalView view(UUID userId, Object[] row) {
        Payload p = payload(userId, (String) row[1]);
        return new SessionProposalView(
                (UUID) row[0],
                p.page() ? "PAGE" : p.type() == null ? "CATEGORY" : "TYPE",
                p.category(),
                p.categoryKey(),
                p.type(),
                p.session(),
                p.typeId(),
                p.sessions(),
                p.totals(),
                cipher.decrypt(userId, REASON_FIELD, (String) row[2]),
                (String) row[3],
                (String) row[4],
                instant(row[5]),
                instant(row[6]));
    }

    private static Instant instant(Object value) {
        return switch (value) {
            case null -> null;
            case Instant i -> i;
            case Timestamp t -> t.toInstant();
            case java.time.OffsetDateTime o -> o.toInstant();
            default -> throw new IllegalStateException("Unexpected time " + value.getClass());
        };
    }

    private static org.springframework.web.ErrorResponseException invalid(String detail) {
        return Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, detail);
    }
}
