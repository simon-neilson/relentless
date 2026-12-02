package app.relentless.sources;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The source registry (FR-SRC-01), loaded at start-up from {@code sources/sources.yml} rather than
 * Java constants (P1). The file is checked when it loads, so a bad entry stops the app from
 * starting. No source here is tied to a session type: a person's connection says which of their own
 * types its records become.
 */
@Component
public final class SourceRegistry {

    static final String RESOURCE = "sources/sources.yml";

    /** Matches the check on {@code source_connection.source}. */
    static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_]{0,39}");

    private static final Set<String> PLATFORMS = Set.of("android", "ios", "web");

    /** How a source's records reach Relentless. */
    public enum Route {
        /** A hub on the phone, connected on its own screen (§4.14). */
        HUB,
        /** The service's official API, connected through its own sign-in. */
        API,
        /** A record the phone itself keeps, read on that phone. */
        PHONE_RECORD,
        /** A file you export. */
        FILE,
        /** A page you share with the coach. */
        SHARED_PAGE,
        /** The app's own session timer, built in. */
        TIMER;

        /** Whether connecting it means choosing which of your session types its labels become. */
        public boolean mapped() {
            return this == API || this == PHONE_RECORD;
        }
    }

    /** What a source can record. */
    public enum Records {
        SESSIONS,
        TOTALS
    }

    public record Source(
            String key,
            String name,
            Route route,
            List<Records> records,
            boolean coachSees,
            List<String> platforms,
            String reads,
            String why,
            @Nullable LocalDate termsReadOn,
            @Nullable String termsAllow) {}

    private final int version;
    private final Map<String, Source> byKey;

    @Autowired
    public SourceRegistry() {
        this(new ClassPathResource(RESOURCE));
    }

    SourceRegistry(Resource resource) {
        RegistryFile file = read(resource);
        if (file.version() == null || file.version() < 1) {
            throw invalid("'version' must be a positive number");
        }
        if (file.sources() == null || file.sources().isEmpty()) {
            throw invalid("There are no sources");
        }
        Map<String, Source> sources = new LinkedHashMap<>();
        for (SourceEntry entry : file.sources()) {
            Source source = source(entry);
            if (sources.put(source.key(), source) != null) {
                throw invalid("Source " + source.key() + " is there twice");
            }
        }
        this.version = file.version();
        this.byKey = sources;
    }

    public int version() {
        return version;
    }

    /** Every source, in the file's order. */
    public List<Source> all() {
        return List.copyOf(byKey.values());
    }

    public Optional<Source> find(String key) {
        return Optional.ofNullable(byKey.get(key));
    }

    private static Source source(SourceEntry entry) {
        String key = entry.key();
        if (key == null || !KEY.matcher(key).matches()) {
            throw invalid("Source '" + key + "' needs a key of lower case letters, digits and underscores");
        }
        String name = "Source " + key;
        if (blank(entry.name()) || entry.name().length() > 60) {
            throw invalid(name + " needs a name of up to 60 characters");
        }
        Route route = parse(Route.class, entry.route(), name + " route");
        if (entry.records() == null || entry.records().isEmpty()) {
            throw invalid(name + " needs what it records: sessions, totals or both");
        }
        List<Records> records = entry.records().stream()
                .map(r -> parse(Records.class, r, name + " records"))
                .distinct()
                .toList();
        if (entry.coachSees() == null) {
            throw invalid(name + " needs coachSees");
        }
        List<String> platforms = entry.platforms() == null ? List.of() : List.copyOf(entry.platforms());
        for (String platform : platforms) {
            if (!PLATFORMS.contains(platform)) {
                throw invalid(name + " platform '" + platform + "' isn't one of " + PLATFORMS);
            }
        }
        if (blank(entry.reads()) || blank(entry.why())) {
            throw invalid(name + " needs what it reads and why, shown before anything is asked for");
        }
        Terms terms = entry.terms();
        if (terms != null && (terms.readOn() == null || blank(terms.allow()))) {
            throw invalid(name + " terms need when they were read and what they allow");
        }
        if (route == Route.API && terms == null) {
            throw invalid(name + " is a service's API, so its terms must have been read first (FR-SRC-05)");
        }
        return new Source(
                key,
                entry.name(),
                route,
                records,
                entry.coachSees(),
                platforms,
                entry.reads().strip(),
                entry.why().strip(),
                terms == null ? null : terms.readOn(),
                terms == null ? null : terms.allow().strip());
    }

    private static boolean blank(@Nullable String value) {
        return value == null || value.isBlank();
    }

    /** Turns a camelCase name from the file, such as {@code phoneRecord}, into the enum constant. */
    private static <E extends Enum<E>> E parse(Class<E> type, @Nullable String value, String what) {
        if (value == null) {
            throw invalid(what + " is missing");
        }
        String constant = value.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
        try {
            return Enum.valueOf(type, constant);
        } catch (IllegalArgumentException e) {
            throw invalid(what + " '" + value + "' isn't known");
        }
    }

    private static RegistryFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder().build().readValue(in, RegistryFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException(RESOURCE + ": " + message);
    }

    record RegistryFile(Integer version, List<SourceEntry> sources) {}

    record SourceEntry(
            String key,
            String name,
            String route,
            List<String> records,
            Boolean coachSees,
            List<String> platforms,
            String reads,
            String why,
            Terms terms) {}

    record Terms(LocalDate readOn, String allow) {}
}
