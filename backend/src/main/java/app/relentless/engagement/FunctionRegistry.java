package app.relentless.engagement;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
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
import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The app's functions (FR-ADM-04), loaded at start-up from {@code usage/functions.yml}, and which one
 * each API request belongs to. The file is checked when it loads, so a bad entry stops the app from
 * starting.
 */
@Component
public final class FunctionRegistry {

    static final String RESOURCE = "usage/functions.yml";

    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_]{0,39}");
    private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");

    /** One of the app's functions. */
    public record AppFunction(String id, String label) {}

    /**
     * What a request was: its function, and whether the person made it themselves.
     *
     * @param active false for requests the person didn't make, such as a background sync
     */
    public record Match(AppFunction function, boolean active) {}

    private record Rule(@Nullable String method, PathPattern pattern, Match match) {}

    record FunctionEntry(String id, String label) {}

    record RouteEntry(
            String route, String function, @Nullable Boolean active) {}

    record RegistryFile(
            Integer version,
            List<FunctionEntry> functions,
            List<RouteEntry> routes,
            @Nullable Map<String, String> agents) {}

    private final Map<String, AppFunction> byId;
    private final List<Rule> rules;
    private final Map<String, AppFunction> byAgent;

    @Autowired
    public FunctionRegistry() {
        this(new ClassPathResource(RESOURCE));
    }

    FunctionRegistry(Resource resource) {
        RegistryFile file = read(resource);
        if (file.version() == null || file.version() < 1) {
            throw invalid("'version' must be a positive number");
        }
        if (file.functions() == null || file.functions().isEmpty() || file.routes() == null) {
            throw invalid("It needs functions and routes");
        }
        Map<String, AppFunction> functions = new LinkedHashMap<>();
        for (FunctionEntry entry : file.functions()) {
            if (entry.id() == null || !ID.matcher(entry.id()).matches()) {
                throw invalid(
                        "Function '" + entry.id() + "' needs an id of lower case letters, digits and underscores");
            }
            if (entry.label() == null
                    || entry.label().isBlank()
                    || entry.label().length() > 40) {
                throw invalid("Function " + entry.id() + " needs a label of up to 40 characters");
            }
            if (functions.put(entry.id(), new AppFunction(entry.id(), entry.label())) != null) {
                throw invalid("Function " + entry.id() + " is there twice");
            }
        }
        PathPatternParser parser = new PathPatternParser();
        List<Rule> parsed = new ArrayList<>();
        for (RouteEntry entry : file.routes()) {
            AppFunction function = functions.get(entry.function());
            if (function == null) {
                throw invalid("Route " + entry.route() + " names no known function: " + entry.function());
            }
            if (entry.route() == null || entry.route().isBlank()) {
                throw invalid("A route for " + entry.function() + " is empty");
            }
            String[] parts = entry.route().trim().split("\\s+");
            String method = parts.length == 2 ? parts[0].toUpperCase(Locale.ROOT) : null;
            if (parts.length > 2 || (method != null && !METHODS.contains(method))) {
                throw invalid("Route '" + entry.route() + "' should be a path, or a method and a path");
            }
            String path = parts[parts.length - 1];
            if (!path.startsWith("/api/v1/")) {
                throw invalid("Route '" + entry.route() + "' isn't under /api/v1");
            }
            parsed.add(
                    new Rule(method, parser.parse(path), new Match(function, !Boolean.FALSE.equals(entry.active()))));
        }
        Map<String, AppFunction> agents = new LinkedHashMap<>();
        Map<String, String> agentEntries = file.agents();
        if (agentEntries != null) {
            agentEntries.forEach((agent, id) -> {
                AppFunction function = functions.get(id);
                if (function == null) {
                    throw invalid("Agent " + agent + " names no known function: " + id);
                }
                agents.put(agent, function);
            });
        }
        this.byId = functions;
        this.rules = parsed;
        this.byAgent = agents;
    }

    /** The function an AI agent (task) serves when no request names one (FR-ADM-09). */
    public Optional<AppFunction> forAgent(String task) {
        return Optional.ofNullable(byAgent.get(task));
    }

    /** Every agent the file maps. */
    public Set<String> agents() {
        return Set.copyOf(byAgent.keySet());
    }

    /** Every function, in the file's order. */
    public List<AppFunction> all() {
        return List.copyOf(byId.values());
    }

    public Optional<AppFunction> find(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    /** The first rule that matches the request, top to bottom. */
    public Optional<Match> match(String method, String path) {
        PathContainer container = PathContainer.parsePath(path);
        String upper = method.toUpperCase(Locale.ROOT);
        for (Rule rule : rules) {
            if ((rule.method() == null || upper.equals(rule.method()))
                    && rule.pattern().matches(container)) {
                return Optional.of(rule.match());
            }
        }
        return Optional.empty();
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
}
