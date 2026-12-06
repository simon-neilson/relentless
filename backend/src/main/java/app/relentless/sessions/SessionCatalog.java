package app.relentless.sessions;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The starter session categories and types (FR-TRN-39, D38), loaded at start-up from {@code
 * training/session-categories.yml} and {@code training/session-types.yml} and checked, so a bad
 * file stops the app from starting. Each person gets their own copy on first use ({@link
 * SessionRegistryService}). The files also hold what hubs send that isn't a session, the older
 * metric names, and which type everything recorded before categories becomes.
 *
 * <p>Nothing in code names a category or a type: they're all here, and in each person's rows.
 */
@Component
public final class SessionCatalog {

    static final String CATEGORIES = "training/session-categories.yml";
    static final String TYPES = "training/session-types.yml";

    /** Matches the check on {@code session_category.key} and {@code session_type.key}. */
    /** Money (FR-MON-01): a panel, and a part of the app a category can wait for. */
    public static final String MONEY = "money";

    public static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_]{0,39}");

    /** The measures every category and type has, so no total may take their names. */
    public static final Set<String> MEASURES = Set.of("count", "minutes", "days");

    /** The screens a category's page can show above its sessions (FR-MON-13). */
    public static final Set<String> PANELS = Set.of(MONEY);

    /** The parts of the app a category waits for, copied only once the person turns it on. */
    public static final Set<String> NEEDS = Set.of(MONEY);

    private static volatile SessionCatalog starter;

    private final int version;
    private final List<CategorySeed> categories;
    private final List<TypeSeed> types;
    private final String existing;
    private final Hubs hubs;
    private final List<MetricName> metricNames;
    private final String attendance;

    public SessionCatalog() {
        this(new ClassPathResource(CATEGORIES), new ClassPathResource(TYPES));
    }

    /** From other files, as a test does to show nothing depends on the starters' names. */
    public SessionCatalog(Resource categoriesFile, Resource typesFile) {
        CategoriesFile c = read(categoriesFile, CategoriesFile.class);
        TypesFile t = read(typesFile, TypesFile.class);
        this.version = Math.max(c.version(), t.version());
        this.categories = c.categories() == null ? List.of() : List.copyOf(c.categories());
        this.types = t.types() == null ? List.of() : List.copyOf(t.types());
        this.existing = t.existing();
        this.hubs = t.hubs() == null ? new Hubs(List.of(), List.of(), null) : t.hubs();
        this.metricNames = t.metrics() == null ? List.of() : List.copyOf(t.metrics());
        this.attendance = t.attendance();
        validate();
    }

    /** The starter catalogue from the classpath, for code that has no bean to hand. */
    public static SessionCatalog starter() {
        SessionCatalog s = starter;
        if (s == null) {
            synchronized (SessionCatalog.class) {
                s = starter;
                if (s == null) {
                    s = new SessionCatalog();
                    starter = s;
                }
            }
        }
        return s;
    }

    public int version() {
        return version;
    }

    public List<CategorySeed> categories() {
        return categories;
    }

    public List<TypeSeed> types() {
        return types;
    }

    /**
     * Whether setup offers the starter category with this key (FR-TRN-46, D81), or null when no
     * starter has it: the person's own, which setup always shows.
     */
    public @Nullable Boolean offeredAtSetup(String key) {
        return categories.stream()
                .filter(c -> c.key().equals(key))
                .map(CategorySeed::setup)
                .findFirst()
                .orElse(null);
    }

    /** The parts of the app, such as money, whose starter category setup offers to turn on. */
    public List<String> setupNeeds() {
        return categories.stream()
                .filter(c -> c.setup() && c.needs() != null)
                .map(CategorySeed::needs)
                .toList();
    }

    /** The key of the type everything recorded before categories existed becomes. */
    public String existing() {
        return existing;
    }

    public Hubs hubs() {
        return hubs;
    }

    public List<MetricName> metricNames() {
        return metricNames;
    }

    /** The metric attendance shows by default, such as a type's days (FR-TRN-29). */
    public String attendance() {
        return attendance;
    }

    /** The older metric name's entry, if it is one. */
    public Optional<MetricName> metricName(String name) {
        return metricNames.stream().filter(m -> m.name().equals(name)).findFirst();
    }

    /** The older metric name a goal's word names, such as a target extracted from context. */
    public Optional<String> metricForWord(String word) {
        if (word == null) {
            return Optional.empty();
        }
        String w = word.toLowerCase(Locale.ROOT);
        return metricNames.stream()
                .filter(m -> m.words().contains(w))
                .map(MetricName::name)
                .findFirst();
    }

    /** Checks the starter files hang together, so a bad edit fails at start-up, not in use. */
    private void validate() {
        Set<String> categoryKeys = validateCategories();
        Set<String> typeKeys = new HashSet<>();
        Map<String, String> words = new HashMap<>();
        for (TypeSeed t : types) {
            validateType(t, categoryKeys, typeKeys, words);
        }
        validateLinks(typeKeys);
        validateMetrics();
    }

    private Set<String> validateCategories() {
        if (categories.isEmpty()) {
            throw invalid("needs at least one category");
        }
        Set<String> categoryKeys = new HashSet<>();
        for (CategorySeed c : categories) {
            key(c.key(), "Category");
            if (!categoryKeys.add(c.key())) {
                throw invalid("has the category " + c.key() + " twice");
            }
            if (blank(c.name())) {
                throw invalid("needs a name for the category " + c.key());
            }
            for (Prompt p : c.prompts()) {
                prompt(p, c.key());
            }
            if (c.panel() != null && !PANELS.contains(c.panel())) {
                throw invalid("gives " + c.key() + " the panel " + c.panel() + ", which isn't one");
            }
            if (c.needs() != null && !NEEDS.contains(c.needs())) {
                throw invalid("says " + c.key() + " needs " + c.needs() + ", which isn't a part of the app");
            }
        }
        if (categories.stream().allMatch(c -> c.needs() != null)) {
            throw invalid("needs at least one category everyone has");
        }
        return categoryKeys;
    }

    /** One type: its key, name, category, words, set records, totals and headline. */
    private static void validateType(
            TypeSeed t, Set<String> categoryKeys, Set<String> typeKeys, Map<String, String> words) {
        key(t.key(), "Type");
        if (!typeKeys.add(t.key())) {
            throw invalid("has the type " + t.key() + " twice");
        }
        if (blank(t.name())) {
            throw invalid("needs a name for the type " + t.key());
        }
        if (!categoryKeys.contains(t.category())) {
            throw invalid("puts the type " + t.key() + " in " + t.category() + ", which isn't a category");
        }
        for (String alias : t.aliases()) {
            String other = words.put(alias, t.key());
            if (other != null) {
                throw invalid("gives the word " + alias + " to both " + other + " and " + t.key());
            }
        }
        for (String record : t.setRecords()) {
            if (SetRecord.parse(record).isEmpty()) {
                throw invalid("says sets of " + t.key() + " record " + record + ", which isn't a quantity");
            }
        }
        Set<String> totalKeys = new HashSet<>();
        for (Total total : t.totals()) {
            validateTotal(t, total, totalKeys);
        }
        if (t.headline() != null && !totalKeys.contains(t.headline()) && !MEASURES.contains(t.headline())) {
            throw invalid("gives " + t.key() + " the headline " + t.headline() + ", which isn't one of its totals");
        }
    }

    private static void validateTotal(TypeSeed t, Total total, Set<String> totalKeys) {
        key(total.key(), "Total");
        if (MEASURES.contains(total.key()) || !totalKeys.add(total.key())) {
            throw invalid("can't name a total of " + t.key() + " " + total.key());
        }
        if (blank(total.name()) || blank(total.unit()) || total.from() == null || total.report() == null) {
            throw invalid("needs a name, unit, source and report for the total " + total.key());
        }
        if ((total.report() == Report.RATE) != (total.per() != null)) {
            throw invalid("needs a per for a rate, and only for a rate: " + total.key());
        }
        if (total.report() == Report.RATE && (total.from() == Source.RECORDED || total.per() == Source.RECORDED)) {
            throw invalid("can't make a rate of a recorded figure: " + total.key());
        }
    }

    /** What exists before categories, and what hubs send, name real types. */
    private void validateLinks(Set<String> typeKeys) {
        if (existing != null && !typeKeys.contains(existing)) {
            throw invalid("says what exists becomes " + existing + ", which isn't a type");
        }
        if (hubs.fallback() != null && !typeKeys.contains(hubs.fallback())) {
            throw invalid("gives hubs the fallback " + hubs.fallback() + ", which isn't a type");
        }
        if (!hubs.notSessions().containsAll(hubs.activeMinutes())) {
            throw invalid("counts the minutes of something a hub sends that isn't listed as not a session");
        }
    }

    /** The older metric names and the attendance metric name real session metrics. */
    private void validateMetrics() {
        SessionRegistry registry = SessionRegistry.of(this);
        Set<String> names = new HashSet<>();
        for (MetricName m : metricNames) {
            if (blank(m.name()) || !names.add(m.name()) || m.name().startsWith(SessionRegistry.PREFIX)) {
                throw invalid("has a bad or repeated older metric name " + m.name());
            }
            if (registry.metric(m.metric()).isEmpty()) {
                throw invalid("maps " + m.name() + " to " + m.metric() + ", which isn't a session metric");
            }
        }
        if (attendance != null && registry.metric(attendance).isEmpty()) {
            throw invalid("shows attendance as " + attendance + ", which isn't a session metric");
        }
    }

    private static void prompt(Prompt p, String owner) {
        if (blank(p.text()) || p.everyMinutes() < 1) {
            throw invalid("has a prompt for " + owner + " without text or a time");
        }
    }

    private static void key(String key, String what) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw invalid("has the key '" + key + "'; a " + what.toLowerCase(Locale.ROOT)
                    + " key must be lower case letters, digits and underscores");
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static IllegalStateException invalid(String why) {
        return new IllegalStateException("The session starter files " + why);
    }

    /** The icons a category or type may name, from {@code training/session-icons.yml}. */
    public static List<String> icons() {
        IconsFile file = read(new ClassPathResource("training/session-icons.yml"), IconsFile.class);
        if (file.icons() == null || file.icons().isEmpty()) {
            throw new IllegalStateException("training/session-icons.yml lists no icons");
        }
        return List.copyOf(file.icons());
    }

    record IconsFile(List<String> icons) {}

    private static <T> T read(Resource resource, Class<T> type) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder()
                    .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
                    .build()
                    .readValue(in, type);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + resource.getDescription(), e);
        }
    }

    /** What a set can record (FR-TRN-40). */
    public enum SetRecord {
        WEIGHT,
        REPS,
        TIME,
        DISTANCE,
        COUNT,
        NUMBER,
        DONE;

        public static Optional<SetRecord> parse(String value) {
            if (value == null) {
                return Optional.empty();
            }
            try {
                return Optional.of(valueOf(value.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        }
    }

    /** How a total is reported over time. */
    public enum Report {
        SUM,
        LATEST,
        BEST,
        RATE
    }

    /** What a total is worked out from, of what a session holds, or that a source records it. */
    public enum Source {
        MINUTES,
        DISTANCE,
        /**
         * A figure a connected source brings as it read it, such as a progress count on a page you
         * share (FR-SRC-04). Held on the day it was read, never worked out from sessions.
         */
        RECORDED
    }

    /** Whether more or less is better, or neither. */
    public enum Better {
        MORE,
        LESS,
        NEITHER
    }

    public record Prompt(String text, int everyMinutes) {}

    /**
     * A named total of a session (FR-TRN-39).
     *
     * @param from what it's worked out from
     * @param per for a rate, what {@code from} is divided by
     * @param better for the best, which way is best; more when left out
     */
    public record Total(String key, String name, String unit, Source from, Source per, Report report, Better better) {

        public Total {
            better = better == null ? Better.MORE : better;
        }
    }

    public record CategorySeed(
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
            @Nullable String needs,
            boolean setup) {

        public CategorySeed {
            icon = icon == null ? "" : icon;
            description = description == null ? "" : description;
            coachBrief = coachBrief == null ? "" : coachBrief.strip();
            prompts = prompts == null ? List.of() : List.copyOf(prompts);
        }
    }

    public record TypeSeed(
            String key,
            String category,
            String name,
            String icon,
            List<String> aliases,
            List<String> setRecords,
            List<Total> totals,
            String headline,
            Better better,
            Boolean burnsEnergy,
            Boolean exercise,
            List<Prompt> prompts) {

        public TypeSeed {
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
            setRecords = setRecords == null ? List.of() : List.copyOf(setRecords);
            totals = totals == null ? List.of() : List.copyOf(totals);
            better = better == null ? Better.NEITHER : better;
        }
    }

    /**
     * What hubs send.
     *
     * @param notSessions the kinds that aren't sessions
     * @param activeMinutes of those, the ones whose minutes still count as active minutes
     * @param fallback the type of a session nobody has mapped
     */
    public record Hubs(List<String> notSessions, List<String> activeMinutes, String fallback) {

        public Hubs {
            notSessions = notSessions == null ? List.of() : List.copyOf(notSessions);
            activeMinutes = activeMinutes == null ? List.of() : List.copyOf(activeMinutes);
        }
    }

    /**
     * An older metric name for a session metric (SPEC §5.5).
     *
     * @param words the target names a goal may use for it
     */
    public record MetricName(String name, String metric, String label, String unit, List<String> words) {

        public MetricName {
            words = words == null ? List.of() : List.copyOf(words);
        }
    }

    record CategoriesFile(int version, List<CategorySeed> categories) {}

    record TypesFile(
            int version,
            String existing,
            List<TypeSeed> types,
            Hubs hubs,
            List<MetricName> metrics,
            String attendance) {}
}
