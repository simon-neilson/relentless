package app.relentless.coach.tools;

import app.relentless.metrics.MetricSourceMap;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Plain words for a cited figure (FR-COACH-06): what it is, where it comes from, and what kind of
 * data stands behind it. Added when an output is read, so outputs written before these words existed
 * get them too. A figure about one metric takes its metric's line from the source map; any other
 * takes its tool's, from {@code coach/stat-origins.yml}, which every citable tool must have.
 */
@Component
public final class StatRefWords {

    static final String RESOURCE = "coach/stat-origins.yml";

    /** For a metric the source map says nothing about: it's fed by the person's own logging. */
    static final String LOGGED = "From what you've logged";

    private static final Map<String, String> AGGREGATIONS = Map.ofEntries(
            Map.entry("sum", "total"),
            Map.entry("mean", "daily average"),
            Map.entry("median", "typical day"),
            Map.entry("min", "lowest day"),
            Map.entry("max", "highest day"),
            Map.entry("count", "days counted"),
            Map.entry("first", "first"),
            Map.entry("last", "latest"),
            Map.entry("delta", "change"),
            Map.entry("perWeek", "per week"),
            Map.entry("slope", "rate of change"));

    private final Map<String, ToolWords> tools;
    private final MetricSourceMap sources;

    @Autowired
    StatRefWords(CoachToolbox toolbox, MetricSourceMap sources) {
        this(new ClassPathResource(RESOURCE), toolbox.citableNames(), sources);
    }

    StatRefWords(Resource resource, List<String> citable, MetricSourceMap sources) {
        Map<String, ToolWords> tools = read(resource);
        for (Map.Entry<String, ToolWords> entry : tools.entrySet()) {
            ToolWords words = entry.getValue();
            if (words == null || blank(words.name()) || blank(words.origin())) {
                throw invalid(entry.getKey() + " needs a name and an origin");
            }
        }
        List<String> missing =
                citable.stream().filter(name -> !tools.containsKey(name)).toList();
        if (!missing.isEmpty()) {
            throw invalid("No words for the citable tools " + missing);
        }
        this.tools = Map.copyOf(tools);
        this.sources = sources;
    }

    /** The references with their plain words. */
    public List<StatRef> describe(List<StatRef> refs) {
        return refs.stream().map(this::describe).toList();
    }

    StatRef describe(StatRef ref) {
        ToolWords words = tools.get(ref.tool());
        String metric = text(ref.input(), "metric");
        return ref.withWords(name(ref, words), origin(metric, words), StatQuality.of(ref.provenanceMix()));
    }

    /** The result's own label with how it was summed up, else the tool's name, else what was asked for. */
    private static String name(StatRef ref, @Nullable ToolWords words) {
        String label = text(ref.result(), "label");
        if (label == null) {
            return words != null ? words.name() : ref.label();
        }
        String key = text(ref.input(), "aggregation");
        String aggregation = key == null ? null : AGGREGATIONS.get(key);
        return aggregation == null ? label : label + ", " + aggregation;
    }

    private @Nullable String origin(@Nullable String metric, @Nullable ToolWords words) {
        if (metric != null) {
            String about = sources.sourceOf(metric).about();
            return blank(about) ? LOGGED : about;
        }
        return words == null ? null : words.origin();
    }

    private static @Nullable String text(@Nullable JsonNode node, String key) {
        if (node == null || !node.hasNonNull(key)) {
            return null;
        }
        JsonNode value = node.get(key);
        return value.isString() && !value.stringValue().isBlank() ? value.stringValue() : null;
    }

    private static boolean blank(@Nullable String text) {
        return text == null || text.isBlank();
    }

    private static Map<String, ToolWords> read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            WordsFile file = YAMLMapper.builder().build().readValue(in, WordsFile.class);
            if (file.tools() == null || file.tools().isEmpty()) {
                throw invalid("There are no tools");
            }
            return file.tools();
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException(RESOURCE + ": " + message);
    }

    record WordsFile(Integer version, Map<String, ToolWords> tools) {}

    record ToolWords(String name, String origin) {}
}
