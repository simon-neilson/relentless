package app.relentless.metrics;

import app.relentless.stats.Metrics;
import app.relentless.sync.DataType;
import app.relentless.sync.HealthConnectTypes;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The source map (SPEC §4.28, FR-MET-01), loaded at start-up from {@code stats/metric-sources.yml}:
 * what can feed each stats metric. Configuration, not code, so no metric, device or app is named in
 * Java. The file is checked as it loads, so a bad entry stops the app from starting.
 */
@Component
public final class MetricSourceMap {

    static final String RESOURCE = "stats/metric-sources.yml";

    private static final String MEASUREMENT = "measurement.";

    private final List<Source> sources;
    private final Map<String, Group> groups;
    private final HealthConnectTypes types;

    @Autowired
    public MetricSourceMap(HealthConnectTypes types) {
        this(new ClassPathResource(RESOURCE), types);
    }

    MetricSourceMap(Resource resource, HealthConnectTypes types) {
        this.types = types;
        MapFile file = read(resource);
        if (file.version() == null || file.version() < 1) {
            throw invalid("'version' must be a positive number");
        }
        if (file.metrics() == null || file.metrics().isEmpty()) {
            throw invalid("There are no metrics");
        }
        Map<String, Group> groups = new LinkedHashMap<>();
        if (file.groups() != null) {
            file.groups().forEach((name, group) -> {
                if (group == null || group.probe() == null || group.recentSetting() == null) {
                    throw invalid("Group " + name + " needs a probe and a recentSetting");
                }
                groups.put(name, new Group(name, group.probe(), group.recentSetting()));
            });
        }
        List<Source> sources = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Set<Integer> keys = new LinkedHashSet<>();
        for (Entry entry : file.metrics()) {
            Source source = source(entry, groups);
            if (!seen.add(source.match())) {
                throw invalid(source.match() + " is there twice");
            }
            if (source.key() != null && !keys.add(source.key())) {
                throw invalid("Two metrics have key " + source.key());
            }
            sources.add(source);
        }
        this.sources = List.copyOf(sources);
        this.groups = Map.copyOf(groups);
    }

    /**
     * The entry that applies to a metric: its own, else the longest family that matches it, else
     * one fed by the person's own logging. A trend ({@code weight.trend}, {@code
     * measurement.<key>.trend}) is fed as the measurement it's a trend of.
     */
    public Source sourceOf(String metric) {
        String base = baseOf(metric);
        Source found = sources.stream()
                .filter(s -> s.matches(base))
                .max(Comparator.comparingInt(
                        s -> s.exact() ? Integer.MAX_VALUE : s.match().length()))
                .orElse(null);
        Source source = found == null ? Source.logged(base) : found.forMetric(base);
        if (base.startsWith(MEASUREMENT)) {
            // A device measurement type feeds its measurement metric without an entry of its own.
            String key = base.substring(MEASUREMENT.length());
            Optional<DataType> device = types.forMeasurementType(key);
            if (device.isPresent() && !source.devices().contains(device.get().key())) {
                List<String> devices = new ArrayList<>(source.devices());
                devices.add(device.get().key());
                source = source.withDevices(devices);
            }
        }
        return source;
    }

    /** The key metrics, in their order (FR-MET-05). */
    public List<String> keyMetrics() {
        Map<Integer, String> byPlace = new java.util.TreeMap<>();
        for (Source source : sources) {
            Integer place = source.key();
            if (place != null && source.exact()) {
                byPlace.put(place, source.match());
            }
        }
        return List.copyOf(byPlace.values());
    }

    public Optional<Group> group(@Nullable String name) {
        return name == null ? Optional.empty() : Optional.ofNullable(groups.get(name));
    }

    /** Every entry, in the file's order. */
    public List<Source> all() {
        return sources;
    }

    /** The metric a trend is a trend of; any other metric is its own. */
    static String baseOf(String metric) {
        if (metric.equals("weight.trend")) {
            return "measurement.weight";
        }
        if (metric.startsWith(MEASUREMENT) && metric.endsWith(".trend")) {
            return metric.substring(0, metric.length() - ".trend".length());
        }
        return metric;
    }

    private Source source(Entry entry, Map<String, Group> groups) {
        String match = entry.match();
        if (match == null || match.isBlank()) {
            throw invalid("An entry needs a match");
        }
        boolean family = match.endsWith(".*");
        String name = family ? match.substring(0, match.length() - 1) + "x" : match;
        if (!family && !Metrics.isKnown(name)) {
            throw invalid(match + " isn't a metric the stats service knows");
        }
        List<String> devices = entry.devices() == null ? List.of() : List.copyOf(entry.devices());
        for (String device : devices) {
            if (types.find(device).isEmpty()) {
                throw invalid(match + ": device type " + device + " isn't in the device registry");
            }
        }
        List<String> from = entry.from() == null ? List.of() : List.copyOf(entry.from());
        for (String input : from) {
            if (!Metrics.isKnown(input)) {
                throw invalid(match + ": " + input + " isn't a metric the stats service knows");
            }
        }
        boolean needsAny = "any".equals(entry.needs());
        if (entry.needs() != null && !needsAny && !"all".equals(entry.needs())) {
            throw invalid(match + ": needs is all or any");
        }
        boolean always = Boolean.TRUE.equals(entry.always());
        boolean logged = Boolean.TRUE.equals(entry.logged());
        if (!always && from.isEmpty() && devices.isEmpty() && !logged && entry.group() == null) {
            throw invalid(match + " needs devices, logged, from, always or a group");
        }
        if (entry.group() != null && !groups.containsKey(entry.group())) {
            throw invalid(match + ": group " + entry.group() + " isn't defined");
        }
        if (entry.key() != null && (entry.key() < 1 || family)) {
            throw invalid(match + ": key is a place from 1, on a metric rather than a family");
        }
        Plausible plausible = entry.plausible();
        if (plausible != null
                && plausible.min() != null
                && plausible.max() != null
                && plausible.min() >= plausible.max()) {
            throw invalid(match + ": plausible min must be under max");
        }
        return new Source(
                match,
                !family,
                devices,
                logged,
                from,
                needsAny,
                always,
                entry.group(),
                entry.key(),
                plausible,
                entry.about());
    }

    private static MapFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder().build().readValue(in, MapFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException(RESOURCE + ": " + message);
    }

    /**
     * What feeds a metric.
     *
     * @param match the metric, or a family ending {@code .*}
     * @param exact whether {@code match} is one metric
     * @param devices device data types that feed it
     * @param logged whether the person's own logging can feed it
     * @param from metrics it's worked out from
     * @param needsAny whether one of {@code from} is enough, rather than all
     * @param always a count of what was done: always Coming in, never Late
     * @param group the group whose use decides its state, if any
     * @param key its place among the key metrics, if it's one
     * @param plausible the range its figures can be, if it has one
     * @param about a line on what records it
     */
    public record Source(
            String match,
            boolean exact,
            List<String> devices,
            boolean logged,
            List<String> from,
            boolean needsAny,
            boolean always,
            @Nullable String group,
            @Nullable Integer key,
            @Nullable Plausible plausible,
            @Nullable String about) {

        static Source logged(String metric) {
            return new Source(metric, true, List.of(), true, List.of(), false, false, null, null, null, null);
        }

        boolean matches(String metric) {
            return exact ? match.equals(metric) : metric.startsWith(match.substring(0, match.length() - 1));
        }

        /** This entry as it applies to one metric of its family. */
        Source forMetric(String metric) {
            return exact
                    ? this
                    : new Source(metric, true, devices, logged, from, needsAny, always, group, null, plausible, about);
        }

        Source withDevices(List<String> devices) {
            return new Source(
                    match, exact, List.copyOf(devices), logged, from, needsAny, always, group, key, plausible, about);
        }
    }

    /** A group whose use decides its metrics' states, such as food (FR-TRD-12). */
    public record Group(String name, String probe, String recentSetting) {}

    /** The range a metric's figures can be (FR-MET-06). */
    public record Plausible(@Nullable Double min, @Nullable Double max) {

        public boolean contains(double value) {
            return (min == null || value >= min) && (max == null || value <= max);
        }
    }

    record MapFile(Integer version, Map<String, GroupEntry> groups, List<Entry> metrics) {}

    record GroupEntry(String probe, String recentSetting) {}

    record Entry(
            String match,
            List<String> devices,
            Boolean logged,
            List<String> from,
            String needs,
            Boolean always,
            String group,
            Integer key,
            Plausible plausible,
            String about) {}
}
