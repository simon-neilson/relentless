package app.relentless.sessions;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.web.Problems;
import app.relentless.sessions.SessionCatalog.Better;
import app.relentless.sessions.SessionCatalog.Report;
import app.relentless.sessions.SessionCatalog.SetRecord;
import app.relentless.sessions.SessionCatalog.Source;
import app.relentless.sessions.SessionCatalog.Total;
import app.relentless.sessions.SessionCategoriesApi.SessionCategoryInput;
import app.relentless.sessions.SessionCategoriesApi.SessionTypeInput;
import app.relentless.sessions.SessionCategoriesApi.SessionTypeTotalInput;
import app.relentless.sessions.SessionCategoriesApi.UpdateSessionCategoryRequest;
import app.relentless.sessions.SessionCategoriesApi.UpdateSessionTypeRequest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Adds, edits and archives a person's own categories and types (FR-TRN-39). A key is made from the
 * name and never changes, so renaming keeps every figure. Nothing is deleted: one with history is
 * archived and keeps it.
 *
 * <p>Every method runs in the caller's transaction, bound to the user. Problem details never echo
 * what the person typed.
 */
@Service
public class SessionRegistryWrites {

    private final EntityManager entityManager;
    private final SessionRegistryService registries;
    private final JsonMapper json;
    private final ObjectProvider<SessionMenu> menu;
    private final SealedValues sealed;
    private final SecureRandom random = new SecureRandom();

    SessionRegistryWrites(
            EntityManager entityManager,
            SessionRegistryService registries,
            JsonMapper json,
            ObjectProvider<SessionMenu> menu,
            SealedValues sealed) {
        this.entityManager = entityManager;
        this.registries = registries;
        this.json = json;
        this.menu = menu;
        this.sealed = sealed;
    }

    /** Adds a category, and returns its id. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID createCategory(UUID userId, SessionCategoryInput in) {
        registries.seed(userId);
        checkCategory(in.name(), in.icon(), in.description(), in.coachBrief());
        UUID id = UUID.randomUUID();
        Query insert = entityManager.createNativeQuery("""
                insert into {h-schema}session_category (id, user_id, key, name, icon, description, burns_energy,
                    exercise, coach_brief, clinician_plans, prompts)
                values (:id, :user, :key, :name, :icon, :description, :burns, :exercise, :brief, :clinician,
                    :prompts)
                """);
        insert.setParameter("id", id);
        insert.setParameter("user", userId);
        insert.setParameter("key", freeKey("session_category", "c_", userId));
        insert.setParameter(
                "name", seal(userId, SessionColumns.CATEGORY_NAME, in.name().strip()));
        insert.setParameter("icon", seal(userId, SessionColumns.CATEGORY_ICON, text(in.icon())));
        insert.setParameter("description", seal(userId, SessionColumns.CATEGORY_DESCRIPTION, text(in.description())));
        insert.setParameter("burns", in.burnsEnergy());
        insert.setParameter("exercise", in.exercise());
        insert.setParameter("brief", seal(userId, SessionColumns.CATEGORY_COACH_BRIEF, text(in.coachBrief())));
        insert.setParameter("clinician", Boolean.TRUE.equals(in.clinicianPlans()));
        insert.setParameter(
                "prompts",
                seal(
                        userId,
                        SessionColumns.CATEGORY_PROMPTS,
                        prompts(in.prompts() == null ? List.of() : in.prompts())));
        insert.executeUpdate();
        SessionRegistryService.forget(userId);
        return id;
    }

    /** Changes what's present in {@code in}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateCategory(UUID userId, UUID id, UpdateSessionCategoryRequest in) {
        registries.seed(userId);
        if (!exists("session_category", userId, id)) {
            throw Problems.notFound("Session category not found.");
        }
        checkCategory(in.name() == null ? "-" : in.name(), in.icon(), in.description(), in.coachBrief());
        Map<String, Object> set = new LinkedHashMap<>();
        putSealed(set, userId, SessionColumns.CATEGORY_NAME, in.name());
        putSealed(set, userId, SessionColumns.CATEGORY_ICON, in.icon());
        putSealed(set, userId, SessionColumns.CATEGORY_DESCRIPTION, in.description());
        put(set, "burns_energy", in.burnsEnergy());
        put(set, "exercise", in.exercise());
        putSealed(set, userId, SessionColumns.CATEGORY_COACH_BRIEF, in.coachBrief());
        put(set, "clinician_plans", in.clinicianPlans());
        if (in.prompts() != null) {
            set.put("prompts", seal(userId, SessionColumns.CATEGORY_PROMPTS, prompts(in.prompts())));
        }
        update("session_category", userId, id, set, in.archived());
    }

    /** Adds a type to one of the person's categories, and returns its id. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID createType(UUID userId, UUID categoryId, SessionTypeInput in) {
        registries.seed(userId);
        liveCategory(userId, categoryId);
        checkType(in.name(), in.icon());
        List<Total> totals = totals(in.totals());
        String headline = headline(in.headlineTotal(), totals);
        List<String> aliases = aliases(userId, null, in.aliases());
        UUID id = UUID.randomUUID();
        Query insert = entityManager.createNativeQuery("""
                insert into {h-schema}session_type (id, user_id, category_id, key, name, icon, aliases, set_records,
                    totals, headline_total, better, burns_energy, exercise, prompts)
                values (:id, :user, :category, :key, :name, nullif(:icon, ''::bytea), :aliases,
                    string_to_array(:records, ','), :totals, nullif(:headline, ''::bytea), :better,
                    case :burns when 'true' then true when 'false' then false end,
                    case :exercise when 'true' then true when 'false' then false end,
                    nullif(:prompts, ''::bytea))
                """);
        insert.setParameter("id", id);
        insert.setParameter("user", userId);
        insert.setParameter("category", categoryId);
        insert.setParameter("key", freeKey("session_type", "t_", userId));
        insert.setParameter(
                "name", seal(userId, SessionColumns.TYPE_NAME, in.name().strip()));
        insert.setParameter("icon", sealedOrNone(userId, SessionColumns.TYPE_ICON, text(in.icon())));
        insert.setParameter("aliases", seal(userId, SessionColumns.TYPE_ALIASES, json.writeValueAsString(aliases)));
        insert.setParameter("records", String.join(",", records(in.setRecords())));
        insert.setParameter("totals", seal(userId, SessionColumns.TYPE_TOTALS, json.writeValueAsString(totals)));
        insert.setParameter("headline", sealedOrNone(userId, SessionColumns.TYPE_HEADLINE_TOTAL, headline));
        insert.setParameter("better", better(in.better(), Better.NEITHER).name());
        insert.setParameter(
                "burns", in.burnsEnergy() == null ? "" : in.burnsEnergy().toString());
        insert.setParameter(
                "exercise", in.exercise() == null ? "" : in.exercise().toString());
        insert.setParameter(
                "prompts",
                sealedOrNone(userId, SessionColumns.TYPE_PROMPTS, in.prompts() == null ? null : prompts(in.prompts())));
        insert.executeUpdate();
        SessionRegistryService.forget(userId);
        entityManager.flush();
        // A category you add a type to joins your menu (FR-TRN-46).
        menu.getObject().typeAdded(userId, categoryId);
        return id;
    }

    /** Changes what's present in {@code in}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateType(UUID userId, UUID id, UpdateSessionTypeRequest in) {
        registries.seed(userId);
        SessionRegistry.Type type = registries.registry(userId).types().stream()
                .filter(t -> id.equals(t.id()))
                .findFirst()
                .orElseThrow(() -> Problems.notFound("Session type not found."));
        checkType(in.name() == null ? "-" : in.name(), in.icon());
        Map<String, Object> set = new LinkedHashMap<>();
        putSealed(set, userId, SessionColumns.TYPE_NAME, in.name());
        putSealed(set, userId, SessionColumns.TYPE_ICON, in.icon());
        if (in.categoryId() != null) {
            liveCategory(userId, in.categoryId());
            put(set, "category_id", in.categoryId());
        }
        if (in.aliases() != null) {
            set.put(
                    "aliases",
                    seal(
                            userId,
                            SessionColumns.TYPE_ALIASES,
                            json.writeValueAsString(aliases(userId, id, in.aliases()))));
        }
        if (in.setRecords() != null) {
            put(set, "set_records", records(in.setRecords()).toArray(String[]::new));
        }
        List<Total> totals = in.totals() == null ? type.totals() : totals(in.totals());
        if (in.totals() != null) {
            set.put("totals", seal(userId, SessionColumns.TYPE_TOTALS, json.writeValueAsString(totals)));
        }
        if (in.headlineTotal() != null) {
            String headline = headline(in.headlineTotal(), totals);
            set.put(
                    "headline_total",
                    new Nullable(headline == null ? null : seal(userId, SessionColumns.TYPE_HEADLINE_TOTAL, headline)));
        } else if (in.totals() != null
                && type.headline() != null
                && totals.stream().noneMatch(t -> t.key().equals(type.headline()))) {
            // Its headline total went with the totals.
            set.put("headline_total", new Nullable(null));
        }
        if (in.better() != null) {
            put(set, "better", better(in.better(), Better.NEITHER).name());
        }
        if (Boolean.TRUE.equals(in.followCategory())) {
            set.put("burns_energy", new Nullable(null));
            set.put("exercise", new Nullable(null));
            set.put("prompts", new Nullable(null));
        } else {
            put(set, "burns_energy", in.burnsEnergy());
            put(set, "exercise", in.exercise());
            if (in.prompts() != null) {
                set.put("prompts", seal(userId, SessionColumns.TYPE_PROMPTS, prompts(in.prompts())));
            }
        }
        update("session_type", userId, id, set, in.archived());
    }

    /**
     * Adds totals a source records (FR-SRC-04) to one of the person's types, after those it has: for
     * a page that shows a figure the type doesn't hold yet, once the person accepts it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void addTotals(UUID userId, UUID id, List<Total> added) {
        SessionRegistry.Type type = registries.registry(userId).types().stream()
                .filter(t -> id.equals(t.id()))
                .findFirst()
                .orElseThrow(() -> Problems.notFound("Session type not found."));
        List<Total> totals = new ArrayList<>(type.totals());
        for (Total total : added) {
            if (totals.stream().noneMatch(t -> t.key().equals(total.key()))) {
                totals.add(total);
            }
        }
        Map<String, Object> set = new LinkedHashMap<>();
        set.put("totals", seal(userId, SessionColumns.TYPE_TOTALS, json.writeValueAsString(totals)));
        update("session_type", userId, id, set, null);
    }

    /**
     * Checks a type as {@link #createType} would, without saving it: for a proposal, so the coach
     * hears what's wrong while it can still fix it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void check(UUID userId, SessionTypeInput in) {
        if (in.name() == null || in.name().isBlank() || in.name().strip().length() > 60) {
            throw invalid("A session type needs a name of up to 60 characters.");
        }
        headline(in.headlineTotal(), totals(in.totals()));
        records(in.setRecords());
        better(in.better(), Better.NEITHER);
        aliases(userId, null, in.aliases());
    }

    /** The person's live category with this id, or a problem. */
    private void liveCategory(UUID userId, UUID categoryId) {
        Query q = entityManager.createNativeQuery("""
                select archived_at is not null from {h-schema}session_category where id = :id and user_id = :user
                """);
        q.setParameter("id", categoryId);
        q.setParameter("user", userId);
        List<?> found = q.getResultList();
        if (found.isEmpty()) {
            throw Problems.notFound("Session category not found.");
        }
        if (Boolean.TRUE.equals(found.getFirst())) {
            throw invalid("That category is archived. Bring it back first.");
        }
    }

    private boolean exists(String table, UUID userId, UUID id) {
        Query q = entityManager.createNativeQuery(
                "select count(*) from {h-schema}" + table + " where id = :id and user_id = :user");
        q.setParameter("id", id);
        q.setParameter("user", userId);
        return ((Number) q.getSingleResult()).intValue() > 0;
    }

    /** Updates the columns in {@code set}, and archives or brings back when {@code archived} is set. */
    private void update(String table, UUID userId, UUID id, Map<String, Object> set, Boolean archived) {
        List<String> assignments = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        int n = 0;
        for (Map.Entry<String, Object> e : set.entrySet()) {
            String param = "p" + n++;
            Object value = e.getValue();
            switch (value) {
                case Nullable nullable when nullable.value() == null -> assignments.add(e.getKey() + " = null");
                case Nullable nullable -> {
                    assignments.add(e.getKey() + " = :" + param);
                    params.put(param, nullable.value());
                }
                case String[] words -> {
                    assignments.add(e.getKey() + " = string_to_array(:" + param + ", ',')");
                    params.put(param, String.join(",", words));
                }
                default -> {
                    assignments.add(e.getKey() + " = :" + param);
                    params.put(param, value);
                }
            }
        }
        if (archived != null) {
            assignments.add(archived ? "archived_at = coalesce(archived_at, now())" : "archived_at = null");
        }
        assignments.add("updated_at = now()");
        Query q = entityManager.createNativeQuery("update {h-schema}" + table + " set " + String.join(", ", assignments)
                + " where id = :id and user_id = :user");
        params.forEach(q::setParameter);
        q.setParameter("id", id);
        q.setParameter("user", userId);
        q.executeUpdate();
        SessionRegistryService.forget(userId);
    }

    /** Sets an encrypted text column ({@code table.column}) to {@code value}, stripped, when it's present. */
    private void putSealed(Map<String, Object> set, UUID userId, String column, String value) {
        if (value != null) {
            set.put(column.substring(column.indexOf('.') + 1), seal(userId, column, value.strip()));
        }
    }

    private byte[] seal(UUID userId, String column, String value) {
        return sealed.seal(userId, column, value);
    }

    /** The bytes to store for a value that may be missing: none, which the insert stores as null. */
    private byte[] sealedOrNone(UUID userId, String column, String value) {
        return value == null || value.isEmpty() ? new byte[0] : sealed.seal(userId, column, value);
    }

    /** What the database checked before the columns were encrypted. */
    private static void checkCategory(String name, String icon, String description, String coachBrief) {
        if (name == null || name.isBlank() || name.strip().length() > 60) {
            throw invalid("A session category needs a name of up to 60 characters.");
        }
        if (text(icon).length() > 40
                || text(description).length() > 500
                || text(coachBrief).length() > 1000) {
            throw invalid("An icon is up to 40 characters, a description 500 and how the coach treats it 1,000.");
        }
    }

    /** What the database checked before the columns were encrypted. */
    private static void checkType(String name, String icon) {
        if (name == null || name.isBlank() || name.strip().length() > 60) {
            throw invalid("A session type needs a name of up to 60 characters.");
        }
        if (text(icon).length() > 40) {
            throw invalid("An icon is up to 40 characters.");
        }
    }

    private static void put(Map<String, Object> set, String column, Object value) {
        if (value != null) {
            set.put(column, value instanceof String s ? s.strip() : value);
        }
    }

    /** Prompts as their column keeps them: text and every so many minutes, stripped. */
    private String prompts(List<SessionCategoriesApi.SessionPromptInput> in) {
        return json.writeValueAsString(in.stream()
                .map(p -> new SessionCatalog.Prompt(p.text().strip(), p.everyMinutes()))
                .toList());
    }

    /** A value to set that may be null. */
    private record Nullable(Object value) {}

    /**
     * A random key none of the person's rows in {@code table} has, archived ones included: {@code
     * prefix} and eight hex digits. It names the figures, so it says nothing of the name.
     */
    private String freeKey(String table, String prefix, UUID userId) {
        while (true) {
            String key = prefix + HexFormat.of().toHexDigits(random.nextInt());
            Query q = entityManager.createNativeQuery(
                    "select count(*) from {h-schema}" + table + " where user_id = :user and key = :key");
            q.setParameter("user", userId);
            q.setParameter("key", key);
            if (((Number) q.getSingleResult()).intValue() == 0) {
                return key;
            }
        }
    }

    /** A key's form of a name: lower case letters, digits and underscores, starting with a letter. */
    static String slug(String name) {
        String plain = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (plain.isEmpty() || !Character.isLetter(plain.charAt(0))) {
            plain = "s_" + plain;
        }
        plain = plain.length() > 40 ? plain.substring(0, 40).replaceAll("_+$", "") : plain;
        return plain;
    }

    /** The words, cleaned, refused when one already means another of the person's live types. */
    private List<String> aliases(UUID userId, UUID self, List<String> words) {
        if (words == null) {
            return List.of();
        }
        Set<String> clean = new LinkedHashSet<>();
        for (String w : words) {
            String word = w.strip().toLowerCase(Locale.ROOT);
            if (word.isEmpty() || word.contains(",")) {
                throw invalid("Other words can't be empty or hold a comma.");
            }
            clean.add(word);
        }
        if (clean.isEmpty()) {
            return List.of();
        }
        boolean taken = otherLiveWords(userId, self).stream().anyMatch(clean::contains);
        if (taken) {
            throw Problems.conflict("One of those words already means another of your session types.");
        }
        return List.copyOf(clean);
    }

    /** The words of the person's live types other than {@code self}, opened. */
    private Set<String> otherLiveWords(UUID userId, UUID self) {
        Query q = entityManager.createNativeQuery("""
                select id, aliases from {h-schema}session_type where user_id = :user and archived_at is null
                """);
        q.setParameter("user", userId);
        Set<String> words = new HashSet<>();
        for (Object o : q.getResultList()) {
            Object[] row = (Object[]) o;
            if (!row[0].equals(self)) {
                words.addAll(sealed.strings(userId, SessionColumns.TYPE_ALIASES, row[1]));
            }
        }
        return words;
    }

    private static List<String> records(List<String> names) {
        if (names == null) {
            return List.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (String name : names) {
            SetRecord record = SetRecord.parse(name.strip())
                    .orElseThrow(() -> invalid("A set records weight, reps, time, distance, count, number or done."));
            out.add(record.name().toLowerCase(Locale.ROOT));
        }
        if (out.contains("done") && out.size() > 1) {
            throw invalid("A set that records only that it was done records nothing else.");
        }
        return List.copyOf(out);
    }

    private static List<Total> totals(List<SessionTypeTotalInput> inputs) {
        if (inputs == null) {
            return List.of();
        }
        List<Total> totals = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (SessionTypeTotalInput in : inputs) {
            String key = in.key() == null || in.key().isBlank()
                    ? slug(in.name())
                    : in.key().strip();
            if (!SessionCatalog.KEY.matcher(key).matches() || SessionCatalog.MEASURES.contains(key)) {
                throw invalid("A total's key is lower case letters, digits and underscores, and not a measure.");
            }
            if (!keys.add(key)) {
                throw invalid("Each total needs its own name.");
            }
            Report report = parse(Report.class, in.report(), "A total is reported as SUM, LATEST, BEST or RATE.");
            Source from = parse(
                    Source.class,
                    in.from(),
                    "A total is worked out from MINUTES or DISTANCE, or is RECORDED by a source.");
            Source per = in.per() == null || in.per().isBlank()
                    ? null
                    : parse(Source.class, in.per(), "A rate is per MINUTES or DISTANCE.");
            if ((report == Report.RATE) != (per != null)
                    || (per != null && per == from)
                    || (report == Report.RATE && (from == Source.RECORDED || per == Source.RECORDED))) {
                throw invalid("A rate, and only a rate, divides one of MINUTES and DISTANCE by the other.");
            }
            totals.add(new Total(
                    key, in.name().strip(), in.unit().strip(), from, per, report, better(in.better(), Better.MORE)));
        }
        return totals;
    }

    private static String headline(String key, List<Total> totals) {
        if (key == null || key.isBlank()) {
            return null;
        }
        Optional<Total> found =
                totals.stream().filter(t -> t.key().equals(key.strip())).findFirst();
        return found.map(Total::key).orElseThrow(() -> invalid("The headline total must be one of its totals."));
    }

    private static Better better(String value, Better otherwise) {
        return value == null || value.isBlank()
                ? otherwise
                : parse(Better.class, value, "Better is MORE, LESS or NEITHER.");
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value, String problem) {
        if (value == null) {
            throw invalid(problem);
        }
        try {
            return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw invalid(problem);
        }
    }

    private static String text(String value) {
        return value == null ? "" : value.strip();
    }

    private static ErrorResponseException invalid(String detail) {
        return Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, detail);
    }
}
