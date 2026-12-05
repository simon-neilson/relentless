package app.relentless.sessions;

import app.relentless.sessions.SessionCatalog.Better;
import app.relentless.sessions.SessionCatalog.Hubs;
import app.relentless.sessions.SessionCatalog.MetricName;
import app.relentless.sessions.SessionCatalog.Prompt;
import app.relentless.sessions.SessionCatalog.Report;
import app.relentless.sessions.SessionCatalog.Total;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One person's session categories and types (FR-TRN-39), and the one place that says what type an
 * entry is. Every reader asks it: stats, the day view and Train. It names no category or type: they
 * come from the person's rows, or the starter files for someone who has none yet.
 *
 * <p>An entry's type, in order:
 *
 * <ol>
 *   <li>its own {@code session_type_id}, when set (picked, written by Train, or a source's mapping);
 *   <li>its word matched against the types' other words;
 *   <li>for Train's own entry, the type everything recorded before categories became;
 *   <li>for a hub's session, nothing when the hub's word is on the not-a-session list, else the
 *       fallback type;
 *   <li>otherwise it isn't a session: activity with its burn, such as gardening.
 * </ol>
 */
public final class SessionRegistry {

    /** Every session metric starts with this: {@code sessions.<category>[.<type>].<measure>}. */
    public static final String PREFIX = "sessions.";

    public static final String COUNT = "count";
    public static final String MINUTES = "minutes";
    public static final String DAYS = "days";

    private final List<Category> categories;
    private final List<Type> types;
    private final Map<UUID, Type> byId = new HashMap<>();
    private final Map<String, Category> categoryByKey = new HashMap<>();
    private final Map<String, Type> typeByKey = new HashMap<>();
    private final Map<String, Type> byWord = new HashMap<>();
    private final Hubs hubs;
    private final Type existing;
    private final Type fallback;
    private final Map<String, MetricName> older = new LinkedHashMap<>();
    private final String attendance;

    private SessionRegistry(List<Category> categories, List<Type> types, SessionCatalog catalog) {
        this.categories = List.copyOf(categories);
        this.types = List.copyOf(types);
        categories.forEach(c -> categoryByKey.put(c.key(), c));
        // Archived types first, so a live type's word wins where one is reused.
        for (boolean archived : new boolean[] {true, false}) {
            for (Type t : types) {
                if (t.archived() != archived) {
                    continue;
                }
                typeByKey.put(t.key(), t);
                if (t.id() != null) {
                    byId.put(t.id(), t);
                }
                for (String alias : t.aliases()) {
                    byWord.put(alias.toLowerCase(Locale.ROOT), t);
                }
            }
        }
        this.hubs = catalog.hubs();
        this.existing = catalog.existing() == null ? null : typeByKey.get(catalog.existing());
        this.fallback = hubs.fallback() == null ? null : typeByKey.get(hubs.fallback());
        catalog.metricNames().forEach(m -> older.put(m.name(), m));
        this.attendance = catalog.attendance();
    }

    /** The starters as they'd be copied, for someone who has no rows yet. Their ids are null. */
    public static SessionRegistry of(SessionCatalog catalog) {
        List<Category> categories = new ArrayList<>();
        Map<String, Category> byKey = new HashMap<>();
        for (SessionCatalog.CategorySeed c : catalog.categories()) {
            if (c.needs() != null) {
                // Copied only once the person turns its part of the app on.
                continue;
            }
            Category category = new Category(
                    null,
                    c.key(),
                    c.name(),
                    c.icon(),
                    c.description(),
                    c.burnsEnergy(),
                    c.exercise(),
                    c.coachBrief(),
                    c.prompts(),
                    c.clinicianPlans(),
                    c.panel(),
                    false);
            categories.add(category);
            byKey.put(c.key(), category);
        }
        List<Type> types = new ArrayList<>();
        for (SessionCatalog.TypeSeed t : catalog.types()) {
            Category category = byKey.get(t.category());
            if (category == null) {
                continue;
            }
            types.add(new Type(
                    null,
                    t.key(),
                    category,
                    t.name(),
                    t.icon(),
                    t.aliases(),
                    t.setRecords(),
                    t.totals(),
                    t.headline(),
                    t.better(),
                    t.burnsEnergy(),
                    t.exercise(),
                    t.prompts(),
                    false));
        }
        return new SessionRegistry(categories, types, catalog);
    }

    /** A person's own rows; the catalogue gives what hubs send and the older metric names. */
    public static SessionRegistry of(List<Category> categories, List<Type> types, SessionCatalog catalog) {
        return new SessionRegistry(categories, types, catalog);
    }

    public List<Category> categories() {
        return categories;
    }

    public List<Type> types() {
        return types;
    }

    public Optional<Type> type(String key) {
        return Optional.ofNullable(typeByKey.get(key));
    }

    public Optional<Category> category(String key) {
        return Optional.ofNullable(categoryByKey.get(key));
    }

    /** The types in a category, archived ones included. */
    public List<Type> typesIn(Category category) {
        return types.stream()
                .filter(t -> t.category().key().equals(category.key()))
                .toList();
    }

    /**
     * What session type an entry is, or empty when it isn't a session.
     *
     * @param typeId its {@code session_type_id}, or null
     * @param word its activity type word
     * @param fromHub a session a hub sent (Health Connect, Apple Health)
     * @param fromTrain the entry a session in Train writes
     */
    public Optional<Type> resolve(UUID typeId, String word, boolean fromHub, boolean fromTrain) {
        if (typeId != null) {
            Type t = byId.get(typeId);
            if (t != null) {
                return Optional.of(t);
            }
        }
        Type matched = word == null ? null : byWord.get(word.toLowerCase(Locale.ROOT));
        if (matched != null) {
            return Optional.of(matched);
        }
        if (fromTrain) {
            return Optional.ofNullable(existing);
        }
        if (fromHub) {
            if (word != null && hubs.notSessions().contains(word)) {
                return Optional.empty();
            }
            return Optional.ofNullable(fallback);
        }
        return Optional.empty();
    }

    /**
     * Whether an entry's minutes are active minutes (FR-ACT-06): a session that counts as exercise,
     * or one of the things a hub sends that isn't a session but still counts, such as its walks.
     */
    public boolean activeMinutes(Optional<Type> type, String word, boolean fromHub) {
        if (type.isPresent()) {
            return type.get().countsAsExercise();
        }
        return fromHub && word != null && hubs.activeMinutes().contains(word);
    }

    /**
     * Everything {@link #resolve} and {@link #activeMinutes} answer from, as text: two registries with
     * the same text treat every entry alike. A day's figures worked out with one registry are stale
     * once this changes ({@code stats.source.DaySummaries}). Holds the person's own words, so it is
     * only ever kept hashed and sealed.
     */
    public String resolvingText() {
        StringBuilder text = new StringBuilder();
        for (Type t : types) {
            text.append(t.id())
                    .append('|')
                    .append(t.key())
                    .append('|')
                    .append(t.archived())
                    .append('|')
                    .append(t.burns())
                    .append('|')
                    .append(t.countsAsExercise())
                    .append('|')
                    .append(String.join(",", t.aliases()).toLowerCase(Locale.ROOT))
                    .append('\n');
        }
        text.append(existing == null ? "" : existing.key()).append('\n');
        text.append(fallback == null ? "" : fallback.key()).append('\n');
        text.append(String.join(",", hubs.notSessions())).append('\n');
        text.append(String.join(",", hubs.activeMinutes()));
        return text.toString();
    }

    /** The metric attendance shows by default (FR-TRN-29), as its name. */
    public Optional<String> attendance() {
        return Optional.ofNullable(attendance);
    }

    /** The older metric names, such as one a goal saved before categories existed. */
    public List<MetricName> olderNames() {
        return List.copyOf(older.values());
    }

    /**
     * What a session metric is: {@code sessions.<category>.<measure>}, {@code
     * sessions.<category>.<type>.<measure or total>}, or an older name for one.
     */
    public Optional<SessionMetric> metric(String name) {
        if (name == null) {
            return Optional.empty();
        }
        MetricName old = older.get(name);
        if (old != null) {
            return parse(old.metric()).map(m -> m.named(name, old.label(), old.unit()));
        }
        return parse(name);
    }

    private Optional<SessionMetric> parse(String name) {
        if (!name.startsWith(PREFIX)) {
            return Optional.empty();
        }
        String[] parts = name.substring(PREFIX.length()).split("\\.", -1);
        if (parts.length < 2 || parts.length > 3) {
            return Optional.empty();
        }
        Category category = categoryByKey.get(parts[0]);
        if (category == null) {
            return Optional.empty();
        }
        if (parts.length == 2) {
            return measure(parts[1]) ? Optional.of(categoryMetric(category, parts[1])) : Optional.empty();
        }
        Type type = typeByKey.get(parts[1]);
        if (type == null || !type.category().key().equals(category.key())) {
            return Optional.empty();
        }
        if (measure(parts[2])) {
            return Optional.of(typeMetric(type, parts[2]));
        }
        return type.totals().stream()
                .filter(t -> t.key().equals(parts[2]))
                .findFirst()
                .map(t -> new SessionMetric(
                        name, category, type, null, t, type.name() + " " + lower(t.name()), t.unit()));
    }

    /** Every session metric this person has, category by category, for listings and the coach. */
    public List<SessionMetric> metrics() {
        List<SessionMetric> all = new ArrayList<>();
        for (Category c : categories) {
            for (String m : List.of(COUNT, MINUTES, DAYS)) {
                all.add(categoryMetric(c, m));
            }
            for (Type t : typesIn(c)) {
                for (String m : List.of(COUNT, MINUTES, DAYS)) {
                    all.add(typeMetric(t, m));
                }
                for (Total total : t.totals()) {
                    all.add(new SessionMetric(
                            PREFIX + c.key() + "." + t.key() + "." + total.key(),
                            c,
                            t,
                            null,
                            total,
                            t.name() + " " + lower(total.name()),
                            total.unit()));
                }
            }
        }
        return all;
    }

    private static SessionMetric categoryMetric(Category c, String measure) {
        return new SessionMetric(
                PREFIX + c.key() + "." + measure, c, null, measure, null, label(c.name(), measure), unit(measure));
    }

    private static SessionMetric typeMetric(Type t, String measure) {
        return new SessionMetric(
                PREFIX + t.category().key() + "." + t.key() + "." + measure,
                t.category(),
                t,
                measure,
                null,
                label(t.name(), measure),
                unit(measure));
    }

    private static boolean measure(String part) {
        return SessionCatalog.MEASURES.contains(part);
    }

    private static String label(String name, String measure) {
        return switch (measure) {
            case COUNT -> name + " sessions";
            case MINUTES -> name + " minutes";
            default -> name + " days";
        };
    }

    private static String unit(String measure) {
        return switch (measure) {
            case COUNT -> "sessions";
            case MINUTES -> "min";
            default -> "days";
        };
    }

    private static String lower(String s) {
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    /**
     * A person's category.
     *
     * @param id null for a starter not yet copied
     */
    public record Category(
            UUID id,
            String key,
            String name,
            String icon,
            String description,
            boolean burnsEnergy,
            boolean exercise,
            String coachBrief,
            List<Prompt> prompts,
            boolean clinicianPlans,
            @Nullable String panel,
            boolean archived) {}

    /**
     * A person's session type. {@code burnsEnergy}, {@code exercise} and {@code prompts} are null to
     * follow the category.
     */
    public record Type(
            UUID id,
            String key,
            Category category,
            String name,
            String icon,
            List<String> aliases,
            List<String> setRecords,
            List<Total> totals,
            String headline,
            Better better,
            Boolean burnsEnergy,
            Boolean exercise,
            List<Prompt> prompts,
            boolean archived) {

        /** Whether its sessions' minutes are active minutes and their burn a workout's. */
        public boolean countsAsExercise() {
            return exercise != null ? exercise : category.exercise();
        }

        /** Whether its sessions add to the day's burn (FR-TRN-41). */
        public boolean burns() {
            return burnsEnergy != null ? burnsEnergy : category.burnsEnergy();
        }

        /** Its icon, or its category's. */
        public String iconOrCategory() {
            return icon != null && !icon.isBlank() ? icon : category.icon();
        }
    }

    /**
     * A session metric.
     *
     * @param type null for a category's measure
     * @param measure count, minutes or days; null for a named total
     * @param total the named total, or null for a measure
     */
    public record SessionMetric(
            String name, Category category, Type type, String measure, Total total, String label, String unit) {

        /** Summing days makes sense: every measure, and a total reported as a sum. */
        public boolean additive() {
            return total == null || total.report() == Report.SUM;
        }

        SessionMetric named(String older, String olderLabel, String olderUnit) {
            return new SessionMetric(
                    older,
                    category,
                    type,
                    measure,
                    total,
                    olderLabel == null ? label : olderLabel,
                    olderUnit == null ? unit : olderUnit);
        }
    }
}
