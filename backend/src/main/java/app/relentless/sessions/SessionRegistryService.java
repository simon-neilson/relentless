package app.relentless.sessions;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.db.TransactionMemo;
import app.relentless.sessions.SessionCatalog.Prompt;
import app.relentless.sessions.SessionCatalog.Total;
import app.relentless.sessions.SessionCategoriesApi.SessionCategoriesResponse;
import app.relentless.sessions.SessionCategoriesApi.SessionCategoryPrompt;
import app.relentless.sessions.SessionCategoriesApi.SessionCategoryView;
import app.relentless.sessions.SessionCategoriesApi.SessionMetricAlias;
import app.relentless.sessions.SessionCategoriesApi.SessionMetricView;
import app.relentless.sessions.SessionCategoriesApi.SessionTypeTotal;
import app.relentless.sessions.SessionCategoriesApi.SessionTypeView;
import app.relentless.sessions.SessionRegistry.Category;
import app.relentless.sessions.SessionRegistry.SessionMetric;
import app.relentless.sessions.SessionRegistry.Type;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each person's own session categories and types (FR-TRN-39). The starters are copied on first use,
 * as measurement types are (ADR 0001), with {@code on conflict do nothing}, so two requests at once
 * can't copy them twice and a later starter version adds what's new without overwriting anyone's
 * own. Copying also stamps the exercises, templates and Train sessions that have no type yet with
 * the type everything recorded before categories becomes.
 *
 * <p>Reading never writes: someone with no rows yet reads the starters as they'd be copied.
 */
@Service
public class SessionRegistryService {

    private static final TypeReference<List<Total>> TOTALS = new TypeReference<>() {};
    private static final TypeReference<List<Prompt>> PROMPTS = new TypeReference<>() {};

    private final EntityManager entityManager;
    private final SessionCatalog catalog;
    private final RowLevelSecurity rowLevelSecurity;
    private final JsonMapper json;
    private final SealedValues sealed;

    SessionRegistryService(
            EntityManager entityManager,
            SessionCatalog catalog,
            RowLevelSecurity rowLevelSecurity,
            JsonMapper json,
            SealedValues sealed) {
        this.entityManager = entityManager;
        this.catalog = catalog;
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
        this.sealed = sealed;
    }

    /** Your categories and types, after copying any starters you don't have yet. */
    @Transactional
    public SessionCategoriesResponse list(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        seed(userId);
        return view(registry(userId));
    }

    /** {@link #list} after a change {@code change} makes, in one transaction. */
    @Transactional
    public SessionCategoriesResponse change(UUID userId, java.util.function.Consumer<UUID> change) {
        rowLevelSecurity.bindUser(userId);
        seed(userId);
        change.accept(userId);
        entityManager.flush();
        return view(registry(userId));
    }

    /**
     * The person's registry: their rows, or the starters for someone who has none yet. Runs in the
     * caller's transaction, which is bound to the user; it only reads.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public SessionRegistry registry(UUID userId) {
        // Read once per transaction: a session's burn, kind and records each ask for it, and an
        // import asks for every session it writes. Every write here and in SessionRegistryWrites
        // forgets it.
        return TransactionMemo.getUntilChanged(key(userId), () -> load(userId));
    }

    /** The registry changed in this transaction: read it again next time. */
    static void forget(UUID userId) {
        TransactionMemo.forget(key(userId));
    }

    private static Object key(UUID userId) {
        return List.of("session-registry", userId);
    }

    private SessionRegistry load(UUID userId) {
        Map<UUID, Category> categories = new HashMap<>();
        List<Category> ordered = new ArrayList<>();
        for (Object[] row : rows("""
                select id, key, name, icon, description, burns_energy, exercise, coach_brief, prompts,
                       clinician_plans, archived_at is not null, panel
                from {h-schema}session_category
                where user_id = :user
                order by created_at, key
                """, userId)) {
            Category c = new Category(
                    (UUID) row[0],
                    (String) row[1],
                    sealed.text(userId, SessionColumns.CATEGORY_NAME, row[2]),
                    sealed.text(userId, SessionColumns.CATEGORY_ICON, row[3]),
                    sealed.text(userId, SessionColumns.CATEGORY_DESCRIPTION, row[4]),
                    (Boolean) row[5],
                    (Boolean) row[6],
                    sealed.text(userId, SessionColumns.CATEGORY_COACH_BRIEF, row[7]),
                    prompts(sealed.text(userId, SessionColumns.CATEGORY_PROMPTS, row[8])),
                    (Boolean) row[9],
                    (String) row[11],
                    (Boolean) row[10]);
            categories.put(c.id(), c);
            ordered.add(c);
        }
        if (ordered.isEmpty()) {
            return SessionRegistry.of(catalog);
        }
        List<Type> types = new ArrayList<>();
        for (Object[] row : rows("""
                select id, category_id, key, name, icon, aliases, array_to_string(set_records, ','), totals,
                       headline_total, better, burns_energy, exercise, prompts, archived_at is not null
                from {h-schema}session_type
                where user_id = :user
                order by created_at, key
                """, userId)) {
            Category category = categories.get((UUID) row[1]);
            if (category == null) {
                continue;
            }
            String prompts = sealed.text(userId, SessionColumns.TYPE_PROMPTS, row[12]);
            types.add(new Type(
                    (UUID) row[0],
                    (String) row[2],
                    category,
                    sealed.text(userId, SessionColumns.TYPE_NAME, row[3]),
                    sealed.text(userId, SessionColumns.TYPE_ICON, row[4]),
                    sealed.strings(userId, SessionColumns.TYPE_ALIASES, row[5]),
                    words((String) row[6]),
                    json.readValue(sealed.text(userId, SessionColumns.TYPE_TOTALS, row[7]), TOTALS),
                    sealed.text(userId, SessionColumns.TYPE_HEADLINE_TOTAL, row[8]),
                    SessionCatalog.Better.valueOf((String) row[9]),
                    (Boolean) row[10],
                    (Boolean) row[11],
                    prompts == null ? null : prompts(prompts),
                    (Boolean) row[13]));
        }
        return SessionRegistry.of(ordered, types, catalog);
    }

    /**
     * Copies the starters this person doesn't have yet, and stamps their untyped exercises,
     * templates and Train sessions. Safe to run twice at once.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void seed(UUID userId) {
        Query version = entityManager.createNativeQuery(
                "select coalesce(max(starter_version), 0) from {h-schema}session_category where user_id = :user");
        version.setParameter("user", userId);
        if (((Number) version.getSingleResult()).intValue() >= catalog.version()) {
            return;
        }
        for (SessionCatalog.CategorySeed c : catalog.categories()) {
            if (c.needs() == null) {
                insertCategory(userId, c);
            }
        }
        // Each live type's other words, by its key: a starter is skipped when another already uses one.
        Map<String, List<String>> words = liveWords(userId);
        for (SessionCatalog.TypeSeed t : catalog.types()) {
            insertType(userId, t, words);
        }
        if (catalog.existing() != null) {
            for (String table : List.of("exercise", "session_template", "workout_session")) {
                Query stamp = entityManager.createNativeQuery("update {h-schema}" + table + """
                         set session_type_id = (select id from {h-schema}session_type
                                                where user_id = :user and key = :existing)
                        where user_id = :user and session_type_id is null
                        """);
                stamp.setParameter("user", userId);
                stamp.setParameter("existing", catalog.existing());
                stamp.executeUpdate();
                forget(userId);
            }
        }
    }

    /**
     * Copies the starters that wait for a part of the app, such as Money, once the person turns it
     * on (FR-MON-01, FR-MON-13). Safe to run again: what they already have, changed or archived,
     * stays as it is.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void seedNeeding(UUID userId, String need) {
        seed(userId);
        Set<String> keys = new HashSet<>();
        for (SessionCatalog.CategorySeed c : catalog.categories()) {
            if (need.equals(c.needs())) {
                insertCategory(userId, c);
                keys.add(c.key());
            }
        }
        Map<String, List<String>> words = liveWords(userId);
        for (SessionCatalog.TypeSeed t : catalog.types()) {
            if (keys.contains(t.category())) {
                insertType(userId, t, words);
            }
        }
    }

    /** One starter category, unless the person has it. */
    private void insertCategory(UUID userId, SessionCatalog.CategorySeed c) {
        Query insert = entityManager.createNativeQuery("""
                insert into {h-schema}session_category (id, user_id, key, name, icon, description, burns_energy,
                    exercise, coach_brief, prompts, clinician_plans, panel, starter_version)
                values (:id, :user, :key, :name, :icon, :description, :burns, :exercise, :brief, :prompts,
                    :clinician, cast(:panel as text), :version)
                on conflict (user_id, key) do nothing
                """);
        insert.setParameter("id", UUID.randomUUID());
        insert.setParameter("user", userId);
        insert.setParameter("key", c.key());
        insert.setParameter("name", sealed.seal(userId, SessionColumns.CATEGORY_NAME, c.name()));
        insert.setParameter("icon", sealed.seal(userId, SessionColumns.CATEGORY_ICON, c.icon()));
        insert.setParameter("description", sealed.seal(userId, SessionColumns.CATEGORY_DESCRIPTION, c.description()));
        insert.setParameter("burns", c.burnsEnergy());
        insert.setParameter("exercise", c.exercise());
        insert.setParameter("brief", sealed.seal(userId, SessionColumns.CATEGORY_COACH_BRIEF, c.coachBrief()));
        insert.setParameter(
                "prompts", sealed.seal(userId, SessionColumns.CATEGORY_PROMPTS, json.writeValueAsString(c.prompts())));
        insert.setParameter("clinician", c.clinicianPlans());
        insert.setParameter("panel", c.panel());
        insert.setParameter("version", catalog.version());
        insert.executeUpdate();
        forget(userId);
    }

    /**
     * One starter type, unless the person has it or another live type already uses one of its
     * words. Its category must be there already.
     */
    private void insertType(UUID userId, SessionCatalog.TypeSeed t, Map<String, List<String>> words) {
        boolean taken = words.entrySet().stream()
                .anyMatch(o ->
                        !o.getKey().equals(t.key()) && o.getValue().stream().anyMatch(t.aliases()::contains));
        if (taken) {
            return;
        }
        Query insert = entityManager.createNativeQuery("""
                insert into {h-schema}session_type (id, user_id, category_id, key, name, icon, aliases, set_records,
                    totals, headline_total, better, burns_energy, exercise, prompts, starter_version)
                select :id, :user, c.id, :key, :name, nullif(:icon, ''::bytea), :aliases,
                    string_to_array(:records, ','), :totals, nullif(:headline, ''::bytea), :better,
                    case :burns when 'true' then true when 'false' then false end,
                    case :exercise when 'true' then true when 'false' then false end,
                    nullif(:prompts, ''::bytea), :version
                from {h-schema}session_category c
                where c.user_id = :user and c.key = :category
                on conflict (user_id, key) do nothing
                """);
        insert.setParameter("id", UUID.randomUUID());
        insert.setParameter("user", userId);
        insert.setParameter("category", t.category());
        insert.setParameter("key", t.key());
        insert.setParameter("name", sealed.seal(userId, SessionColumns.TYPE_NAME, t.name()));
        insert.setParameter("icon", sealedOrNone(userId, SessionColumns.TYPE_ICON, t.icon()));
        insert.setParameter(
                "aliases", sealed.seal(userId, SessionColumns.TYPE_ALIASES, json.writeValueAsString(t.aliases())));
        insert.setParameter("records", String.join(",", t.setRecords()));
        insert.setParameter(
                "totals", sealed.seal(userId, SessionColumns.TYPE_TOTALS, json.writeValueAsString(t.totals())));
        insert.setParameter("headline", sealedOrNone(userId, SessionColumns.TYPE_HEADLINE_TOTAL, t.headline()));
        insert.setParameter("better", t.better().name());
        insert.setParameter(
                "burns", t.burnsEnergy() == null ? "" : t.burnsEnergy().toString());
        insert.setParameter("exercise", t.exercise() == null ? "" : t.exercise().toString());
        insert.setParameter(
                "prompts",
                sealedOrNone(
                        userId,
                        SessionColumns.TYPE_PROMPTS,
                        t.prompts() == null ? null : json.writeValueAsString(t.prompts())));
        insert.setParameter("version", catalog.version());
        if (insert.executeUpdate() > 0) {
            words.put(t.key(), t.aliases());
        }
        forget(userId);
    }

    /** The person's categories and types as the API shows them. */
    public SessionCategoriesResponse view(SessionRegistry registry) {
        Map<String, List<SessionMetricView>> byOwner = new HashMap<>();
        for (SessionMetric m : registry.metrics()) {
            String owner = m.type() == null
                    ? "c:" + m.category().key()
                    : "t:" + m.type().key();
            byOwner.computeIfAbsent(owner, k -> new ArrayList<>())
                    .add(new SessionMetricView(m.name(), m.label(), m.unit(), m.additive()));
        }
        List<SessionCategoryView> categories = new ArrayList<>();
        for (Category c : registry.categories()) {
            List<SessionTypeView> types = new ArrayList<>();
            for (Type t : registry.typesIn(c)) {
                types.add(new SessionTypeView(
                        t.id(),
                        t.key(),
                        t.name(),
                        t.iconOrCategory(),
                        t.aliases(),
                        t.setRecords(),
                        t.totals().stream()
                                .map(x -> new SessionTypeTotal(
                                        x.key(),
                                        x.name(),
                                        x.unit(),
                                        x.from().name(),
                                        x.per() == null ? null : x.per().name(),
                                        x.report().name(),
                                        x.better().name()))
                                .toList(),
                        t.headline(),
                        t.better().name(),
                        t.burns(),
                        t.countsAsExercise(),
                        prompts(t.prompts() != null ? t.prompts() : c.prompts()),
                        t.burnsEnergy() != null || t.exercise() != null,
                        t.archived(),
                        byOwner.getOrDefault("t:" + t.key(), List.of())));
            }
            categories.add(new SessionCategoryView(
                    c.id(),
                    c.key(),
                    c.name(),
                    c.icon(),
                    c.description(),
                    c.burnsEnergy(),
                    c.exercise(),
                    c.coachBrief(),
                    prompts(c.prompts()),
                    c.clinicianPlans(),
                    c.panel(),
                    c.archived(),
                    byOwner.getOrDefault("c:" + c.key(), List.of()),
                    types,
                    catalog.offeredAtSetup(c.key())));
        }
        List<SessionMetricAlias> older = new ArrayList<>();
        for (SessionCatalog.MetricName m : registry.olderNames()) {
            registry.metric(m.name())
                    .ifPresent(found ->
                            older.add(new SessionMetricAlias(m.name(), m.metric(), found.label(), found.unit())));
        }
        return new SessionCategoriesResponse(
                categories, older, registry.attendance().orElse(null), catalog.setupNeeds());
    }

    private static List<SessionCategoryPrompt> prompts(List<Prompt> prompts) {
        return prompts.stream()
                .map(p -> new SessionCategoryPrompt(p.text(), p.everyMinutes()))
                .toList();
    }

    private List<Prompt> prompts(String value) {
        return value == null ? List.of() : json.readValue(value, PROMPTS);
    }

    /**
     * The other words of each of the person's live types, by its key, opened: to check a type's words
     * against, since they can't be compared in the database.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<String, List<String>> liveWords(UUID userId) {
        Map<String, List<String>> words = new LinkedHashMap<>();
        for (Object[] row : rows("""
                select key, aliases from {h-schema}session_type
                where user_id = :user and archived_at is null
                order by created_at, key
                """, userId)) {
            words.put((String) row[0], sealed.strings(userId, SessionColumns.TYPE_ALIASES, row[1]));
        }
        return words;
    }

    /** The bytes to store for a value that may be missing: none, which the insert stores as null. */
    private byte[] sealedOrNone(UUID userId, String column, String value) {
        return value == null || value.isEmpty() ? new byte[0] : sealed.seal(userId, column, value);
    }

    private static List<String> words(String joined) {
        return joined == null || joined.isEmpty() ? List.of() : Arrays.asList(joined.split(","));
    }

    @SuppressWarnings("unchecked")
    private List<Object[]> rows(String sql, UUID userId) {
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter("user", userId);
        return (List<Object[]>) query.getResultList();
    }
}
